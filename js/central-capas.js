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
  const padraoJuntos = Math.min(4, Math.max(1, Math.floor((navigator.hardwareConcurrency || 4) / 2)));

  const st = {
    rodando: false, parando: false, modo: guardado('modo', 'todas'), obra: Number(guardado('obra', 0)) || null,
    juntos: Number(guardado('juntos', padraoJuntos)) || padraoJuntos,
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
      const { data, error } = await sb.rpc('capas_fila_equipe', { p_qtd: 24, p_pular: [...pular], p_obra: obra, p_variado: st.modo === 'todas' });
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
  function noWorker(w, cap, auth, limite = 240000) {
    return new Promise((ok, falha) => {
      const t = setTimeout(() => falha(new Error('demorou demais')), limite);
      w.onmessage = (e) => { clearTimeout(t); ok(e.data); };
      w.onerror = (e) => { clearTimeout(t); falha(new Error(e.message || 'erro no trabalhador')); };
      w.postMessage(cap.capa ? { id: cap.id, capa: cap.capa, auth } : { id: cap.id, paginas: cap.paginas, auth });
    });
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
  async function trabalhador(n) {
    let w = novoWorker();
    try {
      while (st.rodando && !st.parando) {
        const cap = (await proximo()) || (await proximaMini());
        if (!cap) break;
        st.ativos[n] = { id: cap.id, numero: cap.numero, obra_id: cap.obra_id, titulo: titulo(cap.obra_id), desde: Date.now() }; avisar();
        let r;
        try {
          const { data: { session } } = await sb.auth.getSession();
          r = await noWorker(w, cap, { token: session?.access_token, base: SUPABASE_URL, chave: SUPABASE_ANON_KEY });
        } catch (e) { w.terminate(); w = novoWorker(); r = { ok: false, erro: e.message }; }
        delete st.ativos[n];
        await registrar(cap, r);
        avisar();
      }
    } finally { w.terminate(); delete st.ativos[n]; }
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
    const juntos = Math.min(Math.max(st.juntos, 1), 8);
    await Promise.all(Array.from({ length: juntos }, (_, n) => trabalhador(n)));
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
        <div class="cc-juntos"><span>Ao mesmo tempo</span>${[1, 2, 3, 4, 6].map((n) => `<button type="button" class="chip-per" data-ccjuntos="${n}">${n}</button>`).join('')}</div>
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
      caixa.querySelectorAll('[data-ccjuntos]').forEach((b) => { b.classList.toggle('sel', Number(b.dataset.ccjuntos) === st.juntos); b.disabled = st.rodando; });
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
        <div class="cc-ativos">${ativos.map((a) => `<span><i class="cc-gira"></i> ${esc(a.titulo || 'obra')} · cap. ${esc(a.numero)}</span>`).join('') || '<span>Buscando a fila…</span>'}</div>`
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
