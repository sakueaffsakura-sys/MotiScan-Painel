// ================= Central de Capas (v3.5) =================
// Escolhe a capa de cada capítulo: o melhor RETRATO do personagem (close, nítido, olhos abertos), com
// preferência por EXPRESSÃO FOFA (bochecha corada, olhos grandes e brilhantes). O mesmo algoritmo do
// servidor e do app (js/rostos.js), rodando em trabalhadores (Web Workers) — várias obras ao mesmo
// tempo, sem travar o painel. Continua rodando enquanto a equipe navega pelo painel (só para se a aba fechar).
//
// Modos: "Todas ao mesmo tempo" (reveza entre as obras), "Obra por obra" (termina uma e passa para a
// próxima, das mais lidas para as menos lidas) e "Só uma obra".
// Usa do app.js (em tempo de execução): sb, $, $$, esc, toast, SUPABASE_URL, SUPABASE_ANON_KEY.

/** Miniatura do jeito que o app mostra: janela quadrada na altura y + zoom em volta da origem (fx, fy). */
function htmlMiniCapa(m, classe = '') {
  if (!m?.url) return `<span class="mini-capa vazia ${classe}"></span>`;
  // miniatura pronta (leve): já vem recortada
  if (m.mini_url) return `<span class="mini-capa ${classe}"><img src="${String(m.mini_url).replace(/"/g, '%22')}" loading="lazy" decoding="async" alt="" style="object-fit:cover;width:100%;height:100%"/></span>`;
  const z = Math.min(Math.max(Number(m.zoom) || 1, 0.3), 1);
  const estilo = `object-position:50% ${Math.round((Number(m.y) || 0) * 1000) / 10}%;transform:scale(${(1 / z).toFixed(3)});`
    + `transform-origin:${Math.round((m.fx ?? 0.5) * 1000) / 10}% ${Math.round((m.fy ?? 0.5) * 1000) / 10}%`;
  return `<span class="mini-capa ${classe}"><img src="${String(m.url).replace(/"/g, '%22')}" loading="lazy" decoding="async" alt="" style="${estilo}"/></span>`;
}

const CentralCapas = (() => {
  const VERSAO = '3.5';
  const MODOS = [
    ['todas', 'Todas ao mesmo tempo', 'layers'],
    ['sequencia', 'Obra por obra', 'list-ordered'],
    ['obra', 'Só uma obra', 'book-open'],
  ];
  const guardado = (k, padrao) => { try { return localStorage.getItem('cc_' + k) ?? padrao; } catch { return padrao; } };
  const guardar = (k, v) => { try { localStorage.setItem('cc_' + k, v); } catch { /* sem storage */ } };
  // quantos capítulos ao mesmo tempo: até 100. A análise (pesada) usa um trabalhador por núcleo do processador;
  // os capítulos a mais ficam baixando páginas enquanto isso, então o processador nunca fica parado esperando a internet.
  const OPCOES_JUNTOS = [1, 2, 4, 6, 8, 12, 16, 24, 50, 100];
  const NUCLEOS = Math.max(1, Math.min(16, navigator.hardwareConcurrency || 4));
  const MEMORIA = navigator.deviceMemory || 8; // GB (só o Chrome informa)
  const MAX_JUNTOS = MEMORIA <= 2 ? 12 : MEMORIA <= 4 ? 24 : 100; // aparelho com pouca memória não aguenta 100 páginas abertas
  const padraoJuntos = Math.min(MAX_JUNTOS, Math.max(4, NUCLEOS * 2));

  const st = {
    rodando: false, parando: false, modo: guardado('modo', 'todas'), obra: Number(guardado('obra', 0)) || null,
    juntos: Math.min(MAX_JUNTOS, Number(guardado('juntos', padraoJuntos)) || padraoJuntos), analisando: 0,
    feitos: 0, rostos: 0, fofos: 0, falhas: 0, minis: 0, inicio: 0, alvo: 0, ativos: {}, ultimos: [], erro: '',
    sequencia: [], seqIdx: 0, fim: false, resumo: null, obras: [],
  };
  let fila = [], pular = new Set(), reabastecendo = null;
  const ouvintes = new Set(), aoSalvar = new Set();
  const avisar = () => ouvintes.forEach((f) => { try { f(st); } catch (_) { /* tela fechada */ } });
  const titulo = (id) => st.obras.find((o) => o.id === id)?.titulo || '';

  async function carregarResumo() {
    const [{ data: r }, { data: obras }] = await Promise.all([sb.rpc('capas_central'), sb.rpc('capas_obras_pendentes')]);
    if (r) st.resumo = r;
    if (obras) st.obras = obras;
    avisar();
  }

  // ---------- fila ----------
  async function reabastecer() {
    if (!reabastecendo) reabastecendo = (async () => {
      const obra = st.modo === 'todas' ? null : st.obra;
      const qtd = Math.min(150, Math.max(24, Math.ceil(st.juntos * 1.5)));
      const { data, error } = await sb.rpc('capas_fila_equipe', { p_qtd: qtd, p_pular: [...pular], p_obra: obra, p_variado: st.modo === 'todas' });
      if (error) { st.erro = error.message; st.fim = true; return; }
      const novos = (data || []).filter((c) => !pular.has(c.id));
      if (!novos.length) st.fim = true;
      novos.forEach((c) => { pular.add(c.id); fila.push(c); });
    })().finally(() => { reabastecendo = null; });
    return reabastecendo;
  }
  async function proximo() {
    for (;;) {
      if (!st.rodando || st.parando) return null;
      if (fila.length) {
        // "todas ao mesmo tempo": cada trabalhador pega uma obra diferente
        const emUso = new Set(Object.values(st.ativos).map((a) => a.obra_id));
        let i = st.modo === 'todas' ? fila.findIndex((c) => !emUso.has(c.obra_id)) : 0;
        if (i < 0) i = 0;
        return fila.splice(i, 1)[0];
      }
      if (st.fim) {
        // "obra por obra": terminou esta, passa para a próxima
        if (st.modo === 'sequencia' && st.seqIdx + 1 < st.sequencia.length) {
          st.seqIdx++; st.obra = st.sequencia[st.seqIdx].id; st.fim = false; avisar(); continue;
        }
        return null;
      }
      await reabastecer();
    }
  }

  // ---------- trabalhadores ----------
  const versaoArquivos = () => (document.querySelector('script[src*="js/app.js"]')?.src.match(/v=(\d+)/) || [])[1] || '';
  const novoWorker = () => new Worker(`js/capas-worker.js?v=${versaoArquivos()}`);
  /** Trabalhadores de análise (um por núcleo): cada pedido (analisar uma página, fazer uma miniatura) vai para o primeiro livre.
   *  Na fila, o capítulo que começou antes passa na frente: assim as capas vão ficando prontas uma a uma (e não todas no fim). */
  function criarAnalise(n) {
    const livres = [], espera = [], todos = [];
    const novo = () => { const w = novoWorker(); todos.push(w); return w; };
    function soltar(w) { const prox = espera.shift(); if (prox) rodar(w, prox); else livres.push(w); }
    function trocar(w) { w.terminate(); const i = todos.indexOf(w); if (i >= 0) todos.splice(i, 1); soltar(novo()); }
    function rodar(w, job) {
      const t = setTimeout(() => { w.onmessage = w.onerror = null; trocar(w); job.falha(new Error('demorou demais')); }, 90000);
      w.onmessage = (e) => { clearTimeout(t); soltar(w); if (e.data.ok) job.ok(e.data); else job.falha(new Error(e.data.erro || 'erro na análise')); };
      w.onerror = (e) => { clearTimeout(t); w.onmessage = w.onerror = null; trocar(w); job.falha(new Error(e.message || 'erro no trabalhador')); };
      w.postMessage(job.msg);
    }
    for (let i = 0; i < n; i++) livres.push(novo());
    return {
      pedir: (msg, prioridade = 0) => new Promise((ok, falha) => {
        const job = { msg, ok, falha, prioridade }; const w = livres.pop();
        if (w) return rodar(w, job);
        let i = espera.findIndex((j) => j.prioridade > prioridade); if (i < 0) i = espera.length; espera.splice(i, 0, job);
      }),
      fechar() { todos.forEach((w) => w.terminate()); todos.length = 0; livres.length = 0; espera.splice(0).forEach((j) => j.falha(new Error('parado'))); },
    };
  }
  /** No máximo n downloads de página ao mesmo tempo (o site das páginas não gosta de enxurrada). */
  function semaforo(n) {
    let livres = n; const fila = [];
    return async (f) => {
      if (livres > 0) livres--; else await new Promise((ok) => fila.push(ok));
      try { return await f(); } finally { const prox = fila.shift(); if (prox) prox(); else livres++; }
    };
  }
  async function baixarPagina(url, auth) {
    try {
      const r = await fetch(url, { mode: 'cors', credentials: 'omit' });
      if (r.ok) return await r.blob();
      if (r.status === 404 || r.status === 410) throw Object.assign(new Error(`não consegui abrir a página (${r.status})`), { definitivo: true });
    } catch (e) { if (e.definitivo) throw e; }
    // sem CORS ou recusada: pelo proxy da equipe
    if (!auth?.token) throw new Error('não consegui abrir a página');
    const r = await fetch(`${auth.base}/functions/v1/imagem-proxy?url=${encodeURIComponent(url)}`, { headers: { Authorization: `Bearer ${auth.token}`, apikey: auth.chave } });
    if (!r.ok) throw new Error(`não consegui abrir a página (${r.status})`);
    return r.blob();
  }
  /** Melhor retrato do capítulo: baixa 2 páginas à frente e manda cada uma para a análise. null = pausou no meio. */
  let ordemCap = 0;
  async function processarCapitulo(cap, auth, { analise, baixa }) {
    const ordem = Rostos.ordemPaginas(cap.paginas.length); const vez = ++ordemCap;
    const buscar = (k) => (k < ordem.length ? baixa(() => baixarPagina(cap.paginas[ordem[k]], auth)).then((b) => ({ b }), (e) => ({ e })) : null);
    const fila2 = [buscar(0), buscar(1)];
    let melhor = null, blobMelhor = null, vistas = 0; const erros = [];
    for (let k = 0; k < ordem.length; k++) {
      if (!st.rodando || st.parando) return null;
      const atual = await fila2.shift(); fila2.push(buscar(k + 2));
      if (atual.e) { erros.push(atual.e.message); if (!melhor && erros.length >= 6) break; continue; }
      vistas++;
      const { melhor: c } = await analise.pedir({ tipo: 'analisar', blob: atual.b, url: cap.paginas[ordem[k]] }, vez);
      if (!melhor || c.nota > melhor.nota) { melhor = c; blobMelhor = atual.b; }
      if (melhor.rosto && vistas >= Rostos.MIN_PAGINAS && melhor.nota >= Rostos.EXCELENTE) break;
    }
    let mini = null;
    if (melhor && blobMelhor) { try { ({ mini } = await analise.pedir({ tipo: 'mini', blob: blobMelhor, melhor }, vez)); } catch (_) { /* sem miniatura */ } }
    return { ok: !!melhor, melhor, erros, vistas, mini };
  }
  /** Guarda a miniatura (~8 KB) no armazenamento público e devolve o endereço (com ?v= para o app trocar a antiga). */
  async function enviarMiniatura(id, blob) {
    if (!blob) return null;
    const ext = blob.type === 'image/webp' ? 'webp' : 'jpg';
    const caminho = `cap/${id}.${ext}`;
    try {
      const { error } = await sb.storage.from('miniaturas').upload(caminho, blob, { upsert: true, contentType: blob.type, cacheControl: '31536000' });
      if (error) { st.erro = 'miniatura: ' + error.message; return null; }
    } catch (e) { st.erro = 'miniatura: ' + e.message; return null; }
    return `${SUPABASE_URL}/storage/v1/object/public/miniaturas/${caminho}?v=${Date.now().toString(36)}`;
  }
  // ---------- miniaturas que faltam (capas da equipe e capas já na versão atual) ----------
  let filaMini = [], fimMini = false, pularMini = new Set();
  async function proximaMini() {
    if (!st.rodando || st.parando || st.modo === 'obra') return null;
    if (!filaMini.length && !fimMini) {
      const { data, error } = await sb.rpc('capas_sem_miniatura', { p_qtd: 30, p_pular: [...pularMini] });
      if (error || !data?.length) fimMini = true;
      else data.forEach((c) => { pularMini.add(c.id); filaMini.push(c); });
    }
    const c = filaMini.shift();
    return c ? { id: c.id, obra_id: c.obra_id, numero: c.numero, capa: c } : null;
  }
  async function registrar(cap, r) {
    if (cap.capa) { // só a miniatura
      const u = r.ok ? await enviarMiniatura(cap.id, r.mini) : null;
      if (u) { await sb.rpc('capas_salvar_miniatura', { p_id: cap.id, p_url: u }); st.minis++; } else st.falhas++;
      return;
    }
    if (r.ok && r.melhor) {
      const { nota, fofura, ...resto } = r.melhor;
      const mini_url = await enviarMiniatura(cap.id, r.mini);
      if (mini_url) st.minis++;
      const item = { id: cap.id, ...resto, versao: VERSAO, nota, fofura, mini_url };
      const { error } = await sb.rpc('capas_salvar_equipe', { p_itens: [item], p_falhas: [] });
      if (error) { st.falhas++; st.erro = error.message; return; }
      st.feitos++; if (item.rosto) st.rostos++; if (fofura >= 0.5) st.fofos++;
      pular.delete(cap.id);
      if (st.resumo) { // números do Início andam junto, sem esperar recarregar
        st.resumo.feitas++; st.resumo.pendentes = Math.max(0, st.resumo.pendentes - 1);
        if (item.rosto) st.resumo.com_rosto++; if (fofura >= 0.5) st.resumo.fofas++;
      }
      const ob = st.obras.find((o) => o.id === cap.obra_id); if (ob) { ob.pendentes = Math.max(0, ob.pendentes - 1); ob.feitas++; }
      const feito = { ...item, capitulo_id: cap.id, numero: cap.numero, obra_id: cap.obra_id, titulo: titulo(cap.obra_id) };
      st.ultimos.unshift(feito); st.ultimos.length = Math.min(st.ultimos.length, 18);
      aoSalvar.forEach((f) => { try { f(feito); } catch (_) { /* tela fechada */ } });
    } else {
      st.falhas++;
      const motivo = ((r.erros || []).slice(0, 3).join('; ') || r.erro || 'sem páginas').slice(0, 200);
      await sb.rpc('capas_salvar_equipe', { p_itens: [], p_falhas: [{ id: cap.id, motivo }] });
    }
  }
  async function vaga(n, ctx) {
    try {
      while (st.rodando && !st.parando) {
        const cap = (await proximo()) || (await proximaMini());
        if (!cap) break;
        st.ativos[n] = { id: cap.id, numero: cap.numero, obra_id: cap.obra_id, titulo: titulo(cap.obra_id), desde: Date.now() }; avisar();
        let r;
        try {
          const { data: { session } } = await sb.auth.getSession();
          const auth = { token: session?.access_token, base: SUPABASE_URL, chave: SUPABASE_ANON_KEY };
          if (cap.capa) {
            const blob = await ctx.baixa(() => baixarPagina(cap.capa.url, auth));
            r = { ok: true, ...(await ctx.analise.pedir({ tipo: 'mini', blob, melhor: cap.capa })) };
          } else r = await processarCapitulo(cap, auth, ctx);
        } catch (e) { r = { ok: false, erro: e.message }; }
        delete st.ativos[n];
        if (r === null) break; // pausou no meio do capítulo: ele volta para a fila
        await registrar(cap, r);
        avisar();
      }
    } finally { delete st.ativos[n]; }
  }

  async function iniciar(opcoes = {}) {
    if (st.rodando) return;
    if (opcoes.modo) st.modo = opcoes.modo;
    if (opcoes.obra) st.obra = Number(opcoes.obra);
    if (opcoes.juntos) st.juntos = Number(opcoes.juntos);
    guardar('modo', st.modo); guardar('juntos', st.juntos); if (st.obra) guardar('obra', st.obra);
    Object.assign(st, { rodando: true, parando: false, feitos: 0, rostos: 0, fofos: 0, falhas: 0, minis: 0, erro: '', fim: false, inicio: Date.now(), ativos: {} });
    fila = []; pular = new Set(); filaMini = []; fimMini = false; pularMini = new Set();
    avisar();
    await carregarResumo();
    if (st.modo === 'sequencia') {
      st.sequencia = st.obras.filter((o) => o.pendentes > 0).sort((a, b) => b.visualizacoes - a.visualizacoes || b.pendentes - a.pendentes);
      st.seqIdx = 0; st.obra = st.sequencia[0]?.id || null;
      st.alvo = st.sequencia.reduce((t, o) => t + o.pendentes, 0);
      if (!st.obra) st.fim = true;
    } else if (st.modo === 'obra') {
      const o = st.obras.find((x) => x.id === st.obra);
      st.alvo = o?.pendentes || 0;
      if (!o) { st.rodando = false; toast('Escolha a obra primeiro.'); avisar(); return; }
    } else st.alvo = st.resumo?.pendentes || 0;
    mostrarPilula();
    const juntos = Math.min(Math.max(st.juntos, 1), MAX_JUNTOS);
    st.analisando = Math.min(juntos, NUCLEOS);
    const ctx = { analise: criarAnalise(st.analisando), baixa: semaforo(Math.min(16, Math.max(2, juntos * 2))) };
    try { await Promise.all(Array.from({ length: juntos }, (_, n) => vaga(n, ctx))); } finally { ctx.analise.fechar(); }
    const parou = st.parando;
    st.rodando = false; st.parando = false; avisar();
    toast(parou ? `Central de capas pausada: ${st.feitos} capa(s) feitas.`
      : `Central de capas terminou: ${st.feitos} capa(s) (${st.rostos} com rosto, ${st.fofos} fofas 💗)${st.falhas ? ` · ${st.falhas} com problema` : ''} 🌸`);
    carregarResumo();
  }
  function pausar() { if (st.rodando) { st.parando = true; avisar(); } }

  // ---------- números ----------
  function numeros() {
    const min = (Date.now() - st.inicio) / 60000;
    const vel = st.rodando && min > 0.2 ? st.feitos / min : 0;
    const resta = Math.max(0, st.alvo - st.feitos - st.falhas);
    const eta = vel > 0 ? resta / vel : null;
    const fmt = (m) => (m == null ? '—' : m < 1 ? 'menos de 1 min' : m < 60 ? `${Math.round(m)} min` : `${Math.floor(m / 60)} h ${Math.round(m % 60)} min`);
    return { vel, resta, eta: fmt(eta) };
  }

  // ---------- pílula flutuante (aparece em todas as telas enquanto roda) ----------
  function mostrarPilula() {
    let p = document.getElementById('cc-pilula');
    if (!p) {
      p = document.createElement('div'); p.id = 'cc-pilula';
      p.innerHTML = '<button type="button" class="cc-p-ir" title="Abrir a Central de Capas"></button><button type="button" class="cc-p-pausa" title="Pausar">⏸</button>';
      document.body.append(p);
      p.querySelector('.cc-p-ir').onclick = () => { location.hash = 'painel'; setTimeout(() => document.getElementById('central-capas')?.scrollIntoView({ behavior: 'smooth' }), 400); };
      p.querySelector('.cc-p-pausa').onclick = pausar;
    }
    const pintar = () => {
      p.hidden = !st.rodando;
      const n = numeros();
      p.querySelector('.cc-p-ir').innerHTML = `<i class="cc-gira"></i> Capas v${VERSAO} · <b>${st.feitos.toLocaleString('pt-BR')}</b> feitas`
        + `${st.fofos ? ` · ${st.fofos} 💗` : ''}${st.minis ? ` · ${st.minis} miniaturas` : ''} · ${Object.keys(st.ativos).length} juntas${n.vel ? ` · ~${n.eta}` : ''}`;
      p.querySelector('.cc-p-pausa').textContent = st.parando ? '…' : '⏸';
    };
    ouvintes.add(pintar); pintar();
  }
  window.addEventListener('beforeunload', (e) => { if (st.rodando) { e.preventDefault(); e.returnValue = ''; } });

  // ---------- caixa no Início ----------
  function html() {
    return `<div class="caixa central-capas" id="central-capas">
      <h2><i data-lucide="scan-face"></i> Central de Capas <span class="cc-versao">v${VERSAO}</span></h2>
      <p class="desc cc-desc">Escolhe a capa de cada capítulo: o melhor <b>retrato</b> do personagem (close nítido, olhos abertos, rosto no centro)
        e dá preferência às <b>expressões fofas</b> 💗 (bochecha corada, olhos grandes e brilhantes). Roda neste navegador, várias obras ao mesmo tempo —
        dá para continuar usando o painel enquanto isso. Capas escolhidas à mão pela equipe nunca são trocadas.</p>
      <div class="cc-topo">
        <div class="cc-anel" id="cc-anel"></div>
        <div class="cc-nums" id="cc-nums"><div class="esqueleto"><i></i><i></i></div></div>
      </div>
      <div class="cc-controles">
        <div class="cc-modos">${MODOS.map(([k, n, ic]) => `<button type="button" class="chip-per" data-ccmodo="${k}"><i data-lucide="${ic}"></i> ${n}</button>`).join('')}</div>
        <select id="cc-obra" class="cc-obra" hidden><option value="">Carregando obras…</option></select>
        <div class="cc-juntos"><span>Capítulos ao mesmo tempo</span>${OPCOES_JUNTOS.map((n) => `<button type="button" class="chip-per" data-ccjuntos="${n}"
          ${n > MAX_JUNTOS ? `disabled title="Este aparelho tem pouca memória para ${n} de uma vez"` : ''}>${n}</button>`).join('')}
          <small class="cc-nucleos">Análise em ${NUCLEOS} núcleo(s) do processador</small></div>
        <button type="button" class="btn btn-primario cc-iniciar" id="cc-iniciar"></button>
      </div>
      <div class="cc-status" id="cc-status"></div>
      <h4 class="an-sub">Últimas capas feitas</h4>
      <div class="cc-ultimas" id="cc-ultimas"></div>
    </div>`;
  }
  function montar() {
    const caixa = document.getElementById('central-capas');
    if (!caixa) return;
    const pintar = () => {
      if (!document.body.contains(caixa)) { ouvintes.delete(pintar); return; }
      const r = st.resumo; const n = numeros();
      // anel de progresso
      const total = r?.total || 0; const feitas = Math.min(total, r?.feitas || 0);
      const pct = total ? (100 * feitas) / total : 0;
      caixa.querySelector('#cc-anel').innerHTML = `<svg viewBox="0 0 120 120"><circle cx="60" cy="60" r="52" class="cc-anel-fundo"/>
        <circle cx="60" cy="60" r="52" class="cc-anel-cheio" style="stroke-dasharray:${(pct / 100) * 326.7} 326.7"/></svg>
        <div><b>${pct.toFixed(pct < 10 ? 1 : 0)}%</b><small>com capa v${VERSAO}</small></div>`;
      caixa.querySelector('#cc-nums').innerHTML = r ? `
        <div><b>${(r.feitas || 0).toLocaleString('pt-BR')}</b><small>com capa</small></div>
        <div><b>${(r.pendentes || 0).toLocaleString('pt-BR')}</b><small>na fila</small></div>
        <div><b>${(r.com_rosto || 0).toLocaleString('pt-BR')}</b><small>🙂 com rosto</small></div>
        <div><b>${(r.fofas || 0).toLocaleString('pt-BR')}</b><small>💗 fofas</small></div>
        <div><b>${(r.equipe || 0).toLocaleString('pt-BR')}</b><small>✋ da equipe</small></div>` : '<div class="esqueleto"><i></i><i></i></div>';
      // controles
      caixa.querySelectorAll('[data-ccmodo]').forEach((b) => { b.classList.toggle('sel', b.dataset.ccmodo === st.modo); b.disabled = st.rodando; });
      caixa.querySelectorAll('[data-ccjuntos]').forEach((b) => { b.classList.toggle('sel', Number(b.dataset.ccjuntos) === st.juntos); b.disabled = st.rodando || Number(b.dataset.ccjuntos) > MAX_JUNTOS; });
      const sel = caixa.querySelector('#cc-obra');
      sel.hidden = st.modo !== 'obra'; sel.disabled = st.rodando;
      if (st.obras.length && sel.dataset.pronto !== String(st.obras.length)) {
        sel.innerHTML = '<option value="">Escolha a obra…</option>' + [...st.obras].sort((a, b) => a.titulo.localeCompare(b.titulo, 'pt-BR'))
          .map((o) => `<option value="${o.id}">${esc(o.titulo)} — ${o.pendentes ? `${o.pendentes} sem capa` : 'pronta ✓'}</option>`).join('');
        sel.dataset.pronto = String(st.obras.length);
      }
      if (st.obra && !st.rodando) sel.value = String(st.obra);
      const bt = caixa.querySelector('#cc-iniciar');
      bt.textContent = st.rodando ? (st.parando ? 'Pausando…' : '⏸ Pausar') : '▶ Iniciar';
      bt.classList.toggle('ativo', st.rodando);
      // situação
      const ativos = Object.values(st.ativos);
      caixa.querySelector('#cc-status').innerHTML = st.rodando ? `
        <div class="an-nums"><span>✅ ${st.feitos} feitas</span><span>🙂 ${st.rostos} com rosto</span><span>💗 ${st.fofos} fofas</span>
          ${st.falhas ? `<span>⚠️ ${st.falhas} com problema</span>` : ''}<span>⚡ ${n.vel ? n.vel.toFixed(1) : '…'} por min</span>
          <span>⏳ faltam ${n.resta.toLocaleString('pt-BR')} · ~${n.eta}</span></div>
        ${st.modo === 'sequencia' && st.sequencia[st.seqIdx] ? `<p class="cc-agora">Obra ${st.seqIdx + 1} de ${st.sequencia.length}: <b>${esc(st.sequencia[st.seqIdx].titulo)}</b></p>` : ''}
        <p class="cc-agora">${ativos.length} capítulo(s) em andamento · análise em ${st.analisando || 1} núcleo(s)</p>
        <div class="cc-ativos">${ativos.slice(0, 10).map((a) => `<span><i class="cc-gira"></i> ${esc(a.titulo || 'obra')} · cap. ${esc(a.numero)}</span>`).join('') || '<span>Buscando a fila…</span>'}${ativos.length > 10 ? `<span>+${ativos.length - 10}</span>` : ''}</div>`
        : (st.erro ? `<p class="vazio">Erro: ${esc(st.erro)}</p>` : '');
      // últimas capas (desta rodada; sem rodada, as últimas salvas no banco)
      const ult = st.ultimos.length ? st.ultimos : (r?.ultimas || []);
      caixa.querySelector('#cc-ultimas').innerHTML = ult.length ? ult.slice(0, 12).map((u) => `
        <a class="cc-ult" href="#obra/${u.obra_id}" title="${esc(u.titulo)} — cap. ${esc(u.numero)}">
          ${htmlMiniCapa(u)}${u.fofura >= 0.5 ? '<em class="cc-fofo">💗</em>' : ''}<small>${esc(u.titulo)}<br/>cap. ${esc(u.numero)}</small></a>`).join('')
        : '<p class="vazio">Nenhuma capa da versão nova ainda. Toque em ▶ Iniciar.</p>';
    };
    ouvintes.add(pintar);
    caixa.querySelectorAll('[data-ccmodo]').forEach((b) => (b.onclick = () => { st.modo = b.dataset.ccmodo; guardar('modo', st.modo); pintar(); }));
    caixa.querySelectorAll('[data-ccjuntos]').forEach((b) => (b.onclick = () => { st.juntos = Number(b.dataset.ccjuntos); guardar('juntos', st.juntos); pintar(); }));
    caixa.querySelector('#cc-obra').onchange = (e) => { st.obra = Number(e.target.value) || null; if (st.obra) guardar('obra', st.obra); };
    caixa.querySelector('#cc-iniciar').onclick = () => {
      if (st.rodando) return pausar();
      if (st.modo === 'obra' && !st.obra) return toast('Escolha a obra primeiro.');
      iniciar();
    };
    pintar();
    carregarResumo();
    if (window.lucide) lucide.createIcons();
  }

  return {
    VERSAO, st, iniciar, pausar, montar, html, carregarResumo, enviarMiniatura,
    ouvir: (f) => { ouvintes.add(f); return () => ouvintes.delete(f); },
    aoSalvarCapa: (f) => { aoSalvar.add(f); return () => aoSalvar.delete(f); },
    avisarCapaSalva: (m) => aoSalvar.forEach((f) => { try { f(m); } catch (_) { /* tela fechada */ } }),
  };
})();
