// MotiScan — Painel Admin (Supabase)
const { SUPABASE_URL, SUPABASE_ANON_KEY } = window.MOTI_CONFIG;
// Login obrigatório sempre: a sessão fica só nesta aba (sessionStorage) e some ao fechar o painel
try { Object.keys(localStorage).filter((k) => /^sb-.*-auth-token/.test(k) || k === 'moti_temporaria').forEach((k) => localStorage.removeItem(k)); } catch (_) {}
const armazenamentoAba = (() => { try { sessionStorage.setItem('_t', '1'); sessionStorage.removeItem('_t'); return sessionStorage; } catch (_) { return undefined; } })();
// Barra de carregamento no topo enquanto há pedidos ao servidor (mostra que o clique foi recebido)
let pedidosAbertos = 0, tBarra;
function barraCarregando(delta) {
  pedidosAbertos = Math.max(0, pedidosAbertos + delta);
  const b = document.getElementById('carregando'); if (!b) return;
  clearTimeout(tBarra);
  if (pedidosAbertos) b.classList.add('ativo'); else tBarra = setTimeout(() => b.classList.remove('ativo'), 150);
}
const fetchContado = async (...args) => { barraCarregando(1); try { return await fetch(...args); } finally { barraCarregando(-1); } };
const sb = supabase.createClient(SUPABASE_URL, SUPABASE_ANON_KEY, { auth: { storage: armazenamentoAba, persistSession: !!armazenamentoAba }, global: { fetch: fetchContado } });
const $ = (s) => document.querySelector(s);
const $$ = (s) => document.querySelectorAll(s);
const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const curto = (v, n = 80) => { const s = String(v ?? ''); return esc(s.length > n ? s.slice(0, n) + '…' : s); };
const data = (d) => (d ? new Date(d).toLocaleDateString('pt-BR') : '—');
let categorias = [];
let usuarioAtual = null;
let cargoAtual = null;
// Moderador só envia obras: vê apenas Obras, Nova Obra e Editar Obra (apaga só as dele, pela lixeira)
const ROTAS_MODERADOR = ['obras', 'obra', 'comentarios', 'apk'];
const ehAdmin = () => cargoAtual === 'admin';
// acesso de cada moderador (o admin liga/desliga na página Equipe; o banco também confere)
const PERMISSOES = [
  ['publicar_direto', 'Publicar sem aprovação', 'Obras, capítulos e edições entram direto no app, sem passar pelo Moderado', false, 'zap'],
  ['apagar_obras', 'Apagar as próprias obras', 'Mandar para a lixeira as obras que enviou (e restaurar)', true, 'trash-2'],
  ['comentarios', 'Comentários', 'Ver e apagar comentários das obras que enviou', true, 'message-circle'],
  ['importar', 'Importar do AniList', 'Puxar capa, sinopse e dados de obras do AniList', true, 'download'],
  ['apk', 'Baixar o APK', 'Ver a página Baixar APK com o app mais recente', true, 'smartphone'],
];
let permissoesAtuais = {};
const pode = (k) => ehAdmin() || (permissoesAtuais[k] ?? PERMISSOES.find((x) => x[0] === k)?.[3] ?? false);
const semAprovacao = () => pode('publicar_direto');
const rotasModerador = () => ROTAS_MODERADOR.filter((r) => (r !== 'comentarios' || pode('comentarios')) && (r !== 'apk' || pode('apk')));

// [rota, nome, ícone, seção do menu]
const MENU = [
  ['painel', 'Painel', 'house', ''],
  ['obras', 'Obras', 'book-open', 'Conteúdo'], ['categorias', 'Categorias', 'tag', 'Conteúdo'], ['vitrine', 'Vitrine', 'gallery-horizontal', 'Conteúdo'],
  ['usuarios', 'Usuários', 'users', 'Leitores'], ['comentarios', 'Comentários', 'message-circle', 'Leitores'], ['avatares', 'Fotos de perfil', 'circle-user-round', 'Leitores'], ['gemas', 'Gemas', 'gem', 'Leitores'], ['medalhas', 'Medalhas', 'medal', 'Leitores'],
  ['anuncios', 'Anúncios', 'megaphone', 'Divulgação'], ['ads', 'Ads Unity', 'box', 'Divulgação'],
  ['analises', 'Análises', 'activity', 'Equipe'], ['moderado', 'Moderado', 'shield-check', 'Equipe'], ['equipe', 'Equipe', 'users-round', 'Equipe'], ['config', 'Configuração', 'settings', 'Equipe'],
  ['apk', 'Baixar APK', 'smartphone', 'App'],
];
let pendentesMod = 0;
let comNovos = 0; // comentários novos desde a última visita à página Comentários
const STATUS_OBRA = { em_andamento: 'Em andamento', completo: 'Completo', hiato: 'Hiato' };

// ================= Utilidades =================
function toast(msg) {
  const t = $('#toast'); t.textContent = msg; t.classList.remove('com-acao'); t.classList.add('ver');
  clearTimeout(t._t); t._t = setTimeout(() => t.classList.remove('ver'), 2600);
}
function toastAcao(msg, rotuloBtn, acao) {
  const t = $('#toast'); t.innerHTML = `${esc(msg)} <button type="button" class="toast-btn">${esc(rotuloBtn)}</button>`;
  t.classList.add('ver', 'com-acao');
  t.querySelector('button').onclick = () => { t.classList.remove('ver', 'com-acao'); acao(); };
  clearTimeout(t._t); t._t = setTimeout(() => t.classList.remove('ver', 'com-acao'), 7000);
}
function erro(e) { if (e) { toast('Erro: ' + e.message); return true; } return false; }
// Modo leve: em celular fraco (ou se a pessoa escolher) desliga pétalas, brilhos e animações que ficam
// rodando o tempo todo — o painel fica bem mais fluido. A escolha fica guardada neste aparelho.
function modoLeveAuto() {
  const c = navigator.connection || {};
  return (navigator.deviceMemory || 8) <= 4 || (navigator.hardwareConcurrency || 8) <= 4 || !!c.saveData
    || matchMedia('(prefers-reduced-motion: reduce)').matches;
}
function aplicarModoLeve() {
  const escolha = ler('localStorage', 'motiscan_leve'); // '1', '0' ou nada (automático)
  const leve = escolha === '1' || (escolha !== '0' && modoLeveAuto());
  document.body.classList.toggle('leve', leve);
  const b = document.getElementById('btn-leve');
  if (b) b.querySelector('span').textContent = leve ? 'Modo leve: ligado' : 'Modo leve: desligado';
  return leve;
}
function petalas() {
  if (aplicarModoLeve()) return;
  const box = $('#petalas');
  if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  // celular fraco (poucos núcleos/memória): menos pétalas
  const fraco = (navigator.hardwareConcurrency || 8) <= 4 || (navigator.deviceMemory || 8) <= 3;
  document.addEventListener('visibilitychange', () => document.body.classList.toggle('aba-oculta', document.hidden));
  for (let i = 0; i < (innerWidth < 700 ? (fraco ? 2 : 3) : 6); i++) {
    const p = document.createElement('i'); p.className = 'petala';
    p.style.left = Math.random() * 110 + '%';
    p.style.animationDuration = 8 + Math.random() * 10 + 's';
    p.style.animationDelay = -Math.random() * 15 + 's';
    box.appendChild(p);
  }
}
function cabecalho(titulo, desc, botao = '', icone = 'flower') {
  return `<div class="cab-banner"><div class="ondas" aria-hidden="true"></div><img src="assets/galho.webp" class="cab-galho" alt=""/>
    <div class="cab-ic"><i data-lucide="${icone}"></i></div>
    <div class="cab-txt"><h1>${titulo}</h1><p>${desc}</p></div>${botao ? `<div class="cab-acoes">${botao}</div>` : ''}</div>`;
}
// tipo do arquivo pelo nome (arquivos tirados de ZIP chegam sem tipo e iam todos como JPEG)
const TIPOS_IMG = { png: 'image/png', webp: 'image/webp', gif: 'image/gif', avif: 'image/avif', bmp: 'image/bmp', jpg: 'image/jpeg', jpeg: 'image/jpeg' };
const tipoPorNome = (nome) => TIPOS_IMG[String(nome).split('.').pop().toLowerCase()] || 'image/jpeg';
async function upload(arquivo, pasta) {
  const nome = `${pasta}/${Date.now()}-${Math.random().toString(36).slice(2, 7)}-${arquivo.name.replace(/[^\w.-]/g, '_')}`;
  // até 3 tentativas: internet de celular costuma falhar no meio de capítulos grandes
  for (let tentativa = 1; ; tentativa++) {
    const { error } = await sb.storage.from('midia').upload(nome, arquivo, { cacheControl: '31536000', contentType: arquivo.type || tipoPorNome(arquivo.name) });
    if (!error) break;
    if (tentativa >= 3 || /exists|duplicate|policy|row-level/i.test(error.message)) throw error;
    await new Promise((ok) => setTimeout(ok, 800 * tentativa));
  }
  return sb.storage.from('midia').getPublicUrl(nome).data.publicUrl;
}
// Envia várias páginas ao mesmo tempo (4 por vez), mantendo a ordem original
async function enviarPaginas(arquivos, pasta, avisar) {
  const urls = new Array(arquivos.length); let prox = 0, feitas = 0;
  const trabalhador = async () => {
    while (prox < arquivos.length) {
      const i = prox++;
      urls[i] = await upload(arquivos[i], pasta);
      avisar(`Enviando páginas… ${++feitas} de ${arquivos.length}`);
    }
  };
  try { await Promise.all(Array.from({ length: Math.min(4, arquivos.length) }, trabalhador)); }
  catch (e) { prox = arquivos.length; apagarArquivos(urls.filter(Boolean)).catch(() => {}); throw e; } // não deixa páginas soltas
  return urls;
}
// Apaga do bucket "midia" os arquivos que o próprio painel enviou (links de fora são ignorados)
const PREFIXO_MIDIA = '/storage/v1/object/public/midia/';
async function apagarArquivos(urls) {
  const nomes = (urls || []).filter((u) => typeof u === 'string' && u.startsWith(SUPABASE_URL) && u.includes(PREFIXO_MIDIA))
    .map((u) => decodeURIComponent(u.split(PREFIXO_MIDIA)[1].split('?')[0]));
  for (let i = 0; i < nomes.length; i += 100) await sb.storage.from('midia').remove(nomes.slice(i, i + 100));
}

// ---------- Modal com formulário ----------
// campos: {k, l, t: text|textarea|select|bool|categoria|imagem|numero, op, req}
// "Nome — explicação" vira título em negrito + dica pequena embaixo
const rotulo = (l) => {
  const i = String(l).indexOf(' — ');
  return i < 0 ? l : `<span class="rot-tit">${l.slice(0, i)}</span><small class="rot-dica">${l.slice(i + 3)}</small>`;
};
function campoHtml(c, v) {
  const val = v ?? '';
  c = { ...c, l: c.t === 'nota' ? c.l : rotulo(c.l) };
  switch (c.t) {
    case 'bool': return `<label class="opcao ${c.perigo ? 'perigo' : ''}"><span class="chave"><input type="checkbox" name="${c.k}" ${v ?? c.padrao ?? true ? 'checked' : ''}/><span></span></span><span class="opcao-txt">${c.l}</span></label>`;
    case 'textarea': return `<label>${c.l}<textarea name="${c.k}" rows="3">${esc(val)}</textarea></label>`;
    case 'select': return `<label>${c.l}<select name="${c.k}">${c.op.map(([o, n]) => `<option value="${o}" ${o === val ? 'selected' : ''}>${n}</option>`).join('')}</select></label>`;
    case 'categoria': return `<label>${c.l}<select name="${c.k}"><option value="">—</option>${categorias.map((o) => `<option value="${o.id}" ${o.id === v ? 'selected' : ''}>${esc(o.nome)}</option>`).join('')}</select></label>`;
    case 'imagem': return `<label>${c.l}<div class="up"><img class="prev" src="${esc(val)}" ${val ? '' : 'hidden'}/>
      <input type="file" accept="image/*" data-img="${c.k}"/><input name="${c.k}" value="${esc(val)}" placeholder="ou cole uma URL"/></div></label>`;
    case 'numero': return `<label>${c.l}<input type="number" step="any" name="${c.k}" value="${esc(val)}" ${c.req ? 'required' : ''}/></label>`;
    case 'datahora': {
      const d = val ? new Date(val) : null;
      const local = d && !isNaN(d) ? new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16) : '';
      return `<label>${c.l}<input type="datetime-local" name="${c.k}" value="${local}"/></label>`;
    }
    case 'nota': return `<p class="nota">${c.l}</p>`;
    default: return `<label>${c.l}<input name="${c.k}" value="${esc(val)}" ${c.req ? 'required' : ''}/></label>`;
  }
}
// ícone fofo no topo de cada janela de formulário, conforme o assunto
const iconeForm = (t) => (/categoria/i.test(t) ? 'tag' : /an[uú]ncio/i.test(t) ? 'megaphone' : /slide|vitrine/i.test(t) ? 'gallery-horizontal'
  : /pacote/i.test(t) ? 'gem' : /placement|unity/i.test(t) ? 'box' : /usu[aá]rio|renomear/i.test(t) ? 'user' : 'sparkles');
function formulario({ titulo, campos, valores = {}, pasta = 'geral', extra = '', aoSalvar }) {
  $('#modal-box').innerHTML = `<div class="form-cab"><span class="form-ic"><i data-lucide="${iconeForm(titulo)}"></i></span><h3>${titulo}</h3>
      <button type="button" class="fechar-x" id="fechar-form" aria-label="Fechar"><i data-lucide="x"></i></button></div>
    <form id="form-reg">${campos.map((c) => campoHtml(c, valores[c.k])).join('')}${extra}
    <div class="modal-acoes"><button type="button" class="btn" id="cancelar">Cancelar</button>
    <button class="btn btn-primario" id="salvar"><i data-lucide="check"></i> Salvar</button></div></form>`;
  $('#modal').classList.remove('hidden');
  $('#cancelar').onclick = $('#fechar-form').onclick = fecharModal;
  // no computador já deixa o cursor no primeiro campo (no celular não, para o teclado não pular na cara)
  if (matchMedia('(pointer: fine)').matches) setTimeout(() => $('#form-reg input:not([type=checkbox]):not([type=file]), #form-reg select, #form-reg textarea')?.focus(), 60);
  $$('[data-img]').forEach((inp) => (inp.onchange = () => {
    const prev = inp.parentElement.querySelector('.prev');
    if (inp.files[0]) { prev.src = URL.createObjectURL(inp.files[0]); prev.hidden = false; }
  }));
  $('#form-reg').onsubmit = async (e) => {
    e.preventDefault();
    const f = e.target; const btn = $('#salvar'); btn.disabled = true; btn.textContent = 'Salvando…';
    try {
      const dados = {};
      for (const c of campos.filter((c2) => c2.k)) {
        const el = f.elements[c.k];
        if (c.t === 'bool') dados[c.k] = el.checked;
        else if (c.t === 'categoria') dados[c.k] = el.value ? Number(el.value) : null;
        else if (c.t === 'numero') dados[c.k] = el.value === '' ? null : Number(el.value);
        else if (c.t === 'datahora') dados[c.k] = el.value ? new Date(el.value).toISOString() : null;
        else if (c.t === 'imagem') {
          const arq = f.querySelector(`[data-img="${c.k}"]`).files[0];
          dados[c.k] = arq ? await upload(arq, pasta) : el.value.trim() || null;
        } else dados[c.k] = el.value.trim() || null;
      }
      const ok = await aoSalvar(dados, f);
      if (ok !== false) { fecharModal(); toast('Salvo! 🌸'); }
    } catch (e2) { toast('Erro: ' + e2.message); }
    btn.disabled = false; btn.innerHTML = '<i data-lucide="check"></i> Salvar';
  };
}
function fecharModal() { $('#modal').classList.add('hidden'); $('#modal-box').classList.remove('largo', 'modal-cap', 'modal-busca', 'modo-yaoi'); }
// não fecha a janela no meio de um envio (botão desativado = salvando)
const modalOcupado = () => !!$('#modal-box').querySelector('#salvar:disabled, #ec-salvar:disabled, #ani-importar:disabled, #bm-importar:disabled');
$('#modal').addEventListener('click', (e) => { if (e.target.id === 'modal' && !modalOcupado()) fecharModal(); });
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape' && !$('#modal').classList.contains('hidden') && !modalOcupado()) fecharModal();
});

async function excluir(tabela, campo, valor, depois, msg = 'Tem certeza que quer excluir?') {
  if (!confirm(msg)) return false;
  const { error } = await sb.from(tabela).delete().eq(campo, valor);
  if (erro(error)) return false;
  toast('Excluído!'); depois();
  return true;
}

// ================= Lixeira de obras =================
// Apagar manda para a lixeira: a obra some do app na hora e pode voltar por 30 dias.
const DIAS_LIXEIRA = 30;
async function moverLixeira(ids, depois) {
  ids = (Array.isArray(ids) ? ids : [ids]).map(Number);
  const msg = ids.length > 1 ? `Mandar ${ids.length} obras para a lixeira?` : 'Mandar esta obra para a lixeira?';
  if (!confirm(`${msg}\n\nEla some do app na hora, mas dá para restaurar por ${DIAS_LIXEIRA} dias.`)) return false;
  const { data: n, error } = await sb.rpc('obra_lixeira', { p_ids: ids, p_restaurar: false });
  if (erro(error)) return false;
  if (!n) { toast('Você só pode apagar as obras que você enviou'); return false; }
  toastAcao(n > 1 ? `${n} obras foram para a lixeira` : 'Obra foi para a lixeira', 'Desfazer', async () => {
    if (!erro((await sb.rpc('obra_lixeira', { p_ids: ids, p_restaurar: true })).error)) { toast('Voltou! 🌸'); depois?.(); }
  });
  depois?.();
  return true;
}
async function restaurarLixeira(ids) {
  const { data: n, error } = await sb.rpc('obra_lixeira', { p_ids: ids.map(Number), p_restaurar: true });
  if (erro(error)) return 0;
  toast(n > 1 ? `${n} obras restauradas 🌸` : 'Obra restaurada 🌸');
  return n;
}
// apaga de vez (só admin): capítulos, páginas enviadas e a obra
async function apagarDeVez(ids) {
  ids = ids.map(Number);
  const caps = await Promise.all(ids.map((id) => sb.rpc('caps_equipe', { p_obra: id }).then((r) => r.data || [])));
  const { error } = await sb.from('obras').delete().in('id', ids);
  if (erro(error)) return false;
  apagarArquivos(caps.flat().flatMap((c) => c.paginas || [])).catch(() => {});
  return true;
}
const diasRestantes = (d) => Math.max(0, DIAS_LIXEIRA - Math.floor((Date.now() - new Date(d)) / 864e5));
async function contarLixeira() {
  let q = sb.from('obras').select('id', { count: 'exact', head: true }).eq('publicacao', 'lixeira');
  if (!ehAdmin()) q = q.eq('criado_por', usuarioAtual.id);
  return (await q).count || 0;
}
async function abrirLixeira(aoMudar) {
  $('#modal-box').classList.add('largo');
  $('#modal-box').innerHTML = `<div class="form-cab"><span class="form-ic"><i data-lucide="trash-2"></i></span><h3>Lixeira de obras</h3></div>
    <p class="desc" style="margin:0 0 12px">As obras ficam aqui por <b>${DIAS_LIXEIRA} dias</b> e não aparecem no app. Depois disso ${ehAdmin() ? 'são apagadas de vez (com capítulos e páginas)' : 'um admin apaga de vez'}.</p>
    <div class="barra-topo lixeira-barra">
      <label class="check" style="margin:0"><input type="checkbox" id="lx-todas"/> Marcar todas</label>
      <span class="barra-topo" style="margin:0">
        <button class="btn" id="lx-restaurar" disabled><i data-lucide="undo-2"></i> Restaurar</button>
        ${ehAdmin() ? '<button class="btn btn-perigo" id="lx-apagar" disabled><i data-lucide="flame"></i> Apagar de vez</button>' : ''}</span>
    </div>
    <div id="lx-lista" class="lixeira-lista"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div>
    <div class="modal-acoes">${ehAdmin() ? '<button class="btn btn-perigo" id="lx-esvaziar"><i data-lucide="trash"></i> Esvaziar lixeira</button>' : ''}
      <button class="btn" id="cancelar">Fechar</button></div>`;
  $('#modal').classList.remove('hidden');
  $('#cancelar').onclick = fecharModal;
  const marcadas = () => [...$$('[data-lx]:checked')].map((c) => Number(c.dataset.lx));
  const atualizar = () => {
    const n = marcadas().length;
    $('#lx-restaurar').disabled = !n; if ($('#lx-apagar')) $('#lx-apagar').disabled = !n;
  };
  async function carregar() {
    let q = sb.from('obras').select('id, titulo, capa_url, publico, apagada_em, publicacao_antes, capitulos(count), quem:perfis!obras_apagada_por_fkey(nome, email)')
      .eq('publicacao', 'lixeira').order('apagada_em', { ascending: false }).limit(500);
    if (!ehAdmin()) q = q.eq('criado_por', usuarioAtual.id);
    let { data: lista, error } = await q;
    if (error) return ($('#lx-lista').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    // admin: o que passou dos 30 dias é apagado de vez agora
    const vencidas = ehAdmin() ? lista.filter((o) => o.apagada_em && diasRestantes(o.apagada_em) <= 0) : [];
    if (vencidas.length && await apagarDeVez(vencidas.map((o) => o.id))) {
      lista = lista.filter((o) => !vencidas.includes(o));
      toast(`${vencidas.length} obra(s) antigas da lixeira foram apagadas de vez`);
    }
    $('#lx-todas').checked = false;
    $('#lx-lista').innerHTML = lista.length ? lista.map((o) => {
      const d = diasRestantes(o.apagada_em);
      const quem = o.quem ? esc(o.quem.nome || o.quem.email) : 'alguém';
      return `<label class="lixeira-item"><input type="checkbox" data-lx="${o.id}"/>
        <img src="${esc(o.capa_url || 'assets/moti.webp')}" loading="lazy" decoding="async"/>
        <span class="lixeira-txt"><b>${esc(o.titulo)}</b>
          <small>${o.publico === 'yaoi' ? '💙 Yaoi' : '🌸 Shoujo'} · ${o.capitulos?.[0]?.count ?? 0} cap. · apagada ${data(o.apagada_em)} por ${quem}</small></span>
        <span class="lixeira-dias ${d <= 5 ? 'urgente' : ''}" title="Dias até apagar de vez">${d} ${d === 1 ? 'dia' : 'dias'}</span></label>`;
    }).join('') : '<p class="vazio">A lixeira está vazia ✨</p>';
    if ($('#lx-esvaziar')) $('#lx-esvaziar').disabled = !lista.length;
    $$('[data-lx]').forEach((c) => (c.onchange = atualizar));
    atualizar(); desenharIcones();
  }
  $('#lx-todas').onchange = (e) => { $$('[data-lx]').forEach((c) => (c.checked = e.target.checked)); atualizar(); };
  $('#lx-restaurar').onclick = async () => { if (await restaurarLixeira(marcadas())) { carregar(); aoMudar?.(); } };
  $('#lx-apagar')?.addEventListener('click', async () => {
    const ids = marcadas(); if (!ids.length) return;
    if (!confirm(`Apagar ${ids.length} obra(s) DE VEZ?\n\nCapítulos, páginas e comentários somem para sempre. Não dá para desfazer.`)) return;
    if (await apagarDeVez(ids)) { toast('Apagadas de vez'); carregar(); aoMudar?.(); }
  });
  $('#lx-esvaziar')?.addEventListener('click', async () => {
    const ids = [...$$('[data-lx]')].map((c) => Number(c.dataset.lx)); if (!ids.length) return;
    if (!confirm(`Esvaziar a lixeira? ${ids.length} obra(s) serão apagadas DE VEZ, com capítulos e páginas.`)) return;
    if (await apagarDeVez(ids)) { toast('Lixeira esvaziada ✨'); carregar(); aoMudar?.(); }
  });
  carregar();
}

// ================= Autenticação =================
async function checarSessao() {
  let { data: { session } } = await sb.auth.getSession();
  if (!session) return mostrarLogin();
  const { data: perfil } = await sb.from('perfis').select('nome, cargo, banido, permissoes').eq('id', session.user.id).maybeSingle();
  if (!perfil || !['admin', 'moderador'].includes(perfil.cargo) || perfil.banido) {
    await sb.auth.signOut();
    return mostrarLogin(perfil?.banido ? 'Esta conta está banida.' : 'Esta conta não tem permissão para entrar no painel.');
  }
  usuarioAtual = session.user;
  cargoAtual = perfil.cargo;
  permissoesAtuais = perfil.permissoes || {};
  document.body.classList.toggle('papel-moderador', cargoAtual !== 'admin');
  document.body.classList.toggle('sem-apagar', !pode('apagar_obras'));
  document.body.classList.toggle('sem-importar', !pode('importar'));
  document.body.classList.toggle('sem-comentarios', !pode('comentarios'));
  $('.user-txt small').textContent = cargoAtual === 'admin' ? 'Administrador' : 'Moderador';
  $('#user-nome').textContent = perfil.nome || session.user.email;
  $('#avatar').textContent = (perfil.nome || session.user.email)[0].toUpperCase();
  $('#avatar').dataset.foto = session.user.id; // vira a foto do perfil do app, se tiver
  $('#tela-login').classList.add('hidden');
  $('#tela-app').classList.remove('hidden');
  await carregarCategorias();
  navegar();
  atualizarSino();
}
function mostrarLogin(msg = '') {
  $('#tela-app').classList.add('hidden');
  $('#tela-login').classList.remove('hidden');
  avisoLogin(msg);
}
// ---------- Tela de login ----------
const guardar = (tipo, k, v) => { try { v === null ? window[tipo].removeItem(k) : window[tipo].setItem(k, v); } catch (_) {} };
const ler = (tipo, k) => { try { return window[tipo].getItem(k); } catch (_) { return null; } };
function avisoLogin(msg, ok = false) { const p = $('#login-erro'); p.textContent = msg; p.classList.toggle('ok', ok); }
// o painel é só da equipe: não tem cadastro aqui (leitores criam conta no app)
$('#ver-senha').onclick = () => {
  const inp = $('#login-senha'); const ver = inp.type === 'password';
  inp.type = ver ? 'text' : 'password';
  $('#ver-senha').innerHTML = `<i data-lucide="${ver ? 'eye' : 'eye-off'}"></i>`;
};
$('#esqueci').onclick = async (e) => {
  e.preventDefault();
  const email = $('#login-email').value.trim();
  if (!email) return avisoLogin('Digite seu e-mail acima e toque em "Esqueceu a senha?" de novo.');
  const { error } = await sb.auth.resetPasswordForEmail(email, { redirectTo: location.origin + location.pathname });
  avisoLogin(error ? 'Não foi possível enviar: ' + error.message : 'Enviamos um link para redefinir sua senha. Confira seu e-mail.', !error);
};
$$('[data-site]').forEach((a) => (a.onclick = (e) => {
  const base = window.MOTI_CONFIG.SITE_URL; if (!base) { e.preventDefault(); return; }
  a.href = base.replace(/\/$/, '') + a.dataset.site;
}));
$('#form-login').addEventListener('submit', async (e) => {
  e.preventDefault();
  const email = $('#login-email').value.trim(), senha = $('#login-senha').value;
  if (!email || !senha) return avisoLogin('Preencha e-mail e senha.');
  if (senha.length < 6) return avisoLogin('A senha precisa ter pelo menos 6 caracteres.');
  const btn = $('#btn-entrar'); const txt = btn.innerHTML; btn.disabled = true;
  btn.querySelector('span').textContent = 'Entrando…';
  const { error } = await sb.auth.signInWithPassword({ email, password: senha });
  btn.disabled = false; btn.innerHTML = txt;
  if (error) return avisoLogin(/confirm/i.test(error.message) ? 'Confirme seu e-mail antes de entrar.' : 'E-mail ou senha incorretos.');
  checarSessao();
});
$('#btn-sair').addEventListener('click', async () => { await sb.auth.signOut(); mostrarLogin(); });
$('#btn-leve').addEventListener('click', () => {
  const agora = document.body.classList.contains('leve');
  guardar('localStorage', 'motiscan_leve', agora ? '0' : '1');
  if (aplicarModoLeve()) $('#petalas').innerHTML = ''; else if (!$('#petalas').children.length) petalas();
  toast(agora ? 'Modo leve desligado ✨' : 'Modo leve ligado: menos animações, painel mais rápido ⚡');
});
async function carregarCategorias() {
  const { data: d } = await sb.from('categorias').select('id, nome').order('nome');
  categorias = d || [];
}

// ================= Fotos de perfil das contas =================
// A foto de cada conta é a do perfil principal do app (ou o primeiro perfil com foto).
// Qualquer elemento com data-foto="<id da conta>" troca a letra pela foto sozinho.
const fotosContas = {};
async function fotosDasContas(uids) {
  const faltam = [...new Set(uids.filter(Boolean))].filter((u) => !(u in fotosContas));
  if (faltam.length) {
    faltam.forEach((u) => (fotosContas[u] = null));
    for (let i = 0; i < faltam.length; i += 150) {
      const lote = faltam.slice(i, i + 150);
      const { data: pls } = await sb.from('perfis_leitor').select('user_id, avatar_id, principal').in('user_id', lote);
      const ids = [...new Set((pls || []).map((p) => p.avatar_id).filter(Boolean))];
      const { data: avs } = ids.length ? await sb.from('avatares').select('id, url').in('id', ids) : { data: [] };
      const urlDe = Object.fromEntries((avs || []).map((a) => [a.id, a.url]));
      lote.forEach((u) => {
        const meus = (pls || []).filter((p) => p.user_id === u && urlDe[p.avatar_id]);
        const escolhido = meus.find((p) => p.principal) || meus[0];
        fotosContas[u] = escolhido ? urlDe[escolhido.avatar_id] : null;
      });
    }
  }
  return fotosContas;
}
let fotosTimer;
function aplicarFotos() {
  clearTimeout(fotosTimer);
  fotosTimer = setTimeout(async () => {
    const els = [...document.querySelectorAll('[data-foto]:not(.com-foto)')];
    if (!els.length) return;
    const mapa = await fotosDasContas(els.map((e) => e.dataset.foto));
    els.forEach((e) => {
      const url = mapa[e.dataset.foto];
      if (!url) return;
      e.classList.add('com-foto');
      e.innerHTML = `<img src="${esc(url)}" alt="" loading="lazy" referrerpolicy="no-referrer"/>`;
    });
  }, 60);
}
new MutationObserver((ms) => { if (ms.some((m) => m.addedNodes.length || m.type === 'attributes')) aplicarFotos(); })
  .observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['data-foto'] });

// ================= Navegação =================
const PAGINAS = {
  painel: paginaPainel, obras: paginaObras, obra: paginaObra, usuarios: paginaUsuarios,
  categorias: paginaCategorias, anuncios: paginaAnuncios, ads: paginaAds, gemas: paginaGemas, vitrine: paginaVitrine, medalhas: paginaMedalhas, analises: paginaAnalises,
  moderado: paginaModerado, config: paginaConfig, comentarios: paginaComentarios, equipe: paginaEquipe, apk: paginaApk, avatares: paginaAvatares,
};
let navId = 0;
const navAtual = () => { const n = navId; return () => n === navId; };
function navegar() {
  navId++;
  const pg = $('#pagina'); pg.classList.remove('entrando'); void pg.offsetWidth; pg.classList.add('entrando');
  window.scrollTo(0, 0);
  let [rota, param, extra] = (location.hash.slice(1) || (ehAdmin() ? 'painel' : 'obras')).split('/');
  if (!ehAdmin() && !rotasModerador().includes(rota)) {
    if (location.hash !== '#obras') { location.replace('#obras'); return; }
    rota = 'obras';
  }
  const menuAtivo = rota === 'obra' ? 'obras' : rota;
  document.body.dataset.rota = PAGINAS[rota] ? rota : 'painel';
  let secao = '';
  $('#menu').innerHTML = MENU.filter(([id]) => ehAdmin() || rotasModerador().includes(id)).map(([id, n, ic, sec]) => {
    const titulo = ehAdmin() && sec && sec !== secao ? `<span class="menu-secao">${sec}</span>` : '';
    secao = sec;
    const nb = id === 'moderado' ? pendentesMod : id === 'comentarios' ? comNovos : 0;
    const bolha = nb ? `<em class="menu-bolha${id === 'comentarios' ? ' bolha-com' : ''}">${nb > 99 ? '99+' : nb}</em>` : '';
    return `${titulo}<a href="#${id}" class="${id === menuAtivo ? 'ativo' : ''}"><i data-lucide="${ic}"></i><span>${n}</span>${bolha}</a>`;
  }).join('');
  $('#sidebar').classList.remove('aberta');
  window.scrollTo(0, 0);
  const nomeMenu = MENU.find((m) => m[0] === menuAtivo)?.[1] || 'Painel';
  $('#migalhas').innerHTML = `<a href="#${ehAdmin() ? 'painel' : 'obras'}"><i data-lucide="house"></i></a>` + (menuAtivo === 'painel' ? '<b>Painel</b>'
    : rota === 'obra' ? `<a href="#obras">Obras</a><i data-lucide="chevron-right"></i><b>${param === 'nova' ? 'Nova Obra' : 'Editar Obra'}</b>`
    : !ehAdmin() ? `<b>${esc(nomeMenu)}</b>`
    : `<a href="#painel">Painel</a><i data-lucide="chevron-right"></i><b>${esc(nomeMenu)}</b>`);
  (PAGINAS[rota] || paginaPainel)(param, extra);
}
const recarregar = () => navegar();
// Aviso de alterações não salvas (editor de obra): a página atual troca esta função
let temAlteracoes = () => false, ultimoHash = location.hash, ignorarHash = false;
window.addEventListener('hashchange', () => {
  if (ignorarHash) { ignorarHash = false; return; }
  if ($('#tela-app').classList.contains('hidden')) return;
  if (temAlteracoes() && !confirm('Você tem alterações não salvas nesta obra. Sair mesmo assim?')) {
    ignorarHash = true; location.hash = ultimoHash; return;
  }
  temAlteracoes = () => false; ultimoHash = location.hash; navegar();
});
window.addEventListener('beforeunload', (e) => { if (temAlteracoes()) { e.preventDefault(); e.returnValue = ''; } });
$('#menu-btn').addEventListener('click', () => $('#sidebar').classList.toggle('aberta'));

// ================= 1. PAINEL =================
async function paginaPainel() {
  const cards = [
    ['obras', 'Obras', 'book-open', '#b26cf0', 'rgba(178,108,240,.3)', 'linear-gradient(90deg,#c27bff,#8f4ce0)'],
    ['capitulos', 'Capítulos', 'layers', '#3fd6b0', 'rgba(50,200,160,.25)', 'linear-gradient(90deg,#5ef0c8,#22a888)'],
    ['perfis', 'Usuários', 'users', '#4fb8ff', 'rgba(79,184,255,.25)', 'linear-gradient(90deg,#5cc8ff,#2f86e8)'],
    ['categorias', 'Categorias', 'tag', '#ffa552', 'rgba(255,140,60,.3)', 'linear-gradient(90deg,#ffc04d,#ff7a2e)'],
    ['anuncios', 'Anúncios', 'megaphone', '#ff6b9e', 'rgba(255,80,140,.3)', 'linear-gradient(90deg,#ff7eb3,#ff3d7f)'],
  ];
  const acoes = [
    ['novo:obra', 'Nova Obra', 'book-open', 1], ['ir:usuarios', 'Adicionar Usuário', 'users', 1],
    ['novo:cat', 'Nova Categoria', 'tag', 1], ['novo:anuncio', 'Novo Anúncio', 'megaphone', 1],
    ['ir:config', 'Configurações', 'settings', 0], ['ir:ads', 'Ads Unity', 'box', 0], ['ir:moderado', 'Ver Moderado', 'shield-check', 0],
  ];
  $('#pagina').innerHTML = `
    <div class="cab cab-painel"><div><span class="saudacao-sub">${saudacao()} ✿</span><h1 class="titulo">Olá, ${esc(primeiroNome())}!</h1>
      <p class="desc">Que bom te ver por aqui. Tudo da MotiScan num lugar só: obras, capítulos, leitores, gemas e o app.</p></div>
      <div class="moti-fala" id="moti-fala">Carregando as novidades…</div>
      <img src="assets/moti.webp" class="moti-cab" alt=""/></div>
    <div class="stats stats-5">${cards.map(([t, n, ic, cor, fundo, barra]) => `
      <div class="stat"><div class="bola" style="background:${fundo};color:${cor};box-shadow:0 0 18px ${fundo}"><i data-lucide="${ic}"></i></div>
        <div style="flex:1"><div class="rot">${n}</div><div class="num" id="n-${t}">…</div>
        <div class="barra"><i id="b-${t}" style="background:${barra}"></i></div>${t === 'capitulos' ? '<small class="stat-extra" id="x-capitulos"></small>' : ''}</div></div>`).join('')}
    </div>
    ${typeof CentralCapas !== 'undefined' ? CentralCapas.html() : ''}
    <div class="caixa"><div class="ondas" aria-hidden="true"></div>
      <h2><i data-lucide="zap"></i> Ações Rápidas</h2>
      <div class="acoes">${acoes.map(([a, n, ic, mais]) => `
        <button class="acao" data-acao="${a}"><span class="ic"><i data-lucide="${ic}"></i>${mais ? '<i data-lucide="plus" class="mais"></i>' : ''}</span>${n}</button>`).join('')}
      </div></div>
    <div class="caixa caixa-ativ" id="caixa-ativ"><h2><i data-lucide="chart-column"></i> Atividade dos últimos 14 dias</h2>
      <div class="ativ-abas">${SERIES_ATIV.map(([k, n, ic], i) => `<button type="button" class="ativ-aba ${i ? '' : 'ativa'}" data-ativ="${k}"><i data-lucide="${ic}"></i>${n}<b id="t-${k}">…</b></button>`).join('')}</div>
      <div class="grafico" id="grafico"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>
    <div class="caixa caixa-prior"><h2><i data-lucide="flame"></i> Prioridades da equipe <small class="h2-dica">quais obras atualizar primeiro</small></h2>
      <p class="desc" style="margin:-4px 0 12px">Calculado pelo ritmo de cada obra (intervalo comum entre capítulos), há quantos dias está sem capítulo e quantos leitores estão esperando (com sino ligado ou já em dia).</p>
      <div id="prioridades" class="lista-prior"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>
    <div class="duas">
      <div class="caixa"><h2><i data-lucide="sparkles"></i> Últimas obras</h2><div id="ultimas" class="lista"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>
      <div class="caixa"><h2><i data-lucide="shield-alert"></i> Aguardando moderação</h2><div id="pendentes" class="lista"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>
    </div>
    ${caixaApp()}`;
  carregarCaixaApp();
  carregarAtividade();
  carregarPrioridades();
  if (typeof CentralCapas !== 'undefined') CentralCapas.montar();
  const novos = { obra: () => formObra(), cat: () => formCategoria(), anuncio: () => formAnuncio() };
  $$('[data-acao]').forEach((b) => (b.onclick = () => {
    const [tipo, alvo] = b.dataset.acao.split(':');
    tipo === 'ir' ? (location.hash = alvo) : novos[alvo]();
  }));

  // tudo em paralelo: contagens, últimas obras e moderação
  const semana = new Date(Date.now() - 7 * 864e5).toISOString();
  const [contagens, { data: ult }, { data: pend }, capsSemana] = await Promise.all([
    Promise.all(cards.map(([t]) => sb.from(t).select('id', { count: 'exact', head: true }).then((r) => r.count ?? 0))),
    sb.from('obras').select('id, titulo, capa_url, created_at').order('created_at', { ascending: false }).limit(5),
    sb.from('moderacao').select('id, tipo, titulo, subtitulo, conteudo, autor, obras(capa_url), enviado:perfis!moderacao_enviado_por_fkey(nome, email)').eq('status', 'pendente').order('created_at', { ascending: false }).limit(5),
    sb.from('capitulos').select('id', { count: 'exact', head: true }).gte('created_at', semana).then((r) => r.count ?? 0),
  ]);
  if (!$('#ultimas')) return; // saiu da página enquanto carregava
  // balão do mochi: o que precisa de atenção hoje
  const nPend = pend?.length || 0;
  $('#moti-fala').innerHTML = nPend ? `Tem <b>${nPend}${nPend >= 5 ? '+' : ''}</b> coisinha${nPend > 1 ? 's' : ''} esperando você na moderação 💌`
    : capsSemana ? `<b>${capsSemana}</b> capítulo${capsSemana > 1 ? 's' : ''} novo${capsSemana > 1 ? 's' : ''} essa semana! Arrasou 🌸`
    : 'Tudo em ordem por aqui. Bora postar capítulo? 🍡';
  const maior = Math.max(...contagens, 1);
  cards.forEach(([t], i) => {
    const el = $('#n-' + t); if (el) el.textContent = contagens[i].toLocaleString('pt-BR');
    const b = $('#b-' + t); if (b) b.style.width = (35 + 60 * Math.log(contagens[i] + 1) / Math.log(maior + 1)) + '%';
  });
  const xc = $('#x-capitulos'); if (xc) xc.textContent = capsSemana ? `+${capsSemana.toLocaleString('pt-BR')} em 7 dias` : 'nenhum novo em 7 dias';
  $('#ultimas').innerHTML = ult?.length ? ult.map((o) => `<a class="item" href="#obra/${o.id}">
      <img src="${esc(o.capa_url || 'assets/moti.webp')}" loading="lazy" decoding="async"/><div><b>${esc(o.titulo)}</b><small>${data(o.created_at)}</small></div></a>`).join('')
    : '<p class="vazio">Nenhuma obra ainda 🌸</p>';
  $('#pendentes').innerHTML = pend?.length ? pend.map((m) => `<a class="item" href="#moderado">
      <img src="${esc(m.obras?.capa_url || 'assets/moti.webp')}" loading="lazy" decoding="async"/>
      <div><b>${esc(m.titulo || '') || curto(m.conteudo, 60) || 'Sem título'}</b>
        <small>${esc(m.subtitulo || curto(m.conteudo, 50))} · por ${esc(m.enviado?.nome || m.enviado?.email || m.autor || 'anônimo')}</small></div>
      <span class="tag tag-${esc(m.tipo)}">${esc((TIPOS_MOD[m.tipo] || [m.tipo])[0])}</span></a>`).join('')
    : '<p class="vazio">Tudo limpo por aqui ✨</p>';
}

// gráfico de barras simples (sem biblioteca): uma barra por dia
const SERIES_ATIV = [['capitulos', 'Capítulos', 'layers'], ['leitores', 'Novos leitores', 'user-plus'], ['gastas', 'Gemas gastas', 'gem'], ['checkins', 'Check-ins', 'calendar-check']];
// Prioridades: obras atrasadas em relação ao próprio ritmo, pesando quem está esperando
async function carregarPrioridades() {
  const caixa = $('#prioridades'); if (!caixa) return;
  const { data: lista, error } = await sb.rpc('painel_prioridades', { p_qtd: 8 });
  if (!$('#prioridades')) return;
  if (error) return (caixa.innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
  const dias = (n) => { const v = Math.round(Number(n)); return `${v} ${v === 1 ? 'dia' : 'dias'}`; };
  caixa.innerHTML = (lista || []).length ? lista.map((p, i) => `<a class="prior-item" href="#obra/${p.id}/capitulos">
      <span class="prior-n">${i + 1}</span>
      <img src="${esc(p.capa_url || 'assets/moti.webp')}" loading="lazy"/>
      <span class="prior-txt"><b>${esc(p.titulo)}</b>
        <small>Cap. ${esc(p.ultimo_cap ?? '—')} · costuma sair a cada ${dias(p.ritmo)} · previsto para ${data(p.previsto)}</small></span>
      <span class="prior-chips">
        ${Number(p.atraso) > 0 ? `<span class="chip-prior atraso">⏰ ${dias(p.atraso)} de atraso</span>` : '<span class="chip-prior">⏳ quase na hora</span>'}
        ${p.esperando ? `<span class="chip-prior espera">💗 ${p.esperando} esperando</span>` : ''}
        ${p.automatica ? '<span class="chip-prior auto" title="Puxa capítulos do Better Mangá sozinha">🌸 automática</span>' : ''}
      </span></a>`).join('') : '<p class="vazio">Tudo em dia! Nenhuma obra atrasada 🌸</p>';
}

async function carregarAtividade() {
  const { data, error } = await sb.rpc('painel_atividade', { p_dias: 14 });
  if (!$('#grafico')) return;
  if (error || !data?.serie) { $('#caixa-ativ').remove(); return; } // banco antigo ou sem permissão: some sem quebrar o Painel
  const serie = data.serie;
  SERIES_ATIV.forEach(([k]) => { const el = $('#t-' + k); if (el) el.textContent = serie.reduce((t, d) => t + Number(d[k] || 0), 0).toLocaleString('pt-BR'); });
  const desenhar = (k) => {
    const max = Math.max(1, ...serie.map((d) => Number(d[k] || 0)));
    const hoje = serie[serie.length - 1]?.dia;
    $('#grafico').innerHTML = `<div class="barras">${serie.map((d) => {
      const v = Number(d[k] || 0), dt = new Date(d.dia + 'T12:00:00');
      return `<div class="dia ${d.dia === hoje ? 'hoje' : ''}" title="${dt.toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' })}: ${v.toLocaleString('pt-BR')}">
        <span class="valor">${v ? v.toLocaleString('pt-BR') : ''}</span>
        <i class="barra-dia serie-${k}" style="height:${Math.max(v ? 6 : 2, Math.round((v / max) * 100))}%"></i>
        <small>${d.dia === hoje ? 'hoje' : dt.toLocaleDateString('pt-BR', { day: '2-digit' })}</small></div>`;
    }).join('')}</div>`;
  };
  $$('[data-ativ]').forEach((b) => (b.onclick = () => { $$('[data-ativ]').forEach((x) => x.classList.toggle('ativa', x === b)); desenhar(b.dataset.ativ); }));
  desenhar('capitulos');
}

function saudacao() { const h = new Date().getHours(); return h < 5 ? 'Boa madrugada' : h < 12 ? 'Bom dia' : h < 18 ? 'Boa tarde' : 'Boa noite'; }
const primeiroNome = () => (($('#user-nome')?.textContent || 'Admin').trim().split(/[\s@]/)[0] || 'Admin');

// ================= APP ANDROID (no Painel) =================
const REPO_GH = 'sakueaffsakura-sys/MotiScan-Painel';
const APK_URL = `https://github.com/${REPO_GH}/releases/download/app-leitor/MotiScan.apk`;
const caixaApp = () => `
  <div class="caixa caixa-app"><h2><i data-lucide="smartphone"></i> App Android</h2>
    <div class="app-topo">
      <img src="assets/moti.webp" class="app-icone" alt=""/>
      <div class="app-info"><b>MotiScan para Android</b><small id="app-ver">Buscando a versão…</small><small id="app-aviso" class="app-aviso"></small></div>
      <div class="app-botoes">
        <a class="btn btn-rosa" href="${APK_URL}"><i data-lucide="download"></i> Baixar APK</a>
        <button class="btn" id="app-copiar"><i data-lucide="link"></i> Copiar link</button>
        <button class="btn" id="app-avisar" disabled><i data-lucide="bell-ring"></i> Avisar atualização no app</button>
      </div>
    </div>
    <div class="app-nums" id="app-nums"><p class="vazio">Carregando os números do app…</p></div>
    <div class="duas app-tops">
      <div><h3><i data-lucide="heart"></i> Mais salvas</h3><div id="top-salvas" class="lista"></div></div>
      <div><h3><i data-lucide="thumbs-up"></i> Mais curtidas</h3><div id="top-curtidas" class="lista"></div></div>
    </div>
  </div>`;

async function carregarCaixaApp() {
  $('#app-copiar').onclick = async () => {
    try { await navigator.clipboard.writeText(APK_URL); toast('Link do APK copiado! 🌸'); } catch { prompt('Copie o link do APK:', APK_URL); }
  };
  const [rel, cfg, est] = await Promise.all([
    fetch(`https://api.github.com/repos/${REPO_GH}/releases/tags/app-leitor`).then((r) => (r.ok ? r.json() : null)).catch(() => null),
    sb.from('configuracoes').select('chave, valor').in('chave', ['app_versao', 'app_link']),
    sb.rpc('estatisticas_app'),
  ]);
  if (!$('#app-nums')) return; // saiu da página
  // versão publicada (o GitHub monta o APK a cada mudança no app)
  const asset = rel?.assets?.find((a) => a.name === 'MotiScan.apk');
  const versao = Number((rel?.body || '').match(/2\.0\.(\d+)/)?.[1] || 0);
  const v = {}; (cfg.data || []).forEach((l) => (v[l.chave] = l.valor));
  const avisada = Number(v.app_versao || 0);
  $('#app-ver').textContent = asset
    ? `Versão 2.0.${versao || '?'} · ${(asset.size / 1048576).toFixed(1).replace('.', ',')} MB · atualizado em ${data(asset.updated_at)} · ${asset.download_count.toLocaleString('pt-BR')} download(s)`
    : 'Não consegui consultar o GitHub agora — o botão Baixar APK continua funcionando.';
  const b = $('#app-avisar');
  if (versao && versao > avisada) {
    $('#app-aviso').textContent = avisada ? `Os leitores foram avisados até a versão 2.0.${avisada}.` : 'Os leitores ainda não foram avisados de nenhuma versão.';
    b.disabled = false;
    b.onclick = async () => {
      if (!confirm(`Avisar a versão 2.0.${versao}? Com a atualização obrigatória ligada (Configuração), quem tiver versão anterior fica bloqueado até instalar.`)) return;
      const linhas = [{ chave: 'app_versao', valor: String(versao) }];
      if (!v.app_link) linhas.push({ chave: 'app_link', valor: APK_URL });
      if (erro((await sb.from('configuracoes').upsert(linhas)).error)) return;
      toast('Pronto! O app vai pedir para atualizar 📲');
      b.disabled = true; $('#app-aviso').textContent = `Os leitores foram avisados da versão 2.0.${versao}.`;
    };
  } else if (versao) $('#app-aviso').textContent = 'Os leitores já foram avisados da versão mais nova ✔';

  // números do app
  if (est.error) return ($('#app-nums').innerHTML = `<p class="vazio">Erro: ${esc(est.error.message)}</p>`);
  const e = est.data;
  const nums = [
    ['users', 'Contas', e.leitores, `+${e.novos_7d} em 7 dias`], ['book-open-check', 'Lendo', e.lendo, `${e.ativos_7d} leram em 7 dias`],
    ['heart', 'Obras salvas', e.salvos, 'na lista dos leitores'], ['bell-ring', 'Sino ligado', e.alertas, 'avisos de capítulo novo'],
    ['thumbs-up', 'Curtidas', e.curtidas, 'nas páginas das obras'], ['thumbs-down', 'Não curtidas', e.nao_curtidas, 'nas páginas das obras'],
  ];
  $('#app-nums').innerHTML = nums.map(([ic, n, val, sub]) => `<div class="app-num"><i data-lucide="${ic}"></i>
    <div><b>${Number(val || 0).toLocaleString('pt-BR')}</b><span>${n}</span><small>${sub}</small></div></div>`).join('');
  const top = (lista, txt) => (lista?.length ? lista.map((o) => `<a class="item" href="#obra/${o.id}">
      <img src="${esc(o.capa_url || 'assets/moti.webp')}" loading="lazy" decoding="async"/><div><b>${esc(o.titulo)}</b><small>${txt(o)}</small></div></a>`).join('')
    : '<p class="vazio">Ainda ninguém por aqui 🌸</p>');
  $('#top-salvas').innerHTML = top(e.top_salvas, (o) => `${o.n} leitor(es) salvaram`);
  $('#top-curtidas').innerHTML = top(e.top_curtidas, (o) => `👍 ${o.n} · 👎 ${o.neg}`);
}

// ================= VITRINE (slide do app) =================
async function paginaVitrine() {
  $('#pagina').innerHTML = `${cabecalho('Vitrine', 'O slide grande do Início e de Destaques no app. Escolha as obras, a ordem e envie o título em PNG (fundo transparente) para ficar igual aos títulos desenhados do modelo.', '<button class="btn btn-primario" id="novo-slide">+ Adicionar obra</button>', 'gallery-horizontal')}
    <p class="nota">No Início, cada aba (MANHWA, MANGÁ, MANHUA) mostra só os slides de obras daquele tipo. Sem nenhum slide, o app usa as obras marcadas como Destaque. Dica para o PNG: largura ~900px, fundo transparente, título alinhado à esquerda.</p>
    <div id="slides" class="grade-slides"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div>`;
  const [{ data: slides, error }, { data: obras }] = await Promise.all([
    sb.from('vitrine').select('*, obras(id, titulo, capa_url, banner_url, tipo, descricao)').order('ordem').order('id'),
    sb.from('obras').select('id, titulo, tipo').order('titulo').limit(2000),
  ]);
  if (erro(error)) return;
  $('#novo-slide').onclick = () => formSlide(null, obras || [], slides || []);
  if (!slides?.length) { $('#slides').innerHTML = '<p class="vazio">Nenhum slide ainda. Toque em “+ Adicionar obra”.</p>'; return; }
  $('#slides').innerHTML = slides.map((v, i) => {
    const o = v.obras || {};
    const fundo = v.imagem_url || o.banner_url || o.capa_url || 'assets/moti.webp';
    const desc = v.subtitulo || (o.descricao || '').split('\n').find((l) => l.trim()) || '';
    return `<div class="slide ${v.ativo ? '' : 'off'}">
      <div class="slide-prev" style="background-image:url('${esc(fundo)}')">
        <span class="slide-cont">${i + 1} / ${slides.length}</span>
        <div class="slide-txt">
          ${v.titulo_png ? `<img src="${esc(v.titulo_png)}" alt=""/>` : `<b>${esc(o.titulo || '')}</b>`}
          <small>${esc(desc)}</small>
          <div>${(v.selos?.length ? v.selos : ['DESTAQUE']).map((t) => `<em>${esc(t.toUpperCase())}</em>`).join('')}</div>
        </div>
      </div>
      <div class="slide-rodape"><div><b>${esc(o.titulo || 'Obra removida')}</b><small>${esc((o.tipo || '').toUpperCase())}${v.titulo_png ? ' · título em PNG' : ' · sem PNG'}${v.ativo ? '' : ' · desligado'}</small></div>
        <div class="mini">
          <button class="btn" data-sub="${v.id}" ${i === 0 ? 'disabled' : ''} title="Subir"><i data-lucide="arrow-up"></i></button>
          <button class="btn" data-desce="${v.id}" ${i === slides.length - 1 ? 'disabled' : ''} title="Descer"><i data-lucide="arrow-down"></i></button>
          <button class="btn" data-ed="${v.id}">Editar</button>
          <button class="btn btn-perigo" data-del="${v.id}"><i data-lucide="trash-2"></i></button>
        </div></div></div>`;
  }).join('');
  const mover = async (id, d) => {
    const lista = [...slides]; const i = lista.findIndex((v) => v.id == id); const j = i + d;
    if (j < 0 || j >= lista.length) return;
    [lista[i], lista[j]] = [lista[j], lista[i]];
    // se as ordens estiverem repetidas/bagunçadas, renumera tudo; senão troca só os dois
    const ordens = slides.map((v) => v.ordem);
    const limpas = new Set(ordens).size === ordens.length && ordens.every((o, k) => !k || o > ordens[k - 1]);
    const mudar = limpas ? [[lista[i], slides[i].ordem], [lista[j], slides[j].ordem]] : lista.map((v, k) => [v, k]);
    const res = await Promise.all(mudar.map(([v, ordem]) => sb.from('vitrine').update({ ordem }).eq('id', v.id)));
    if (!erro(res.find((r) => r.error)?.error)) recarregar();
  };
  $$('[data-sub]').forEach((b) => (b.onclick = () => mover(b.dataset.sub, -1)));
  $$('[data-desce]').forEach((b) => (b.onclick = () => mover(b.dataset.desce, 1)));
  $$('[data-ed]').forEach((b) => (b.onclick = () => formSlide(slides.find((v) => v.id == b.dataset.ed), obras || [], slides)));
  $$('[data-del]').forEach((b) => (b.onclick = () => excluir('vitrine', 'id', b.dataset.del, recarregar)));
}
function formSlide(v, obras, slides) {
  formulario({
    titulo: v ? 'Editar slide' : 'Adicionar obra na vitrine',
    valores: v ? { ...v, obra_id: String(v.obra_id), selos: (v.selos || []).join(', ') } : { ativo: true },
    campos: [
      { k: 'obra_id', l: 'Obra', t: 'select', op: obras.map((o) => [String(o.id), `${o.titulo} (${(o.tipo || '').toUpperCase()})`]), req: true },
      { k: 'titulo_png', l: 'Título em PNG (fundo transparente)', t: 'imagem' },
      { k: 'imagem_url', l: 'Imagem de fundo do slide (opcional — vazio usa o banner ou a capa)', t: 'imagem' },
      { k: 'subtitulo', l: 'Frase embaixo do título (opcional — vazio usa a 1ª linha da sinopse)' },
      { k: 'selos', l: 'Selos verdes, separados por vírgula (ex.: EVENTO, NOVO CAP)' },
      { k: 'ativo', l: 'Aparecer no app', t: 'bool' },
    ],
    aoSalvar: async (d) => {
      d.obra_id = Number(d.obra_id);
      d.selos = (d.selos || '').split(',').map((x) => x.trim()).filter(Boolean).slice(0, 3);
      for (const k of ['titulo_png', 'imagem_url', 'subtitulo']) if (!d[k]) d[k] = null;
      if (!v) d.ordem = slides.length ? Math.max(...slides.map((x) => x.ordem)) + 1 : 0;
      const { error } = v ? await sb.from('vitrine').update(d).eq('id', v.id) : await sb.from('vitrine').insert(d);
      if (erro(error)) return false;
      toast('Vitrine atualizada! O app mostra na próxima abertura 🌸'); recarregar();
    },
  });
}

// ================= ANÁLISES (algoritmos para a equipe) =================
const TIPOS_SAUDE = {
  faltando: ['🕳️', 'Capítulos faltando'], salto: ['🔢', 'Numeração estranha'], duplicado: ['👯', 'Número repetido'],
  poucas: ['📄', 'Poucas páginas'], repetida: ['🔁', 'Página repetida'], sem_capa: ['🖼️', 'Sem capa'],
  sem_capitulo: ['📭', 'Sem capítulos'], sem_genero: ['🏷️', 'Sem gênero'], sem_sinopse: ['📝', 'Sem sinopse'], parada: ['⏸️', 'Parada'],
};
const DIAS_SEMANA = ['Dom', 'Seg', 'Ter', 'Qua', 'Qui', 'Sex', 'Sáb'];
const DIAS_EXTENSO = ['domingo', 'segunda', 'terça', 'quarta', 'quinta', 'sexta', 'sábado'];
async function paginaAnalises() {
  const vivo = navAtual();
  $('#pagina').innerHTML = `${cabecalho('Análises', 'Algoritmos que olham o site por você: problemas nas obras para corrigir e o melhor horário para postar capítulo.', '<button class="btn" id="an-atualizar"><i data-lucide="refresh-cw"></i> Atualizar</button>', 'activity')}
    <div class="an-grade">
      <div class="caixa an-horario"><h3><i data-lucide="clock"></i> Melhor horário para postar</h3>
        <p class="dica">Quando as leitoras mais leem e comentam (horário de Brasília). Poste uns 30–60 min antes do pico.</p>
        <div class="an-periodo">${[7, 30, 90].map((d) => `<button type="button" class="chip-per ${d === 30 ? 'sel' : ''}" data-dias="${d}">${d} dias</button>`).join('')}</div>
        <div id="an-melhores" class="an-melhores"></div><div id="an-mapa" class="an-mapa"><div class="esqueleto"><i></i><i></i></div></div></div>
      <div class="caixa an-saude"><h3><i data-lucide="heart-pulse"></i> Saúde das obras</h3>
        <p class="dica">Problemas encontrados nas obras publicadas, dos mais urgentes para os menos. Toque para abrir a obra.</p>
        <div id="an-tipos" class="an-tipos"></div><div id="an-lista" class="an-lista"><div class="esqueleto"><i></i><i></i><i></i></div></div></div>
    </div>
    <div class="an-grade an-grade2">
      <div class="caixa"><h3><i data-lucide="image"></i> Capas dos capítulos</h3>
        <p class="dica">O servidor confere as páginas direto no site e escolhe a melhor capa (com rosto quando encontra). Capa feita pelo celular fica provisória até o servidor validar.</p>
        <div id="an-capas"><div class="esqueleto"><i></i><i></i></div></div></div>
      <div class="caixa"><h3><i data-lucide="bell-ring"></i> Notificações inteligentes</h3>
        <p class="dica">Sugestões que o app mandou nos últimos 30 dias e quantas foram abertas. Se a leitora ignora, o algoritmo espera mais; e só manda no horário em que ela costuma ler.</p>
        <div id="an-notif"><div class="esqueleto"><i></i><i></i></div></div></div>
      <div class="caixa"><h3><i data-lucide="search"></i> O que as leitoras procuram</h3>
        <p class="dica">Buscas sem resultado nos últimos 30 dias (obras que talvez valha a pena trazer) e as buscas em alta da semana.</p>
        <div id="an-buscas"><div class="esqueleto"><i></i><i></i></div></div></div>
      <div class="caixa"><h3><i data-lucide="trending-down"></i> Onde as leitoras desistem</h3>
        <p class="dica">O capítulo em que mais gente parou de ler (sem voltar há 14+ dias, mesmo tendo capítulo novo depois). Vale revisar a tradução, a qualidade das páginas ou o ritmo desse capítulo.</p>
        <div id="an-desist" class="an-lista"><div class="esqueleto"><i></i><i></i></div></div></div>
    </div>`;
  $('#an-atualizar').onclick = () => recarregar();
  carregarInteligencia(vivo);
  let filtroTipo = '';
  const carregarHorario = async (dias) => {
    $$('.chip-per').forEach((b) => b.classList.toggle('sel', Number(b.dataset.dias) === dias));
    const { data: h, error } = await sb.rpc('horarios_leitura', { p_dias: dias });
    if (!vivo()) return;
    if (error) return ($('#an-mapa').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    const mapa = {}; let maior = 1;
    (h.grade || []).forEach((g) => { mapa[`${g.dia}-${g.hora}`] = g.n; maior = Math.max(maior, g.n); });
    $('#an-melhores').innerHTML = h.total ? (h.melhores || []).map((m, i) => {
      const postar = (m.hora + 23) % 24;
      return `<div class="an-melhor"><b>${['🥇', '🥈', '🥉'][i]} ${DIAS_EXTENSO[m.dia]}, ${m.hora}h–${(m.hora + 2) % 24}h</b><small>poste ~${postar}h30 · ${m.n} atividade(s)</small></div>`;
    }).join('') : '<p class="vazio">Ainda não há leituras suficientes nesse período.</p>';
    let html = '<div class="an-linha an-cab"><span></span>' + Array.from({ length: 24 }, (_, hr) => `<span>${hr % 3 === 0 ? hr : ''}</span>`).join('') + '</div>';
    for (let d = 0; d < 7; d++) {
      html += `<div class="an-linha"><span class="an-dia">${DIAS_SEMANA[d]}</span>` + Array.from({ length: 24 }, (_, hr) => {
        const n = mapa[`${d}-${hr}`] || 0; const f = n / maior;
        return `<span class="an-cel" title="${DIAS_EXTENSO[d]} ${hr}h: ${n}" style="background:rgba(255,111,181,${n ? 0.12 + f * 0.88 : 0.04})"></span>`;
      }).join('') + '</div>';
    }
    $('#an-mapa').innerHTML = html;
  };
  $$('.chip-per').forEach((b) => (b.onclick = () => carregarHorario(Number(b.dataset.dias))));
  carregarHorario(30);

  const { data: sd, error } = await sb.rpc('saude_obras');
  if (!vivo()) return;
  if (error) { $('#an-lista').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`; return; }
  const pintar = () => {
    const itens = (sd.itens || []).filter((i) => !filtroTipo || i.tipo === filtroTipo);
    $('#an-tipos').innerHTML = `<button type="button" class="chip-per ${filtroTipo ? '' : 'sel'}" data-tipo="">Tudo <b>${sd.total ?? 0}</b></button>` +
      Object.entries(sd.por_tipo || {}).sort((a, b) => b[1] - a[1]).map(([t, n]) => `<button type="button" class="chip-per ${filtroTipo === t ? 'sel' : ''}" data-tipo="${t}">${(TIPOS_SAUDE[t] || ['•'])[0]} ${(TIPOS_SAUDE[t] || [, t])[1]} <b>${n}</b></button>`).join('');
    $('#an-lista').innerHTML = itens.length ? itens.map((i) => `<a class="an-item" href="#obra/${i.id}">
        <img src="${esc(i.capa_url || 'assets/moti.webp')}" loading="lazy" alt=""/>
        <div><b>${esc(i.titulo)}</b><small>${(TIPOS_SAUDE[i.tipo] || ['•'])[0]} ${esc(i.detalhe)}</small></div>
        <i data-lucide="chevron-right"></i></a>`).join('') : '<p class="vazio">Nenhum problema encontrado 🎉</p>';
    $$('#an-tipos [data-tipo]').forEach((b) => (b.onclick = () => { filtroTipo = b.dataset.tipo; pintar(); }));
    lucide.createIcons();
  };
  pintar();
}

// Fila de capas: quem trabalha agora é a Central de Capas (js/central-capas.js), aqui só liga/desliga
function validarFilaCapas() {
  if (CentralCapas.st.rodando) { CentralCapas.pausar(); return; }
  CentralCapas.iniciar({ modo: 'todas' });
  toast('Central de Capas iniciada — acompanhe no canto da tela ou no Início ⚡');
}

// algoritmos novos da página Análises: capas validadas pelo site, notificações, buscas e desistências
const TIPOS_NOTIF = { continuar: ['📖', 'Continuar lendo'], recomendacao: ['💖', 'Feito para você'], em_alta: ['🔥', 'Em alta'] };
async function carregarInteligencia(vivo) {
  const [cap, intel, dem, alta] = await Promise.all([
    sb.rpc('capas_situacao'), sb.rpc('painel_inteligencia', { p_dias: 30 }),
    sb.rpc('demanda_buscas', { p_dias: 30 }), sb.rpc('buscas_em_alta', { p_qtd: 12 }),
  ]);
  if (!vivo()) return;
  const falhou = (r) => (r.error ? `<p class="vazio">Erro: ${esc(r.error.message)}</p>` : '');
  const n = (v) => Number(v || 0).toLocaleString('pt-BR');

  // capas
  if (cap.error || !cap.data) $('#an-capas').innerHTML = falhou(cap) || '<p class="vazio">Sem dados.</p>';
  else {
    const c = cap.data, total = Math.max(1, c.capitulos || 0);
    const fila = Math.max(0, (c.capitulos || 0) - (c.equipe || 0) - (c.servidor || 0) - (c.app || 0));
    const pct = (v) => `${Math.max(0, Math.min(100, (100 * (v || 0)) / total)).toFixed(2)}%`;
    const quebrados = intel.data?.quebrados || [];
    $('#an-capas').innerHTML = `
      <div class="an-barra" title="Capas por origem">
        <i class="eq" style="width:${pct(c.equipe)}"></i><i class="sv" style="width:${pct(c.servidor)}"></i><i class="ap" style="width:${pct(c.app)}"></i></div>
      <div class="an-legenda">
        <span><i class="eq"></i>Equipe <b>${n(c.equipe)}</b></span><span><i class="sv"></i>Servidor <b>${n(c.servidor)}</b></span>
        <span><i class="ap"></i>Provisórias (celular) <b>${n(c.app)}</b></span><span><i></i>Na fila <b>${n(fila)}</b></span></div>
      <div class="an-validar">
        <button type="button" class="btn ${CentralCapas.st.rodando ? 'ativo' : ''}" id="an-validar">${CentralCapas.st.rodando ? '⏸ Pausar a Central' : `⚡ Central de Capas v${CentralCapas.VERSAO}`}</button>
        <small id="an-validar-info">Roda neste navegador (várias obras ao mesmo tempo), abrindo as páginas direto do site. Os controles completos ficam no Início.</small></div>
      <div class="an-nums"><span>🙂 ${n(c.com_rosto)} com rosto</span><span>📚 ${n(c.capitulos)} capítulos</span>
        <span>${c.falhas ? '⚠️' : '✅'} ${n(c.falhas)} sem capa (páginas não abrem)</span>
        <span>🕒 servidor: ${c.ultima_servidor ? atras(c.ultima_servidor) : 'ainda não rodou'}</span></div>
      ${quebrados.length ? `<h4 class="an-sub">⚠️ Capítulos que o site não entrega (${quebrados.length})</h4>
        <div class="an-lista an-curta">${quebrados.map((q) => `<a class="an-item" href="#obra/${q.obra_id}">
          <img src="${esc(q.capa_url || 'assets/moti.webp')}" loading="lazy" alt=""/>
          <div><b>${esc(q.titulo)} — cap. ${esc(q.capitulo)}</b><small>${curto(q.motivo, 70)} · ${atras(q.ultima)}</small></div>
          <i data-lucide="chevron-right"></i></a>`).join('')}</div>` : ''}`;
    $('#an-validar').onclick = () => { validarFilaCapas(); setTimeout(() => carregarInteligencia(vivo), 300); };
  }

  // notificações
  if (intel.error) $('#an-notif').innerHTML = falhou(intel);
  else {
    const ls = intel.data?.notificacoes || [];
    const tot = ls.reduce((t, x) => t + x.enviadas, 0), abertas = ls.reduce((t, x) => t + x.abertas, 0);
    $('#an-notif').innerHTML = ls.length ? `<div class="an-nums"><span>📨 ${n(tot)} enviadas</span><span>👆 ${n(abertas)} abertas</span>
        <span>📈 ${tot ? Math.round((100 * abertas) / tot) : 0}% de abertura</span></div>
      <div class="an-taxas">${ls.map((x) => `<div class="an-taxa"><span>${(TIPOS_NOTIF[x.tipo] || ['•', x.tipo])[0]} ${esc((TIPOS_NOTIF[x.tipo] || [, x.tipo])[1])}</span>
        <div class="an-taxa-barra"><i style="width:${Math.min(100, Number(x.taxa || 0))}%"></i></div>
        <small>${n(x.abertas)}/${n(x.enviadas)} · ${Number(x.taxa || 0).toLocaleString('pt-BR')}%</small></div>`).join('')}</div>`
      : '<p class="vazio">Nenhuma sugestão enviada nos últimos 30 dias.</p>';
  }

  // buscas
  const demanda = dem.data || [], emAlta = alta.data || [];
  $('#an-buscas').innerHTML = (dem.error ? falhou(dem) : '') + `
    <h4 class="an-sub">🔎 Procuram e não temos</h4>
    ${demanda.length ? `<div class="an-demanda">${demanda.slice(0, 15).map((d) => `<div><b>${curto(d.termo, 40)}</b>
      <small>${n(d.pessoas)} pessoa(s) · ${n(d.vezes)}× · ${atras(d.ultima)}</small></div>`).join('')}</div>`
      : '<p class="vazio">Ninguém buscou algo que não temos 🎉</p>'}
    <h4 class="an-sub">🔥 Buscas em alta (7 dias)</h4>
    ${emAlta.length ? `<div class="an-chips">${emAlta.map((t, i) => `<span class="${i < 3 ? 'top' : ''}">${esc(t)}</span>`).join('')}</div>`
      : '<p class="vazio">Ainda poucas buscas nesta semana.</p>'}`;

  // desistências
  if (intel.error) $('#an-desist').innerHTML = falhou(intel);
  else {
    const ds = intel.data?.desistencias || [];
    $('#an-desist').innerHTML = ds.length ? ds.map((d) => `<a class="an-item" href="#obra/${d.id}">
        <img src="${esc(d.capa_url || 'assets/moti.webp')}" loading="lazy" alt=""/>
        <div><b>${esc(d.titulo)}</b><small>Param no cap. ${esc(d.capitulo)}: ${n(d.pararam)} de ${n(d.comecaram)} leitoras (${n(d.pct)}%)</small></div>
        <i data-lucide="chevron-right"></i></a>`).join('')
      : '<p class="vazio">Sem desistências marcantes: as leitoras estão acompanhando as obras 🎉</p>';
  }
  lucide.createIcons();
}

// ================= MEDALHAS =================
const CRITERIOS_MEDALHA = {
  capitulos: ['📖', 'capítulos lidos', [100, 400, 1500]], obras: ['🧭', 'obras começadas', [25, 60, 150]],
  lista: ['📚', 'obras na lista', [30, 80, 200]], checkin: ['💎', 'check-ins seguidos', [14, 30, 90]],
  desbloqueios: ['🔓', 'capítulos desbloqueados com gemas', [10, 40, 120]], comentarios: ['💬', 'comentários', [50, 200, 600]],
};
// dificuldade pela meta (os números são as faixas de "difícil", "muito difícil" e "lendária")
function dificuldadeMedalha(m) {
  const f = CRITERIOS_MEDALHA[m.criterio]?.[2] || [1, 2, 3];
  if (m.meta >= f[2]) return ['Lendária', 'lendaria'];
  if (m.meta >= f[1]) return ['Muito difícil', 'muito'];
  if (m.meta >= f[0]) return ['Difícil', 'dificil'];
  return ['Fácil', 'facil'];
}
const nomeMesMedalha = (mes) => { if (!mes) return ''; const [a, m] = mes.split('-'); return `${['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'][Number(m) - 1] || m}/${a}`; };

async function paginaMedalhas() {
  const vivo = navAtual();
  $('#pagina').innerHTML = `${cabecalho('Medalhas', 'Conquistas que as leitoras ganham no app. Envie o PNG de cada medalha, escolha a meta e quantas medalhas cada leitora pode ganhar por mês.', '<button class="btn btn-primario" id="nova-medalha">+ Nova medalha</button>', 'medal')}
    <div class="med-topo">
      <div class="caixa med-limite">
        <div class="med-limite-ic"><i data-lucide="calendar-range"></i></div>
        <div class="med-limite-txt"><b>Medalhas por mês</b><small>Quantas medalhas cada leitora pode ganhar no mesmo mês. Quem alcançar mais metas recebe as outras no mês seguinte.</small></div>
        <div class="med-limite-campo"><input type="number" min="0" max="50" step="1" id="med-limite" value="2"/><button class="btn btn-primario" id="med-limite-salvar">Salvar</button></div>
      </div>
      <div class="med-nums" id="med-nums"></div>
    </div>
    <div id="medalhas" class="grade-medalhas"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div>`;
  const inicioMes = new Date(); inicioMes.setDate(1); inicioMes.setHours(0, 0, 0, 0);
  const [{ data: meds, error }, { data: cfg }, { data: ganhas }] = await Promise.all([
    sb.from('medalhas').select('*').order('ordem').order('id'),
    sb.from('configuracoes').select('valor').eq('chave', 'medalhas_por_mes').maybeSingle(),
    sb.from('medalhas_ganhas').select('medalha_id, ganha_em').limit(10000),
  ]);
  if (!vivo() || erro(error)) return;
  $('#med-limite').value = cfg?.valor ?? 2;
  $('#med-limite-salvar').onclick = async () => {
    const v = Math.max(0, Math.min(50, parseInt($('#med-limite').value, 10) || 0));
    if (erro((await sb.from('configuracoes').upsert({ chave: 'medalhas_por_mes', valor: String(v) })).error)) return;
    toast(v ? `Pronto! Até ${v} medalha(s) por mês 🏅` : 'Medalhas pausadas: ninguém ganha neste mês');
  };
  const porMedalha = {}; let doMes = 0;
  (ganhas || []).forEach((g) => { porMedalha[g.medalha_id] = (porMedalha[g.medalha_id] || 0) + 1; if (new Date(g.ganha_em) >= inicioMes) doMes++; });
  const lista = meds || [];
  $('#med-nums').innerHTML = [
    ['medal', 'Medalhas', lista.filter((m) => m.ativa).length, `${lista.length} no total`],
    ['sparkles', 'Entregues', (ganhas || []).length, `${doMes} neste mês`],
    ['image', 'Com PNG', lista.filter((m) => m.imagem_url).length, 'as outras usam emoji'],
  ].map(([ic, n, v, sub]) => `<div class="app-num"><i data-lucide="${ic}"></i><div><b>${Number(v).toLocaleString('pt-BR')}</b><span>${n}</span><small>${sub}</small></div></div>`).join('');
  $('#nova-medalha').onclick = () => formMedalha(null, lista);
  if (!lista.length) { $('#medalhas').innerHTML = '<p class="vazio">Nenhuma medalha ainda. Toque em “+ Nova medalha”.</p>'; lucide.createIcons(); return; }
  $('#medalhas').innerHTML = lista.map((m) => {
    const [ic, nomeCrit] = CRITERIOS_MEDALHA[m.criterio] || ['🏅', m.criterio];
    const [dif, cls] = dificuldadeMedalha(m);
    return `<div class="medalha ${m.ativa ? '' : 'off'}">
      <div class="medalha-img">${m.imagem_url ? `<img src="${esc(m.imagem_url)}" alt="" loading="lazy"/>` : `<span class="medalha-emoji">${esc(m.emoji || '🏅')}</span><em class="medalha-semimg">sem PNG</em>`}</div>
      <div class="medalha-info">
        <b>${esc(m.nome)}</b>
        <small>${esc(m.descricao || '')}</small>
        <div class="medalha-selos">
          <span class="selo-meta">${ic} ${Number(m.meta).toLocaleString('pt-BR')} ${nomeCrit}</span>
          <span class="selo-dif ${cls}">${dif}</span>
          ${m.mes ? `<span class="selo-mes">📅 só em ${nomeMesMedalha(m.mes)}</span>` : ''}
          ${m.ativa ? '' : '<span class="selo-off">desligada</span>'}
        </div>
        <small class="medalha-ganhas"><i data-lucide="users"></i> ${porMedalha[m.id] || 0} leitora(s) ganharam</small>
      </div>
      <div class="medalha-acoes">
        <button class="btn" data-ed="${m.id}">Editar</button>
        <button class="btn btn-perigo" data-del="${m.id}" title="Excluir"><i data-lucide="trash-2"></i></button>
      </div>
    </div>`;
  }).join('');
  $$('#medalhas [data-ed]').forEach((b) => (b.onclick = () => formMedalha(lista.find((m) => m.id == b.dataset.ed), lista)));
  $$('#medalhas [data-del]').forEach((b) => (b.onclick = () => excluir('medalhas', 'id', b.dataset.del, recarregar, 'Excluir esta medalha? Quem já ganhou perde a medalha.')));
  lucide.createIcons();
}
function formMedalha(m, lista) {
  formulario({
    titulo: m ? 'Editar medalha' : 'Nova medalha',
    valores: m ? { ...m } : { ativa: true, emoji: '🏅', criterio: 'capitulos', meta: 500, ordem: lista.length ? Math.max(...lista.map((x) => x.ordem)) + 1 : 0 },
    campos: [
      { k: 'imagem_url', l: 'Imagem da medalha (PNG com fundo transparente, quadrada, ~512×512)', t: 'imagem' },
      { k: 'nome', l: 'Nome', req: true },
      { k: 'descricao', l: 'Descrição (o que precisa fazer — aparece no app)', req: true },
      { k: 'criterio', l: 'O que conta', t: 'select', req: true, op: Object.entries(CRITERIOS_MEDALHA).map(([k, [ic, n]]) => [k, `${ic} ${n[0].toUpperCase() + n.slice(1)}`]) },
      { k: 'meta', l: 'Meta (quanto precisa juntar) — quanto maior, mais difícil', t: 'numero', req: true },
      { k: 'mes', l: 'Só em um mês (opcional, formato AAAA-MM, ex.: 2026-12). Vazio = vale sempre' },
      { k: 'emoji', l: 'Emoji de reserva (aparece enquanto não houver PNG)' },
      { k: 'ordem', l: 'Ordem (menor aparece primeiro)', t: 'numero' },
      { k: 'ativa', l: 'Aparecer no app', t: 'bool' },
    ],
    aoSalvar: async (d) => {
      d.meta = Math.max(1, Math.round(Number(d.meta) || 1));
      d.mes = (d.mes || '').trim() || null;
      if (d.mes && !/^\d{4}-\d{2}$/.test(d.mes)) { toast('Mês no formato AAAA-MM (ex.: 2026-12)'); return false; }
      for (const k of ['imagem_url', 'emoji']) if (!d[k]) d[k] = null;
      d.ordem = Number(d.ordem) || 0;
      const { error } = m ? await sb.from('medalhas').update(d).eq('id', m.id) : await sb.from('medalhas').insert(d);
      if (erro(error)) return false;
      toast('Medalha salva! Aparece no app na próxima vez que abrirem as conquistas 🏅'); recarregar();
    },
  });
}

// ================= GEMAS =================
async function paginaGemas() {
  $('#pagina').innerHTML = `${cabecalho('Gemas', 'Capítulos pagos com gemas no app. O preço de cada capítulo fica na obra › Capítulos. Aqui você dá gemas aos leitores e monta os pacotes.', '<button class="btn btn-primario" id="novo-pacote">+ Novo pacote</button>', 'gem')}
    <div class="resumo-us resumo-gemas" id="g-resumo">${[['circulando', 'Gemas com leitores', 'gem'], ['gastas_7d', 'Gastas em 7 dias', 'lock-open'], ['dadas_7d', 'Dadas pela equipe (7d)', 'gift'], ['checkins_7d', 'Check-ins (7d)', 'calendar-check'], ['desbloqueios_7d', 'Capítulos desbloqueados (7d)', 'book-heart']]
      .map(([k, n, ic]) => `<div class="resumo-item r-g-${k}"><i data-lucide="${ic}"></i><span><b id="gr-${k}">…</b>${n}</span></div>`).join('')}</div>
    <div class="duas">
      <div class="caixa"><h2><i data-lucide="gift"></i> Dar ou tirar gemas</h2>
        <label>Leitor (e-mail)<input id="g-email" list="g-emails" placeholder="email@exemplo.com" autocomplete="off"/></label><datalist id="g-emails"></datalist>
        <div class="grade-campos">
          <label>Quantidade (use – para tirar)<input type="number" step="1" id="g-qtd" value="250"/></label>
          <label>Motivo<input id="g-motivo" placeholder="Compra do Pacote inicial (Pix)"/></label>
        </div>
        <button class="btn btn-rosa btn-largo" id="g-dar"><i data-lucide="gem"></i> Confirmar</button>
        <p class="nota">Quando um leitor comprar um pacote pelo link (Pix, Ko-fi…), confira o pagamento e credite as gemas aqui. Elas aparecem no app na hora.</p>
      </div>
      <div class="caixa"><h2><i data-lucide="wallet"></i> Saldos</h2><div id="g-saldos" class="lista"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>
    </div>
    <div class="caixa caixa-app"><h2><i data-lucide="calendar-check"></i> Check-in diário</h2>
      <p class="desc">No app, o check-in aparece sozinho a cada 24 horas. A pessoa só coleta de novo 24h depois da última coleta; se ficar mais de 48h sem coletar, a sequência volta para o Dia 1. Depois do Dia 7 começa outra rodada.</p>
      <label class="check"><input type="checkbox" id="ck-ativo"/> Check-in ligado no app</label>
      <div class="ck-dias">${[1, 2, 3, 4, 5, 6, 7].map((d) => `<label class="ck-dia ${d === 7 ? 'ck-coroa' : ''}"><span class="ck-rot">${d === 7 ? '👑 Dia 7' : 'Dia ' + d}</span><span class="ck-gema">${d === 7 ? '🎁' : '💎'}</span><input type="number" min="0" step="1" data-ck="${d}" aria-label="Gemas do dia ${d}"/></label>`).join('')}</div>
      <div class="ck-rodape"><button class="btn btn-rosa" id="ck-salvar"><i data-lucide="save"></i> Salvar check-in</button><small id="ck-info"></small></div>
    </div>
    <div class="caixa caixa-app" id="g-leitura"><h2><i data-lucide="book-open-check"></i> Gemas por leitura</h2>
      <p class="desc">O app mede o tempo que cada leitor passa <b>lendo de verdade</b> (app aberto e rolando a página). A leitura só vale se chegou ao fim, ficou o tempo mínimo e é a primeira vez naquele capítulo. A cada 3–4 leituras válidas, o leitor ganha gemas.</p>
      <div class="resumo-us resumo-gemas" id="gl-resumo">${[['validas_7d', 'Leituras válidas (7d)', 'circle-check'], ['recusadas_7d', 'Recusadas (7d)', 'circle-x'], ['gemas_7d', 'Gemas pagas (7d)', 'gem'], ['tempo_medio', 'Tempo médio por capítulo', 'timer'], ['tempo_total_h', 'Horas lidas (7d)', 'clock']]
        .map(([k, n, ic]) => `<div class="resumo-item r-gl-${k}"><i data-lucide="${ic}"></i><span><b id="gl-${k}">…</b>${n}</span></div>`).join('')}</div>
      <div class="gl-config">
        ${campoHtml({ k: 'gl-ativo', t: 'bool', l: 'Gemas por leitura ligadas — desligado, o app continua medindo o tempo mas não paga' }, true)}
        <div class="gl-campos">
          <label>Gemas por prêmio<input type="number" min="0" id="gl-qtd"/></label>
          <label>A cada (mín.) capítulos<input type="number" min="1" id="gl-min"/></label>
          <label>A cada (máx.) capítulos<input type="number" min="1" id="gl-max"/></label>
          <label>Limite de gemas por dia<input type="number" min="0" id="gl-limite"/></label>
          <label>Segundos mínimos por página<input type="number" min="0" step="0.1" id="gl-seg"/></label>
        </div>
        <div class="ck-rodape"><button class="btn btn-rosa" id="gl-salvar"><i data-lucide="save"></i> Salvar</button><small>Entre o mínimo e o máximo, o número é sorteado a cada prêmio.</small></div>
      </div>
      <div class="duas gl-listas">
        <div><h3 class="sub-tit">🏆 Quem mais leu (7 dias)</h3><div id="gl-top" class="lista"></div></div>
        <div><h3 class="sub-tit">⏱️ Tempo médio por obra (30 dias)</h3><div id="gl-obras" class="lista"></div></div>
      </div>
    </div>
    <div class="caixa caixa-app"><h2><i data-lucide="package"></i> Pacotes de gemas (aparecem no app)</h2><div id="g-pacotes" class="grade-pacotes"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>
    <div class="caixa caixa-app"><h2><i data-lucide="history"></i> Últimas movimentações</h2><div id="g-trans" class="tabela-wrap"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>`;
  $('#novo-pacote').onclick = () => formPacote();
  const [{ data: carts }, { data: trans }, { data: pacs }] = await Promise.all([
    sb.from('carteiras').select('*').order('gemas', { ascending: false }).limit(200),
    sb.from('transacoes_gemas').select('*').order('created_at', { ascending: false }).limit(60),
    sb.from('pacotes_gemas').select('*').order('ordem').order('gemas'),
  ]);
  if (!$('#g-saldos')) return; // saiu da página
  carregarGemasLeitura();
  sb.rpc('painel_atividade', { p_dias: 7 }).then(({ data: at }) => {
    if (!at?.gemas) return $('#g-resumo')?.remove();
    Object.entries(at.gemas).forEach(([k, v]) => { const el = $('#gr-' + k); if (el) el.textContent = Number(v).toLocaleString('pt-BR'); });
  });
  // nomes só de quem aparece nas listas (antes baixava até 1000 perfis e quem passasse disso sumia)
  const idsQuem = [...new Set([...(carts || []).map((c) => c.user_id), ...(trans || []).flatMap((t) => [t.user_id, t.por]).filter(Boolean)])];
  const { data: perfis } = idsQuem.length ? await sb.from('perfis').select('id, nome, email').in('id', idsQuem) : { data: [] };
  const quem = {}; (perfis || []).forEach((u) => (quem[u.id] = u));
  // check-in diário
  const { data: ckCfg } = await sb.from('configuracoes').select('chave, valor').in('chave', ['checkin_ativo', 'checkin_recompensas']);
  const ck = {}; (ckCfg || []).forEach((l) => (ck[l.chave] = l.valor));
  const premios = (ck.checkin_recompensas || '50,100,150,200,250,300,500').split(',').map((x) => parseInt(x, 10) || 0);
  $('#ck-ativo').checked = (ck.checkin_ativo ?? 'true') === 'true';
  $$('[data-ck]').forEach((i) => (i.value = premios[+i.dataset.ck - 1] ?? 0));
  const somaCk = () => ($('#ck-info').textContent = `Uma semana completa dá 💎 ${[...$$('[data-ck]')].reduce((t, i) => t + (parseInt(i.value, 10) || 0), 0).toLocaleString('pt-BR')} gemas.`);
  $$('[data-ck]').forEach((i) => (i.oninput = somaCk)); somaCk();
  const coletas = (trans || []).filter((t) => (t.motivo || '').startsWith('Check-in')).length;
  if (coletas) $('#ck-info').textContent += ` · ${coletas} coleta(s) entre as últimas movimentações.`;
  $('#ck-salvar').onclick = async () => {
    const valor = [...$$('[data-ck]')].map((i) => Math.max(0, parseInt(i.value, 10) || 0)).join(',');
    const { error } = await sb.from('configuracoes').upsert([
      { chave: 'checkin_ativo', valor: $('#ck-ativo').checked ? 'true' : 'false' }, { chave: 'checkin_recompensas', valor },
    ]);
    if (!erro(error)) toast('Check-in salvo! 📅');
  };
  const nomeDe = (id) => esc(quem[id]?.email || quem[id]?.nome || id.slice(0, 8));
  // sugestões de e-mail buscadas no banco enquanto digita
  let tmEmail;
  $('#g-email').oninput = () => {
    clearTimeout(tmEmail);
    const t = $('#g-email').value.trim().replace(/[,()"\\%*]/g, '');
    if (t.length < 2) return;
    tmEmail = setTimeout(async () => {
      const { data: sug } = await sb.from('perfis').select('email, nome').or(`email.ilike.%${t}%,nome.ilike.%${t}%`).limit(10);
      $('#g-emails').innerHTML = (sug || []).filter((u) => u.email).map((u) => `<option value="${esc(u.email)}">${esc(u.nome || '')}</option>`).join('');
    }, 300);
  };
  $('#g-saldos').innerHTML = carts?.length ? carts.map((c) => `<div class="item"><span class="gema-bola">💎</span>
      <div><b>${nomeDe(c.user_id)}</b><small>${c.gemas.toLocaleString('pt-BR')} gemas · ${atras(c.atualizado_em)}</small></div></div>`).join('')
    : '<p class="vazio">Ninguém tem gemas ainda.</p>';
  $('#g-trans').innerHTML = trans?.length ? `<table><thead><tr><th>Quando</th><th>Leitor</th><th>Gemas</th><th>Motivo</th></tr></thead><tbody>${trans.map((t) => `
      <tr><td>${atras(t.created_at)}</td><td>${nomeDe(t.user_id)}</td><td class="${t.qtd < 0 ? 'neg' : 'pos'}">${t.qtd > 0 ? '+' : ''}${t.qtd}</td><td>${esc(t.motivo || '')}${t.por ? ` <small>(por ${nomeDe(t.por)})</small>` : ''}</td></tr>`).join('')}</tbody></table>`
    : '<p class="vazio">Nenhuma movimentação ainda.</p>';
  $('#g-pacotes').innerHTML = (pacs || []).map((k) => `<div class="pacote ${k.ativo ? '' : 'off'}">
      ${k.etiqueta ? `<span class="pac-etq">${esc(k.etiqueta)}</span>` : ''}${k.destaque ? `<small class="pac-dest">${esc(k.destaque)}</small>` : ''}
      <b>${esc(k.nome)}</b><span>💎 ${(k.gemas + k.bonus).toLocaleString('pt-BR')} gemas${k.bonus ? ` (${k.gemas} + ${k.bonus} extra)` : ''}</span>
      <em>${esc(k.preco)}</em>
      <div class="mini"><button class="btn" data-ped="${k.id}">Editar</button><button class="btn btn-perigo" data-pdel="${k.id}"><i data-lucide="trash-2"></i></button></div></div>`).join('')
    || '<p class="vazio">Nenhum pacote. Crie um para aparecer em “Pacotes de gemas” no app.</p>';
  $$('[data-ped]').forEach((b) => (b.onclick = () => formPacote(pacs.find((k) => k.id == b.dataset.ped))));
  $$('[data-pdel]').forEach((b) => (b.onclick = () => excluir('pacotes_gemas', 'id', b.dataset.pdel, recarregar)));
  $('#g-dar').onclick = async () => {
    const email = $('#g-email').value.trim().toLowerCase();
    const qtd = parseInt($('#g-qtd').value, 10);
    if (!email) return toast('Digite o e-mail do leitor.');
    if (!qtd) return toast('Informe a quantidade.');
    const { data: u } = await sb.from('perfis').select('id, email').ilike('email', email.replace(/[%_\\]/g, '\\$&')).maybeSingle();
    if (!u) return toast('Nenhum leitor cadastrado com esse e-mail.');
    if (Math.abs(qtd) >= 5000 && !confirm(`Confirmar ${qtd > 0 ? 'dar' : 'tirar'} 💎 ${Math.abs(qtd).toLocaleString('pt-BR')} gemas de ${u.email}?`)) return;
    const btn = $('#g-dar'); btn.disabled = true;
    const { data: saldo, error } = await sb.rpc('dar_gemas', { p_user: u.id, p_qtd: qtd, p_motivo: $('#g-motivo').value.trim() });
    btn.disabled = false;
    if (erro(error)) return;
    toast(`Pronto! ${u.email} agora tem 💎 ${saldo}`); recarregar();
  };
}
// ----- Gemas por leitura (painel) -----
const minSeg = (s) => { s = Math.round(Number(s) || 0); return s >= 3600 ? `${Math.floor(s / 3600)}h ${String(Math.floor((s % 3600) / 60)).padStart(2, '0')}min` : s >= 60 ? `${Math.floor(s / 60)}min ${String(s % 60).padStart(2, '0')}s` : `${s}s`; };
async function carregarGemasLeitura() {
  const chaves = { 'gl-qtd': ['leitura_gemas_qtd', 3], 'gl-min': ['leitura_caps_min', 3], 'gl-max': ['leitura_caps_max', 4], 'gl-limite': ['leitura_limite_dia', 30], 'gl-seg': ['leitura_seg_pagina', 1.5] };
  const [{ data: cfg }, { data: r, error }] = await Promise.all([
    sb.from('configuracoes').select('chave, valor').like('chave', 'leitura_%'),
    sb.rpc('leitura_resumo'),
  ]);
  if (!$('#g-leitura')) return;
  if (error) { $('#g-leitura').remove(); return; } // banco sem o sistema: some sem quebrar
  const v = Object.fromEntries((cfg || []).map((c) => [c.chave, c.valor]));
  $('[name="gl-ativo"]').checked = (v.leitura_gemas_ativo ?? 'true') === 'true';
  Object.entries(chaves).forEach(([id, [k, p]]) => ($('#' + id).value = v[k] ?? p));
  Object.entries(r || {}).forEach(([k, val]) => {
    const el = $('#gl-' + k); if (!el || typeof val === 'object') return;
    el.textContent = k === 'tempo_medio' ? minSeg(val) : Number(val).toLocaleString('pt-BR');
  });
  $('#gl-top').innerHTML = r?.top?.length ? r.top.map((u, i) => `<div class="item"><span class="pos-rank">${['🥇', '🥈', '🥉'][i] || i + 1}</span>
      <div><b>${esc(u.nome || u.email || 'Leitor')}</b><small>${minSeg(u.segundos)} lendo · ${u.caps} capítulo(s) válidos</small></div></div>`).join('')
    : '<p class="vazio">Ninguém leu nesta semana ainda.</p>';
  $('#gl-obras').innerHTML = r?.obras?.length ? r.obras.map((o) => `<div class="item"><span class="pos-rank">📖</span>
      <div><b>${esc(o.titulo)}</b><small>${minSeg(o.medio)} por capítulo · ${o.leituras} leitura(s)</small></div></div>`).join('')
    : '<p class="vazio">Sem leituras válidas ainda.</p>';
  $('#gl-salvar').onclick = async () => {
    const linhas = [{ chave: 'leitura_gemas_ativo', valor: String($('[name="gl-ativo"]').checked) },
      ...Object.entries(chaves).map(([id, [k]]) => ({ chave: k, valor: String($('#' + id).value || '0') }))];
    if (Number($('#gl-max').value) < Number($('#gl-min').value)) return toast('O máximo de capítulos precisa ser maior ou igual ao mínimo.');
    if (!erro((await sb.from('configuracoes').upsert(linhas)).error)) toast('Gemas por leitura salvas! 💎');
  };
}

function formPacote(k = null) {
  formulario({
    titulo: k ? 'Editar pacote' : 'Novo pacote de gemas', valores: k || { ativo: true, ordem: 0, bonus: 0 },
    campos: [
      { k: 'nome', l: 'Nome (ex.: Pacote inicial)', req: true },
      { k: 'gemas', l: 'Gemas', t: 'numero', req: true }, { k: 'bonus', l: 'Gemas extras (bônus)', t: 'numero' },
      { k: 'preco', l: 'Preço mostrado (ex.: R$ 5,49)', req: true },
      { k: 'etiqueta', l: 'Etiqueta preta (ex.: ÚNICA VEZ)' }, { k: 'destaque', l: 'Frase no canto (ex.: Oferta especial de estreia)' },
      { k: 'link', l: 'Link para pagar (Pix, Ko-fi, WhatsApp…) — vazio usa o link de apoio' },
      { k: 'ordem', l: 'Ordem (menor aparece primeiro)', t: 'numero' }, { k: 'ativo', l: 'Ativo', t: 'bool' },
    ],
    aoSalvar: async (d) => {
      d.gemas = parseInt(d.gemas, 10) || 0; d.bonus = parseInt(d.bonus, 10) || 0; d.ordem = parseInt(d.ordem, 10) || 0;
      const { error } = k ? await sb.from('pacotes_gemas').update(d).eq('id', k.id) : await sb.from('pacotes_gemas').insert(d);
      if (erro(error)) return false;
      recarregar();
    },
  });
}

// ================= 2. OBRAS =================
const TIPOS_OBRA = { manhwa: 'Manhwa', manga: 'Mangá', manhua: 'Manhua', webtoon: 'Webtoon', novel: 'Novel' };
const PUBLICACAO = { publicado: ['Publicado', 'verde'], rascunho: ['Rascunho', 'laranja'], oculto: ['Oculto', 'cinza'] };
const CLASSIFICACAO = { livre: 'Livre', '12': '+12', '14': '+14', '16': '+16', '18': '+18' };
const POR_PAGINA = 10;
const formObra = (o = null) => (location.hash = o ? `obra/${o.id}` : 'obra/nova');
const compacto = (n) => Intl.NumberFormat('pt-BR', { notation: 'compact', maximumFractionDigits: 1 }).format(n || 0);
const nomesCats = (ids) => (ids || []).map((id) => categorias.find((c) => c.id === id)?.nome).filter(Boolean);

async function paginaObras() {
  const vivo = navAtual();
  let pagina = 1;
  $('#pagina').innerHTML = `${cabecalho(ehAdmin() ? 'Obras' : 'Minhas obras', ehAdmin() ? 'Gerencie, adicione e edite as obras do site.' : (semAprovacao() ? 'Aqui ficam só as obras que você enviou. Você publica direto, sem esperar aprovação ✨' : 'Aqui ficam só as obras que você enviou. Obras novas e mudanças passam pela aprovação de um admin.'), ehAdmin() ? '<button class="btn" id="exp-obras"><i data-lucide="download"></i> Exportar</button>' : '', 'book-open')}
    <div class="filtros">
      <div class="campo-ic"><i data-lucide="search"></i><input id="busca" placeholder="Buscar obra por título…"/></div>
      <div class="campo-ic"><i data-lucide="tag"></i><select id="f-cat"><option value="">Todas as categorias</option>${categorias.map((c) => `<option value="${c.id}">${esc(c.nome)}</option>`).join('')}</select></div>
      <div class="campo-ic"><i data-lucide="heart"></i><select id="f-publico"><option value="">Shoujo e Yaoi</option><option value="shoujo">🌸 Só Shoujo</option><option value="yaoi">💙 Só Yaoi</option></select></div>
      <div class="campo-ic"><i data-lucide="layers"></i><select id="f-status"><option value="">Todos os status</option>${Object.entries(PUBLICACAO).map(([k, v]) => `<option value="${k}">${v[0]}</option>`).join('')}</select></div>
      ${ehAdmin() ? '<button class="btn" id="importar-bm"><i data-lucide="flower"></i> Better Mangá</button>' : ''}
      <button class="btn" id="importar"><i data-lucide="download"></i> AniList</button>
      <button class="btn btn-rosa" id="nova"><i data-lucide="plus"></i> Nova Obra</button>
      <button class="btn btn-lixeira" id="ver-lixeira" title="Obras apagadas (dá para restaurar)"><i data-lucide="trash-2"></i> Lixeira <em id="n-lixeira"></em></button>
    </div>
    <div class="caixa tabela-obras">
      <div class="lote hidden" id="lote"><span id="lote-n"></span>
        <button class="btn" data-lote="publicado">Publicar</button><button class="btn" data-lote="rascunho">Rascunho</button>
        <button class="btn btn-perigo" data-lote="excluir"><i data-lucide="trash-2"></i> Lixeira</button></div>
      <div class="tabela-wrap" id="tab"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div>
      <div class="rodape-tab"><span id="mostrando"></span><div class="paginacao" id="pag"></div></div>
    </div>`;
  $('#nova').onclick = () => formObra();
  $('#importar').onclick = () => abrirAniList();
  $('#ver-lixeira').onclick = () => abrirLixeira(carregar);
  $('#importar-bm')?.addEventListener('click', () => abrirBetterManga()); // só admin vê o Better Mangá
  $('#exp-obras')?.addEventListener('click', () => exportarTudo('obras', 'id, titulo, titulo_original, tipo, publico, status, classificacao, publicacao, autor, artista, visualizacoes, ultimo_cap_num, ultimo_cap_em, created_at', 'obras-motiscan', (q) => q.order('id')));

  const selecionados = () => [...$$('[data-sel]:checked')].map((c) => Number(c.dataset.sel));
  const atualizarLote = () => {
    const n = selecionados().length;
    $('#lote').classList.toggle('hidden', !n); $('#lote-n').textContent = `${n} selecionada(s)`;
  };
  $$('[data-lote]').forEach((b) => (b.onclick = async () => {
    const ids = selecionados(); if (!ids.length) return;
    if (b.dataset.lote === 'excluir') { await moverLixeira(ids, carregar); return; }
    if (erro((await sb.from('obras').update({ publicacao: b.dataset.lote }).in('id', ids)).error)) return;
    toast('Feito! 🌸'); carregar();
  }));

  async function carregar() {
    const de = (pagina - 1) * POR_PAGINA;
    let q = sb.from('obras').select('id, titulo, capa_url, tipo, publico, classificacao, categoria_ids, visualizacoes, publicacao, capitulos(count)', { count: 'exact' })
      .order('created_at', { ascending: false }).range(de, de + POR_PAGINA - 1);
    const b = $('#busca').value.trim(), c = $('#f-cat').value, st = $('#f-status').value;
    if (b) q = q.ilike('titulo', `%${b}%`);
    if (c) q = q.contains('categoria_ids', [Number(c)]);
    if (st) q = q.eq('publicacao', st);
    const pub = $('#f-publico').value; if (pub) q = q.eq('publico', pub);
    if (!ehAdmin()) q = q.eq('criado_por', usuarioAtual.id); // moderador: só as próprias
    q = q.neq('publicacao', 'lixeira'); // as apagadas ficam na Lixeira
    contarLixeira().then((n) => { const e = $('#n-lixeira'); if (e) e.textContent = n || ''; });
    const { data: obras, count, error } = await q;
    if (!vivo()) return;
    if (error) return ($('#tab').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    $('#tab').innerHTML = obras.length ? `<table class="tab-obras"><thead><tr>
        <th class="col-sel"><input type="checkbox" id="sel-todos"/></th><th>Capa</th><th>Título</th><th>Categorias</th>
        <th>Capítulos</th><th>Visualizações</th><th>Status</th><th class="col-acoes">Ações</th></tr></thead><tbody>
      ${obras.map((o) => {
        const [pub, cor] = PUBLICACAO[o.publicacao] || PUBLICACAO.publicado;
        const cats = nomesCats(o.categoria_ids);
        return `<tr><td class="col-sel"><input type="checkbox" data-sel="${o.id}"/></td>
          <td><img class="capa-mini" src="${esc(o.capa_url || 'assets/moti.webp')}" loading="lazy" decoding="async"/></td>
          <td><a class="titulo-obra" href="#obra/${o.id}">${esc(o.titulo)}</a>
            <div class="selos">${o.publico === 'yaoi' ? '<span class="selo-yaoi">💙 Yaoi</span>' : '<span class="selo-tipo">🌸 Shoujo</span>'}${o.classificacao === '18' ? '<span class="selo-18">+18</span>' : ''}</div></td>
          <td><div class="cats-mini">${cats.length ? cats.slice(0, 2).map((n) => `<span class="pilula">${esc(n)}</span>`).join('') + (cats.length > 2 ? `<span class="pilula pilula-mais" title="${esc(cats.slice(2).join(', '))}">+${cats.length - 2}</span>` : '') : '<small class="mudo">—</small>'}</div></td>
          <td class="nowrap"><i data-lucide="layers"></i> ${o.capitulos?.[0]?.count ?? 0}</td>
          <td class="nowrap"><i data-lucide="eye"></i> ${compacto(o.visualizacoes)}</td>
          <td><span class="status-pub ${cor}"><i class="ponto"></i>${pub}</span></td>
          <td class="col-acoes nowrap"><a class="btn-ic" href="#obra/${o.id}" title="Editar"><i data-lucide="pencil"></i></a>
            <a class="btn-ic" href="#obra/${o.id}/capitulos" title="Capítulos"><i data-lucide="eye"></i></a>
            <a class="btn-ic btn-com" href="#comentarios/${o.id}" title="Comentários desta obra" data-com-obra="${o.id}"><i data-lucide="message-circle"></i><em></em></a>
            <button class="btn-ic perigo" data-del="${o.id}" title="Mandar para a lixeira"><i data-lucide="trash-2"></i></button></td></tr>`;
      }).join('')}</tbody></table>` : '<p class="vazio">Nenhuma obra encontrada 🌸</p>';
    $('#mostrando').textContent = count ? `Mostrando ${de + 1} – ${de + obras.length} de ${count.toLocaleString('pt-BR')} obras` : '';
    paginacao(Math.ceil((count || 0) / POR_PAGINA));
    $('#sel-todos')?.addEventListener('change', (e) => { $$('[data-sel]').forEach((c) => (c.checked = e.target.checked)); atualizarLote(); });
    $$('[data-sel]').forEach((c) => (c.onchange = atualizarLote));
    $$('#tab [data-del]').forEach((b2) => (b2.onclick = () => moverLixeira(b2.dataset.del, carregar)));
    if (obras.length) sb.rpc('comentarios_contagem', { p_ids: obras.map((o) => o.id) }).then(({ data: cont }) => {
      if (!vivo()) return;
      (cont || []).forEach((c) => {
        const e = $(`[data-com-obra="${c.obra_id}"] em`); if (!e) return;
        e.textContent = c.total > 99 ? '99+' : c.total; e.classList.toggle('quente', c.semana > 0);
        e.parentElement.title = `${c.total} comentário(s)${c.semana ? ` · ${c.semana} nos últimos 7 dias` : ''}`;
      });
    });
    atualizarLote();
  }
  function paginacao(total) {
    if (total <= 1) return ($('#pag').innerHTML = '');
    const nums = [...new Set([1, 2, 3, pagina - 1, pagina, pagina + 1, total])].filter((n) => n >= 1 && n <= total).sort((a, b) => a - b);
    let html = `<button class="pg" data-pg="${pagina - 1}" ${pagina === 1 ? 'disabled' : ''}><i data-lucide="chevron-left"></i></button>`;
    nums.forEach((n, i) => {
      if (i && n - nums[i - 1] > 1) html += '<span class="pg-reti">…</span>';
      html += `<button class="pg ${n === pagina ? 'atual' : ''}" data-pg="${n}">${n}</button>`;
    });
    html += `<button class="pg" data-pg="${pagina + 1}" ${pagina === total ? 'disabled' : ''}><i data-lucide="chevron-right"></i></button>`;
    $('#pag').innerHTML = html;
    $$('[data-pg]').forEach((b) => (b.onclick = () => { pagina = Number(b.dataset.pg); carregar(); }));
  }
  let tm;
  $('#busca').oninput = () => { clearTimeout(tm); tm = setTimeout(() => { pagina = 1; carregar(); }, 400); };
  $('#f-cat').onchange = $('#f-status').onchange = $('#f-publico').onchange = () => { pagina = 1; carregar(); };
  carregar();
}

// ---------- 2a. Importar do AniList ----------
const ANILIST_Q = `query($s:String,$p:Int,$sort:[MediaSort],$tag:[String],$pais:CountryCode){
  Page(page:$p,perPage:20){ pageInfo{hasNextPage}
    media(search:$s,type:MANGA,sort:$sort,tag_in:$tag,countryOfOrigin:$pais,isAdult:false){
      id title{romaji english native} description(asHtml:false) coverImage{extraLarge large} bannerImage
      genres status averageScore countryOfOrigin format
      staff(perPage:4,sort:RELEVANCE){ edges{ role node{ name{full} } } } } } }`;
const STATUS_ANILIST = { FINISHED: 'completo', RELEASING: 'em_andamento', HIATUS: 'hiato' };
const PAISES = [['', 'Todos os países'], ['JP', 'Mangá (Japão)'], ['KR', 'Manhwa (Coreia)'], ['CN', 'Manhua (China)']];
let aniPagina = 1, aniResultados = [];

async function buscarAniList() {
  const termo = $('#ani-busca').value.trim();
  const vars = {
    s: termo || undefined, p: aniPagina,
    sort: termo ? ['SEARCH_MATCH'] : ['POPULARITY_DESC'],
    tag: { shoujo: ['Shoujo'], yaoi: ["Boys' Love"] }[$('#ani-publico').value],
    pais: $('#ani-pais').value || undefined,
  };
  $('#ani-res').innerHTML = '<p class="vazio">Buscando no AniList…</p>';
  try {
    const r = await fetch('https://graphql.anilist.co', {
      method: 'POST', headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ query: ANILIST_Q, variables: vars }),
    });
    const j = await r.json();
    if (j.errors) throw new Error(j.errors[0].message);
    aniResultados = j.data.Page.media;
    const ids = aniResultados.map((m) => m.id);
    const { data: ja } = ids.length ? await sb.from('obras').select('anilist_id').in('anilist_id', ids) : { data: [] };
    const importados = new Set((ja || []).map((o) => o.anilist_id));
    $('#ani-res').innerHTML = aniResultados.length ? aniResultados.map((m, i) => `
      <label class="ani-item ${importados.has(m.id) ? 'ja' : ''}">
        <input type="checkbox" data-ani="${i}" ${importados.has(m.id) ? 'disabled' : ''}/>
        <img src="${esc(m.coverImage.large)}" loading="lazy" decoding="async"/>
        <div><b>${esc(m.title.english || m.title.romaji)}</b>
          <small>${esc(m.countryOfOrigin)} · ${esc(m.format || '')} · ${m.averageScore ? m.averageScore + '%' : 'sem nota'}</small>
          <small>${esc(m.genres.slice(0, 4).join(', '))}</small>
          ${importados.has(m.id) ? '<span class="tag">Já importada</span>' : ''}</div></label>`).join('')
      : '<p class="vazio">Nada encontrado.</p>';
    $('#ani-pag').textContent = `Página ${aniPagina}`;
    $('#ani-prox').disabled = !j.data.Page.pageInfo.hasNextPage;
    $('#ani-ant').disabled = aniPagina === 1;
  } catch (e) {
    $('#ani-res').innerHTML = `<p class="vazio">Erro ao falar com o AniList: ${esc(e.message)}</p>`;
  }
}

function limparDescricao(t) {
  const d = document.createElement('div'); d.innerHTML = (t || '').replace(/<br\s*\/?>/gi, '\n');
  return d.textContent.replace(/\n{3,}/g, '\n\n').trim();
}

async function importarAniList(lista) {
  const generos = [...new Set(lista.flatMap((m) => m.genres))];
  if (generos.length) {
    const { error } = await sb.from('categorias').upsert(generos.map((nome) => ({ nome })), { onConflict: 'nome', ignoreDuplicates: true });
    if (erro(error)) return;
    await carregarCategorias();
  }
  const yaoi = $('#ani-publico')?.value === 'yaoi';
  if (yaoi) { const { error } = await sb.from('categorias').upsert([{ nome: 'Yaoi' }], { onConflict: 'nome', ignoreDuplicates: true }); if (!error) await carregarCategorias(); }
  const catYaoi = categorias.find((c) => c.nome === 'Yaoi')?.id;
  const linhas = lista.map((m) => {
    const autores = m.staff.edges.filter((e) => /story|art/i.test(e.role)).map((e) => e.node.name.full);
    return {
      anilist_id: m.id,
      titulo: m.title.english || m.title.romaji,
      titulo_original: m.title.native || m.title.romaji,
      descricao: limparDescricao(m.description),
      capa_url: m.coverImage.extraLarge || m.coverImage.large,
      banner_url: m.bannerImage,
      autor: [...new Set(autores)].join(', ') || null,
      generos: m.genres,
      nota: m.averageScore,
      status: STATUS_ANILIST[m.status] || 'em_andamento',
      categoria_id: categorias.find((c) => c.nome === m.genres[0])?.id ?? null,
      categoria_ids: [...(yaoi && catYaoi ? [catYaoi] : []), ...m.genres.map((g) => categorias.find((c) => c.nome === g)?.id).filter(Boolean)],
      tipo: { JP: 'manga', KR: 'manhwa', CN: 'manhua', TW: 'manhua' }[m.countryOfOrigin] || 'manhwa',
      publico: yaoi ? 'yaoi' : 'shoujo',
    };
  });
  const { error } = await sb.from('obras').upsert(linhas, { onConflict: 'anilist_id', ignoreDuplicates: true });
  if (erro(error)) return;
  toast(`${linhas.length} obra(s) importada(s)! 🌸`);
  buscarAniList();
}

function abrirAniList() {
  aniPagina = 1;
  $('#modal-box').classList.add('largo');
  $('#modal-box').innerHTML = `<h3><i data-lucide="download"></i> Importar do AniList</h3>
    <div class="barra-topo">
      <input id="ani-busca" placeholder="Nome da obra (vazio = mais populares)"/>
      <select id="ani-pais">${PAISES.map(([v, n]) => `<option value="${v}">${n}</option>`).join('')}</select>
      <select id="ani-publico"><option value="shoujo">🌸 Só shoujo</option><option value="yaoi">💙 Só yaoi (Boys' Love)</option><option value="">Todos</option></select>
      <button class="btn" id="ani-buscar"><i data-lucide="search"></i> Buscar</button>
    </div>
    <div id="ani-res" class="ani-lista"></div>
    <div class="modal-acoes" style="justify-content:space-between;flex-wrap:wrap">
      <span class="barra-topo" style="margin:0;align-items:center">
        <button class="btn" id="ani-ant"><i data-lucide="chevron-left"></i></button><small id="ani-pag"></small>
        <button class="btn" id="ani-prox"><i data-lucide="chevron-right"></i></button></span>
      <span class="barra-topo" style="margin:0">
        <button class="btn" id="cancelar">Fechar</button>
        <button class="btn btn-primario" id="ani-importar"><i data-lucide="download"></i> Importar selecionadas</button></span>
    </div>`;
  $('#modal').classList.remove('hidden');
  $('#cancelar').onclick = () => { fecharModal(); if (location.hash === '#obras') recarregar(); };
  const nova = () => { aniPagina = 1; buscarAniList(); };
  $('#ani-buscar').onclick = nova;
  $('#ani-busca').onkeydown = (e) => { if (e.key === 'Enter') nova(); };
  $('#ani-pais').onchange = nova; $('#ani-publico').onchange = nova;
  $('#ani-ant').onclick = () => { aniPagina--; buscarAniList(); };
  $('#ani-prox').onclick = () => { aniPagina++; buscarAniList(); };
  $('#ani-importar').onclick = async (e) => {
    const sel = [...$$('[data-ani]:checked')].map((c) => aniResultados[c.dataset.ani]);
    if (!sel.length) return toast('Marque pelo menos uma obra.');
    e.target.disabled = true; await importarAniList(sel); e.target.disabled = false;
  };
  buscarAniList();
}

// ---------- 2c. Importar shoujos do Better Mangá ----------
const bm = supabase.createClient(window.MOTI_CONFIG.BM_URL, window.MOTI_CONFIG.BM_KEY, { auth: { persistSession: false, autoRefreshToken: false, storageKey: 'bm-leitura' }, global: { fetch: fetchContado } });
// formatos do Better Mangá que a MotiScan puxa
const BM_FORMATOS = { shoujo: ['Shoujo', 'Shoujo2'], yaoi: ['Yaoi'] };
const PUBLICOS = { shoujo: ['Shoujo', '🌸'], yaoi: ['Yaoi', '💙'], adulto: ['Hentai', '🔞'] };
// classificação 18 no Better Mangá (aceita as grafias comuns)
const BM_18 = ['18', '+18', '18+'];
const eh18 = (a) => BM_18.includes(String(a ?? '').trim());
let bmFormato = 'shoujo', bm18 = true;
const BM_CAMPOS = 'id, kind, title, alt_titles, synopsis, cover_url, banner_url, author, artist, genres, status, age_rating, views, slug, chapter_count, anilist_id';
let bmPagina = 1, bmLista = [];

function statusBM(t) {
  const s = (t || '').toLowerCase();
  if (/complet|finaliz|finished|completed/.test(s)) return 'completo';
  if (/hiat|cancel|pausad/.test(s)) return 'hiato';
  return 'em_andamento';
}
function classifBM(a) {
  const n = String(a ?? '').replace(/\D/g, '');
  return { '10': 'livre', '12': '12', '14': '14', '16': '16', '18': '18' }[n] || 'livre';
}

// obras da MotiScan que vieram do Better Mangá: id do BM → { id, publicacao, caps }
let bmAba = 'novas', bmMinhas = new Map();
async function carregarMinhasBM() {
  const { data } = await sb.from('obras').select('id, titulo, publicacao, bettermanga_id, capitulos(count)').not('bettermanga_id', 'is', null).limit(5000);
  bmMinhas = new Map((data || []).map((o) => [String(o.bettermanga_id), { id: o.id, publicacao: o.publicacao, caps: o.capitulos?.[0]?.count || 0 }]));
}
const idsBM = (filtro) => [...bmMinhas].filter(([, o]) => filtro(o)).map(([k]) => k);
const listaIn = (ids) => `(${ids.map((x) => `"${x}"`).join(',')})`;

async function buscarBM() {
  const termo = $('#bm-busca').value.trim();
  const ordem = $('#bm-ordem').value;
  const de = (bmPagina - 1) * 20;
  $('#bm-res').innerHTML = '<p class="vazio">Buscando no Better Mangá…</p>';
  const publicadas = idsBM((o) => o.publicacao === 'publicado');
  const semPublicar = idsBM((o) => o.publicacao !== 'publicado');
  const todas = [...bmMinhas.keys()];
  const base = (contar) => {
    let q = bm.from('series').select(BM_CAMPOS, contar ? { count: 'exact', head: true } : { count: 'exact' }).eq('published', true);
    // "Todas +18": todas as obras com classificação 18, de qualquer formato
    // botão 🔞: só as obras do formato Hentai
    q = bmFormato === 'adulto' ? q.eq('kind', 'Hentai') : q.in('kind', BM_FORMATOS[bmFormato]);
    if (termo) q = q.ilike('title', `%${termo}%`);
    return q;
  };
  const filtrar = (q, aba) => {
    if (aba === 'novas') {
      // "Incluir +18" desligado esconde as obras +18 do formato escolhido
      if (!bm18 && bmFormato !== 'adulto') q = q.or(`age_rating.is.null,age_rating.not.in.(${BM_18.map((x) => `"${x}"`).join(',')})`);
      return todas.length ? q.not('id', 'in', listaIn(todas)) : q;
    }
    if (aba === 'publicadas') return publicadas.length ? q.in('id', publicadas) : null;
    if (aba === 'rascunho') return semPublicar.length ? q.in('id', semPublicar) : null;
    return q;
  };
  // contadores das abas
  Promise.all(['novas', 'publicadas', 'rascunho'].map(async (aba) => {
    const q = filtrar(base(true), aba);
    return q ? (await q).count || 0 : 0;
  })).then(([n, p, r]) => {
    if (!$('#bm-abas')) return;
    $('[data-bmaba="novas"] em').textContent = n; $('[data-bmaba="publicadas"] em').textContent = p; $('[data-bmaba="rascunho"] em').textContent = r;
    $('[data-bmaba="rascunho"]').hidden = !r && bmAba !== 'rascunho';
  });

  let q = filtrar(base(false), bmAba);
  const vazioAba = { novas: `Todas as obras ${PUBLICOS[bmFormato][0]} do Better Mangá já estão na MotiScan ${PUBLICOS[bmFormato][1]}`, publicadas: 'Nenhuma obra do Better Mangá publicada ainda.', rascunho: 'Nenhuma obra importada esperando publicação.' };
  if (!q) { bmLista = []; $('#bm-res').innerHTML = `<p class="vazio">${vazioAba[bmAba]}</p>`; $('#bm-pag').textContent = ''; return; }
  q = ordem === 'az' ? q.order('title') : ordem === 'caps' ? q.order('chapter_count', { ascending: false, nullsFirst: false }) : q.order('views', { ascending: false });
  const { data: lista, count, error } = await q.range(de, de + 19);
  if (error) return ($('#bm-res').innerHTML = `<p class="vazio">Erro ao ler o Better Mangá: ${esc(error.message)}</p>`);
  bmLista = lista;
  const naMoti = bmAba !== 'novas';
  $('#bm-res').innerHTML = lista.length ? lista.map((m, i) => {
    const minha = bmMinhas.get(String(m.id));
    const faltam = minha ? Math.max(0, (m.chapter_count || 0) - minha.caps) : 0;
    return `<label class="ani-item ${naMoti ? 'na-moti' : ''}">
      ${naMoti ? '' : `<input type="checkbox" data-bm="${i}"/>`}
      <img src="${esc(m.cover_url || 'assets/moti.webp')}" loading="lazy" decoding="async"/>
      <div><b>${esc(m.title)}</b>${eh18(m.age_rating) ? ' <span class="selo-18">+18</span>' : ''}
        <small>${minha ? `MotiScan: ${minha.caps} cap. · Better Mangá: ${m.chapter_count || 0} cap.` : `${m.chapter_count || 0} capítulos`} · ${esc(m.status || '')}</small>
        <small>${esc((m.genres || []).slice(0, 4).join(', '))}</small>
        ${minha ? `<div class="bm-acoes">
            ${minha.publicacao === 'publicado' ? '<span class="tag verde">Publicada</span>' : `<span class="tag">Não publicada</span><button type="button" class="btn btn-mini" data-bmpub="${minha.id}">Publicar</button>`}
            ${faltam ? `<span class="tag vermelha">${faltam} cap. novo(s)</span><button type="button" class="btn btn-mini" data-bmsinc="${i}">Puxar capítulos</button>` : '<span class="tag">Em dia</span>'}
            <a class="btn btn-mini" href="#obra/${minha.id}">Abrir</a></div>` : ''}
      </div></label>`;
  }).join('') : `<p class="vazio">${termo ? 'Nada encontrado com esse título.' : vazioAba[bmAba]}</p>`;
  const total = Math.max(1, Math.ceil((count || 0) / 20));
  $('#bm-pag').textContent = `Página ${bmPagina} de ${total} · ${count || 0} obra(s)`;
  $('#bm-ant').disabled = bmPagina === 1; $('#bm-prox').disabled = bmPagina >= total;
  $('#bm-importar').hidden = naMoti; $('#bm-todas').hidden = naMoti;
  $$('[data-bmpub]').forEach((b) => (b.onclick = async (e) => {
    e.preventDefault();
    if (erro((await sb.from('obras').update({ publicacao: 'publicado' }).eq('id', b.dataset.bmpub)).error)) return;
    toast('Obra publicada no app! 🌸'); await carregarMinhasBM(); buscarBM();
  }));
  $$('[data-bmsinc]').forEach((b) => (b.onclick = async (e) => {
    e.preventDefault();
    const m = bmLista[b.dataset.bmsinc]; const minha = bmMinhas.get(String(m.id));
    b.disabled = true; b.textContent = 'Puxando…';
    try { const n = await copiarCapitulos(minha.id, m.id); toast(n ? `${m.title}: ${n} capítulo(s) novo(s) 🌸` : `${m.title}: já estava em dia 🌸`); }
    catch (err) { toast('Erro: ' + err.message); }
    await carregarMinhasBM(); buscarBM();
  }));
  if (window.lucide) lucide.createIcons();
}

// ids dos capítulos publicados no Better Mangá (só os ids: rápido, sem baixar as páginas)
async function idsCapitulosBM(serieId) {
  const ids = [];
  for (let de = 0; ; de += 1000) {
    const { data: d, error } = await bm.from('chapters').select('id').eq('series_id', serieId).eq('published', true).order('id').range(de, de + 999);
    if (error) throw error;
    ids.push(...d.map((c) => String(c.id))); if (d.length < 1000) break;
  }
  return ids;
}

// Copia para a obra só os capítulos do Better Mangá que ela ainda não tem (as páginas são baixadas só desses)
async function copiarCapitulos(obraId, serieId) {
  const [{ data: ja, error: e1 }, doBM] = await Promise.all([
    sb.from('capitulos').select('bettermanga_id').eq('obra_id', obraId).not('bettermanga_id', 'is', null).limit(10000),
    idsCapitulosBM(serieId),
  ]);
  if (e1) throw e1;
  const tem = new Set((ja || []).map((c) => String(c.bettermanga_id)));
  const faltam = doBM.filter((id) => !tem.has(id));
  let novos = 0;
  for (let i = 0; i < faltam.length; i += 40) {
    const { data: caps, error } = await bm.from('chapters').select('id, number, title, pages, created_at').in('id', faltam.slice(i, i + 40));
    if (error) throw error;
    const linhas = caps.sort((a, b) => Number(a.number) - Number(b.number)).map((c) => ({
      obra_id: obraId, bettermanga_id: c.id, numero: c.number, titulo: c.title,
      paginas: Array.isArray(c.pages) ? c.pages.filter((u) => typeof u === 'string' && u) : [], created_at: c.created_at,
    })).filter((l) => l.paginas.length);
    if (!linhas.length) continue;
    // com ignoreDuplicates, o select devolve só os capítulos que realmente entraram
    const { data: d, error: e2 } = await sb.from('capitulos').upsert(linhas, { onConflict: 'bettermanga_id', ignoreDuplicates: true }).select('id');
    if (e2) throw e2;
    novos += d?.length || 0;
  }
  return novos;
}

async function importarBM(lista, avisar) {
  const generos = [...new Set(lista.flatMap((m) => m.genres || []))];
  if (generos.length) {
    const { error } = await sb.from('categorias').upsert(generos.map((nome) => ({ nome })), { onConflict: 'nome', ignoreDuplicates: true });
    if (error) throw error;
    await carregarCategorias();
  }
  let feitas = 0, caps = 0, revisar = 0;
  const catYaoi = categorias.find((c) => c.nome === 'Yaoi')?.id;
  for (const m of lista) {
    avisar(`Importando ${feitas + 1} de ${lista.length}: ${m.title}…`);
    const ids = (m.genres || []).map((g) => categorias.find((c) => c.nome === g)?.id).filter(Boolean);
    // público da obra: no modo "Todas +18" segue o formato dela no Better Mangá
    const publico = bmFormato === 'adulto' ? (BM_FORMATOS.yaoi.includes(m.kind) ? 'yaoi' : 'shoujo') : bmFormato;
    if (publico === 'yaoi' && catYaoi && !ids.includes(catYaoi)) ids.unshift(catYaoi);
    const mais18 = eh18(m.age_rating);
    if (mais18) revisar++;
    const { data: obra, error } = await sb.from('obras').upsert({
      bettermanga_id: m.id, titulo: m.title, titulo_original: m.alt_titles, descricao: m.synopsis,
      capa_url: m.cover_url, banner_url: m.banner_url, autor: m.author, artista: m.artist,
      generos: m.genres || [], categoria_ids: ids, categoria_id: ids[0] ?? null,
      status: statusBM(m.status), classificacao: classifBM(m.age_rating), visualizacoes: m.views || 0,
      slug: m.slug, anilist_id: m.anilist_id || null, tipo: 'manhwa', publico,
      publicacao: 'publicado',
    }, { onConflict: 'bettermanga_id' }).select('id').single();
    if (error) throw error;
    caps += await copiarCapitulos(obra.id, m.id);
    feitas++;
  }
  return { feitas, caps, revisar };
}

// Sincronização completa feita pelo servidor (confere os capítulos de todas as obras pelo ID e puxa só o que falta).
// O painel só dispara e acompanha o resultado — não precisa baixar nada no navegador.
async function ultimoSyncBM() {
  const { data } = await sb.from('configuracoes').select('valor').eq('chave', 'bm_sync_ultimo').maybeSingle();
  try { return JSON.parse(data?.valor || 'null'); } catch { return null; }
}
async function sincronizarBM(avisar) {
  const antes = (await ultimoSyncBM())?.em;
  const { error } = await sb.rpc('sincronizar_bm_agora');
  if (error) throw error;
  const inicio = Date.now();
  while (Date.now() - inicio < 170000) {
    await new Promise((r) => setTimeout(r, 2500));
    const u = await ultimoSyncBM();
    if (u && u.em !== antes) { if (u.erro) throw new Error(u.erro); return u; }
    avisar?.(`Conferindo todas as obras no servidor… ${Math.round((Date.now() - inicio) / 1000)} s`);
  }
  throw new Error('o servidor ainda está trabalhando; confira de novo em 1 minuto');
}
const resumoSyncBM = (u) => {
  const partes = [u.novos ? `<b>${u.novos} capítulo(s) novo(s)</b> — ${esc((u.obras || []).join(', '))}` : 'nenhum capítulo novo'];
  if (u.adiadas) partes.push(`${u.adiadas} obra(s) ficaram para a próxima rodada`);
  if (u.apagados_no_bm?.length) partes.push(`apagados no Better Mangá (continuam aqui): ${esc(u.apagados_no_bm.join(', '))}`);
  if (u.sumiram_do_bm?.length) partes.push(`sumiram do Better Mangá: ${esc(u.sumiram_do_bm.join(', '))}`);
  if (u.falhas?.length) partes.push(`<b class="neg">${u.falhas.length} com problema</b>: ${esc(u.falhas[0])}`);
  return partes.join(' · ');
};

function abrirBetterManga() {
  bmPagina = 1;
  $('#modal-box').classList.add('largo');
  $('#modal-box').innerHTML = `<h3><i data-lucide="flower"></i> Obras do Better Mangá</h3>
    <div class="publico-escolha" id="bm-publico">
      <button type="button" data-bmpublico="shoujo" class="ativo">🌸 Shoujo</button>
      <button type="button" data-bmpublico="yaoi">💙 Yaoi (BL)</button>
      <button type="button" data-bmpublico="adulto">🔞 Hentai</button>
    </div>
    <p class="desc" style="margin:0 0 14px" id="bm-explica"></p>
    <div class="sync-bm" id="bm-auto">
      <label class="check"><input type="checkbox" id="bm-auto-ligado"/> <b>Puxar capítulos novos automaticamente</b></label>
      <small id="bm-auto-info">Carregando…</small>
      <button class="btn btn-mini" id="bm-auto-agora"><i data-lucide="zap"></i> Sincronizar agora</button>
    </div>
    <div class="abas-bm" id="bm-abas">
      <button class="ativa" data-bmaba="novas">Ainda não publicadas <em>…</em></button>
      <button data-bmaba="publicadas">Já publicadas na MotiScan <em>…</em></button>
      <button data-bmaba="rascunho" hidden>Importadas sem publicar <em>…</em></button>
    </div>
    <div class="barra-topo">
      <input id="bm-busca" placeholder="Buscar pelo título…"/>
      <label class="check" style="margin:0" title="Inclui as obras +18 junto com as outras"><input type="checkbox" id="bm-18"/> Incluir +18</label>
      <select id="bm-ordem"><option value="vistas">Mais vistas</option><option value="caps">Mais capítulos</option><option value="az">A–Z</option></select>
      <button class="btn" id="bm-buscar"><i data-lucide="search"></i> Buscar</button>
      <button class="btn" id="bm-sinc" title="Puxa capítulos novos das obras já importadas"><i data-lucide="refresh-cw"></i> Sincronizar capítulos</button>
    </div>
    <div id="bm-res" class="ani-lista"></div>
    <p id="bm-prog" class="desc"></p>
    <div class="modal-acoes" style="justify-content:space-between;flex-wrap:wrap">
      <span class="barra-topo" style="margin:0;align-items:center">
        <button class="btn" id="bm-ant"><i data-lucide="chevron-left"></i></button><small id="bm-pag"></small>
        <button class="btn" id="bm-prox"><i data-lucide="chevron-right"></i></button></span>
      <span class="barra-topo" style="margin:0">
        <button class="btn" id="bm-todas">Marcar página</button>
        <button class="btn" id="cancelar">Fechar</button>
        <button class="btn btn-primario" id="bm-importar"><i data-lucide="download"></i> Importar selecionadas</button></span>
    </div>`;
  $('#modal').classList.remove('hidden');
  const avisar = (t) => ($('#bm-prog').textContent = t);
  const ocupado = (sim) => $$('#modal-box button').forEach((b) => (b.disabled = sim));
  $('#cancelar').onclick = () => { fecharModal(); if (location.hash === '#obras') recarregar(); };
  const nova = () => { bmPagina = 1; buscarBM(); };
  $('#bm-buscar').onclick = nova;
  $('#bm-busca').onkeydown = (e) => { if (e.key === 'Enter') nova(); };
  $('#bm-ant').onclick = () => { bmPagina--; buscarBM(); };
  $('#bm-prox').onclick = () => { bmPagina++; buscarBM(); };
  $('#bm-todas').onclick = () => $$('[data-bm]:not(:disabled)').forEach((c) => (c.checked = true));
  $('#bm-ordem').onchange = nova;
  $$('[data-bmaba]').forEach((t) => (t.onclick = () => {
    bmAba = t.dataset.bmaba; $$('[data-bmaba]').forEach((x) => x.classList.toggle('ativa', x === t)); nova();
  }));
  $('#bm-importar').onclick = async () => {
    const sel = [...$$('[data-bm]:checked')].map((c) => bmLista[c.dataset.bm]);
    if (!sel.length) return toast('Marque pelo menos uma obra.');
    ocupado(true);
    try {
      const r = await importarBM(sel, avisar); avisar('');
      toast(`${r.feitas} obra(s) e ${r.caps} capítulo(s) importados! ${PUBLICOS[bmFormato][1]}${r.revisar ? ` · ${r.revisar} delas +18` : ''}`);
    }
    catch (e) { avisar('Erro: ' + e.message); }
    ocupado(false); await carregarMinhasBM(); buscarBM();
  };
  const sincronizarTudo = async () => {
    ocupado(true); avisar('Conferindo todas as obras no servidor…');
    $('#bm-auto-info').textContent = 'Sincronizando no servidor…';
    try { const u = await sincronizarBM(avisar); avisar(`Pronto em ${u.segundos} s: ${u.conferidas} obra(s) conferidas, ${u.novos} capítulo(s) novo(s).`); }
    catch (e) { avisar('Erro: ' + e.message); }
    ocupado(false); await infoAuto(); await carregarMinhasBM(); buscarBM();
  };
  $('#bm-sinc').onclick = sincronizarTudo;
  // sincronização automática (a cada 15 min, feita pelo próprio servidor — não precisa deixar o painel aberto)
  const infoAuto = async () => {
    const { data } = await sb.from('configuracoes').select('chave, valor').in('chave', ['bm_sync_ativo', 'bm_sync_ultimo']);
    const c = {}; (data || []).forEach((l) => (c[l.chave] = l.valor));
    if (!$('#bm-auto-ligado')) return;
    $('#bm-auto-ligado').checked = (c.bm_sync_ativo ?? 'true') === 'true';
    let u = null; try { u = JSON.parse(c.bm_sync_ultimo || 'null'); } catch {}
    $('#bm-auto-info').innerHTML = !u ? 'Confere o Better Mangá a cada 15 minutos.'
      : u.erro ? `A cada 15 min · última tentativa ${atras(u.em)}: <b class="neg">erro</b> — ${esc(u.erro)}`
      : `A cada 15 min · última ${atras(u.em)}${u.segundos != null ? ` (${u.segundos} s)` : ''}: ${resumoSyncBM(u)}`;
  };
  $('#bm-auto-ligado').onchange = async (e) => {
    const { error } = await sb.from('configuracoes').upsert([{ chave: 'bm_sync_ativo', valor: e.target.checked ? 'true' : 'false' }]);
    if (!erro(error)) toast(e.target.checked ? 'Sincronização automática ligada 🔄' : 'Sincronização automática desligada');
  };
  $('#bm-auto-agora').onclick = sincronizarTudo;
  infoAuto();
  bmAba = 'novas';
  const explicar = () => ($('#bm-explica').innerHTML = bmFormato === 'adulto'
    ? 'Somente as obras do formato <b>Hentai</b> do Better Mangá. Entram publicadas, com o selo 18 no app. A importação copia a obra e todos os capítulos.'
    : bmFormato === 'yaoi'
    ? 'Obras do formato <b>Yaoi</b> (Boys\' Love) do Better Mangá, com as +18 incluídas. Entram com a categoria <b>Yaoi</b>. A importação copia a obra e todos os capítulos.'
    : 'Obras do formato <b>Shoujo</b> do Better Mangá, separadas entre as que ainda não estão na MotiScan e as que já foram publicadas. A importação copia a obra e todos os capítulos.');
  $$('[data-bmpublico]').forEach((b) => (b.onclick = () => {
    bmFormato = b.dataset.bmpublico; $$('[data-bmpublico]').forEach((x) => x.classList.toggle('ativo', x === b));
    $('#modal-box').classList.toggle('modo-yaoi', bmFormato === 'yaoi'); $('#bm-18').closest('label').hidden = bmFormato === 'adulto'; explicar(); nova();
  }));
  $('#bm-18').checked = bm18;
  $('#bm-18').onchange = (e) => { bm18 = e.target.checked; nova(); };
  $('#modal-box').classList.toggle('modo-yaoi', bmFormato === 'yaoi');
  $$('[data-bmpublico]').forEach((x) => x.classList.toggle('ativo', x.dataset.bmpublico === bmFormato));
  explicar();
  carregarMinhasBM().then(buscarBM);
}

// ---------- 2b. Editar / nova obra ----------
async function paginaObra(id, abaInicial = 'info') {
  const nova = id === 'nova';
  let o = { titulo: '', tipo: 'manhwa', publico: 'shoujo', publicacao: 'publicado', classificacao: 'livre', status: 'em_andamento', categoria_ids: [], comentarios: true, destaque: false };
  if (!nova) {
    const { data: d, error } = await sb.from('obras').select('*').eq('id', id).maybeSingle();
    if (error || !d) return ($('#pagina').innerHTML = '<p class="vazio">Obra não encontrada.</p>');
    // moderador só entra nas obras que ele mesmo enviou (o banco também bloqueia)
    if (!ehAdmin() && d.criado_por !== usuarioAtual.id) {
      return ($('#pagina').innerHTML = `${cabecalho('Sem acesso', 'Esta obra foi enviada por outra pessoa da equipe.', '', 'lock')}
        <div class="caixa"><p class="vazio">Você só pode ver e editar as obras que <b>você</b> enviou 🌸<br><br><a class="btn btn-primario" href="#obras">Ver minhas obras</a></p></div>`);
    }
    if (d.publicacao === 'lixeira') {
      const dias = diasRestantes(d.apagada_em);
      $('#pagina').innerHTML = `${cabecalho('Obra na lixeira', 'Ela não aparece no app enquanto estiver aqui.', '', 'trash-2')}
        <div class="caixa obra-na-lixeira">
          <img src="${esc(d.capa_url || 'assets/moti.webp')}"/>
          <div><h3>${esc(d.titulo)}</h3>
            <p class="desc">Apagada em ${data(d.apagada_em)}. ${ehAdmin() ? `Será apagada de vez em <b>${dias} ${dias === 1 ? 'dia' : 'dias'}</b>.` : `Fica na lixeira por mais <b>${dias} ${dias === 1 ? 'dia' : 'dias'}</b>.`}</p>
            <div class="barra-topo" style="margin:0">
              <a class="btn" href="#obras"><i data-lucide="arrow-left"></i> Voltar</a>
              <button class="btn btn-primario" id="obra-restaurar"><i data-lucide="undo-2"></i> Restaurar obra</button>
              ${ehAdmin() ? '<button class="btn btn-perigo" id="obra-apagar-vez"><i data-lucide="flame"></i> Apagar de vez</button>' : ''}</div></div>
        </div>`;
      $('#obra-restaurar').onclick = async () => { if (await restaurarLixeira([d.id])) navegar(); };
      $('#obra-apagar-vez')?.addEventListener('click', async () => {
        if (!confirm('Apagar esta obra DE VEZ?\n\nCapítulos, páginas e comentários somem para sempre.')) return;
        if (await apagarDeVez([d.id])) { toast('Apagada de vez'); location.hash = 'obras'; }
      });
      return;
    }
    o = d;
  }
  let cats = [...(o.categoria_ids || [])];
  const arq = { capa: null, banner: null };
  const sel = (nome, opcoes, atual) => `<select name="${nome}">${Object.entries(opcoes).map(([k, v]) => `<option value="${k}" ${k === String(atual) ? 'selected' : ''}>${Array.isArray(v) ? v[0] : v}</option>`).join('')}</select>`;
  const abas = [['info', 'Informações', 'info'], ['detalhes', 'Detalhes', 'list'], ['capitulos', 'Capítulos', 'layers'], ['config', 'Configurações', 'settings']];

  $('#pagina').innerHTML = `${cabecalho(nova ? 'Nova Obra' : 'Editar Obra', nova ? 'Preencha as informações da nova obra.' : 'Altere as informações, configurações e detalhes da obra.', '', nova ? 'book-plus' : 'square-pen')}
    <form id="form-obra" class="editor">
      <aside class="caixa editor-midia">
        <div class="capa-grande"><img id="prev-capa" src="${esc(o.capa_url || 'assets/moti.webp')}"/>
          <label class="btn-ic sobre" title="Trocar capa"><i data-lucide="square-pen"></i><input type="file" accept="image/*" id="arq-capa" hidden/></label></div>
        <label class="btn btn-largo"><i data-lucide="upload"></i> Alterar Capa<input type="file" accept="image/*" id="arq-capa2" hidden/></label>
        <p class="rot-banner">Banner <span>(Opcional)</span></p>
        <div class="banner-mini"><img id="prev-banner" src="${esc(o.banner_url || '')}" ${o.banner_url ? '' : 'hidden'}/>
          <label class="btn-ic sobre" title="Trocar banner"><i data-lucide="square-pen"></i><input type="file" accept="image/*" id="arq-banner" hidden/></label></div>
        <label class="btn btn-largo"><i data-lucide="upload"></i> Alterar Banner<input type="file" accept="image/*" id="arq-banner2" hidden/></label>
      </aside>

      <section class="caixa editor-abas">
        <div class="abas-obra">${abas.map(([k, n, ic]) => `<button type="button" class="aba-obra ${k === abaInicial ? 'ativa' : ''}" data-aba="${k}" ${nova && k === 'capitulos' ? 'disabled title="Salve a obra primeiro"' : ''}><i data-lucide="${ic}"></i>${n}</button>`).join('')}</div>

        <div class="painel-aba" data-painel="info">
          <div class="grade-campos">
            <label>Título da Obra <em>*</em><input name="titulo" required value="${esc(o.titulo)}"/><div id="aviso-dup" class="aviso-dup hidden"></div></label>
            <label>Título Alternativo<input name="titulo_original" value="${esc(o.titulo_original)}"/></label>
            <label>Tipo <em>*</em><div class="campo-ic"><i data-lucide="heart"></i>${sel('publico', { shoujo: '🌸 Shoujo', yaoi: '💙 Yaoi' }, o.publico || 'shoujo')}</div></label>
            <label>Status <em>*</em><div class="campo-ic"><i class="ponto ${PUBLICACAO[o.publicacao]?.[1] || 'verde'}" id="ponto-pub"></i>${sel('publicacao', PUBLICACAO, o.publicacao)}</div></label>
          </div>
          <div class="grade-campos cats-linha">
            <div><span class="rot">Categorias <em>*</em></span><div class="chips-cat" id="chips-cat"></div></div>
            <label>Classificação<div class="campo-ic">${sel('classificacao', CLASSIFICACAO, o.classificacao)}</div></label>
          </div>
          <label>Sinopse <em>*</em><div class="contador-wrap"><textarea name="descricao" rows="5" maxlength="2000" id="sinopse">${esc(o.descricao)}</textarea><small id="contador"></small></div></label>
        </div>

        <div class="painel-aba" data-painel="detalhes">
          <div class="grade-campos">
            <label>Autor(a)<input name="autor" value="${esc(o.autor)}"/></label>
            <label>Artista<input name="artista" value="${esc(o.artista)}"/></label>
            <label>Lançamento<div class="campo-ic">${sel('status', STATUS_OBRA, o.status)}</div></label>
            <label>Ano<input name="ano" type="number" min="1900" max="2100" value="${esc(o.ano)}"/></label>
            <label>Nota (0–100)<input name="nota" type="number" min="0" max="100" value="${esc(o.nota)}"/></label>
            <label>ID no AniList<input value="${esc(o.anilist_id || '—')}" disabled/></label>
          </div>
        </div>

        <div class="painel-aba" data-painel="capitulos">
          <div class="caps-layout">
            <div class="cap-form" id="cap-form">
              <h4 id="cap-form-titulo"><i data-lucide="upload"></i> Novo capítulo</h4>
              <div class="cap-linha">
                <label>Número<input type="number" step="any" id="cap-num"/></label>
                <label>Título (opcional)<input id="cap-tit"/></label>
                ${ehAdmin() ? '<label title="0 = grátis">💎 Preço (gemas)<input type="number" min="0" step="1" id="cap-preco" value="0"/></label>' : ''}
                <label class="cap-agendar" title="Deixe vazio para publicar agora">⏰ Agendar (opcional)<input type="datetime-local" id="cap-agendar"/></label>
              </div>
              <label class="soltar" id="soltar">
                <input type="file" id="cap-arqs" multiple accept="image/*,.zip,application/zip,.pdf,application/pdf" hidden/>
                <i data-lucide="upload"></i>
                <b>Arraste imagens, .zip ou .pdf ou toque para escolher</b>
                <small>ZIP/PDF: as imagens são extraídas e só elas são salvas. Ordem pelo nome (01.jpg, 02.jpg…)</small>
                <span id="soltar-info" class="soltar-info"></span>
              </label>
              <label class="rot-links"><i data-lucide="link"></i> Ou links das páginas (um por linha)
                <textarea id="cap-links" rows="4" placeholder="https://…/01.jpg&#10;https://…/02.jpg"></textarea></label>
              <p id="cap-prog" class="cap-prog"></p>
              <button type="button" class="btn-publicar" id="cap-publicar">Publicar capítulo</button>
              <button type="button" class="btn btn-ghost hidden" id="cap-cancelar">Cancelar edição</button>
            </div>
            <div class="cap-lista-caixa">
              <div class="cap-lista-topo"><b>Capítulos</b><small id="cap-total"></small><button type="button" class="btn mini-btn" id="cap-rostos" title="Acha os rostos dos personagens e salva a capa de cada capítulo">✨ Capas com rosto</button></div>
              ${ehAdmin() ? `<details class="precos-lote"><summary><i data-lucide="gem"></i> Preço em gemas (vários capítulos)</summary>
                <div class="precos-linha">
                  <label>Do cap.<input type="number" step="any" id="pl-de" placeholder="1"/></label>
                  <label>Até o cap.<input type="number" step="any" id="pl-ate" placeholder="fim"/></label>
                  <label>💎 Gemas<input type="number" min="0" step="1" id="pl-preco" value="60"/></label>
                </div>
                <div class="precos-linha">
                  <button type="button" class="btn btn-rosa" id="pl-aplicar"><i data-lucide="check"></i> Aplicar</button>
                  <button type="button" class="btn" id="pl-gratis"><i data-lucide="gift"></i> Deixar todos grátis</button>
                </div>
                <small class="dica">Ex.: do 4 até vazio com 60 → do capítulo 4 em diante custa 60 gemas (como no Manta: 1 a 3 grátis).</small>
              </details>` : ''}
              <div id="caps" class="cap-lista"></div>
            </div>
          </div>
        </div>

        <div class="painel-aba" data-painel="config">
          <div class="grade-campos">
            <label>Slug (endereço no site)<input name="slug" value="${esc(o.slug)}" placeholder="gerado pelo título"/></label>
            <label>Visualizações<input name="visualizacoes" type="number" min="0" value="${esc(o.visualizacoes ?? 0)}"/></label>
          </div>
          <div class="opcoes">
            ${campoHtml({ k: 'destaque', t: 'bool', l: '⭐ Destaque — aparece na vitrine do Início e em Destaques no app' }, !!o.destaque)}
            ${campoHtml({ k: 'comentarios', t: 'bool', l: '💬 Permitir comentários — leitores podem comentar nos capítulos' }, o.comentarios !== false)}
          </div>
          ${nova ? '' : '<div class="obra-app" id="obra-app"><b><i data-lucide="smartphone"></i> Esta obra no app</b><div class="obra-app-grade"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>'}
        </div>
      </section>

      <div class="caixa editor-rodape">
        <a href="#obras" class="btn"><i data-lucide="arrow-left"></i> Voltar</a>
        <span class="barra-topo" style="margin:0">
          ${nova ? '' : `<a class="btn link-com" href="#comentarios/${o.id}"><i data-lucide="message-circle"></i> Comentários</a>`}
          ${nova ? '' : '<button type="button" class="btn btn-excluir" id="excluir-obra"><i data-lucide="trash-2"></i> Apagar Obra</button>'}
          <button class="btn btn-primario" id="salvar-obra"><i data-lucide="save"></i> ${nova ? 'Criar Obra' : 'Salvar Alterações'}</button></span>
      </div>
    </form>`;

  // abas
  const mostrarAba = (k) => {
    $$('.aba-obra').forEach((b) => b.classList.toggle('ativa', b.dataset.aba === k));
    $$('.painel-aba').forEach((p) => p.classList.toggle('hidden', p.dataset.painel !== k));
    $('#form-obra').classList.toggle('aba-capitulos', k === 'capitulos');
    if (k === 'capitulos' && !nova) carregarCapitulos(o);
  };
  $$('.aba-obra').forEach((b) => (b.onclick = () => mostrarAba(b.dataset.aba)));
  mostrarAba(nova && abaInicial === 'capitulos' ? 'info' : abaInicial);

  // imagens
  const prever = (inp, tipo) => (inp.onchange = () => {
    const f = inp.files[0]; if (!f) return;
    arq[tipo] = f; const img = $('#prev-' + tipo); img.src = URL.createObjectURL(f); img.hidden = false;
  });
  prever($('#arq-capa'), 'capa'); prever($('#arq-capa2'), 'capa'); prever($('#arq-banner'), 'banner'); prever($('#arq-banner2'), 'banner');

  // categorias em chips
  const desenharCats = () => {
    const livres = categorias.filter((c) => !cats.includes(c.id));
    $('#chips-cat').innerHTML = nomesCats(cats).map((n, i) => `<span class="chip-cat">${esc(n)}<button type="button" data-tirar="${cats[i]}"><i data-lucide="x"></i></button></span>`).join('')
      + `<span class="add-cat"><i data-lucide="plus"></i> Adicionar<select id="add-cat"><option value=""></option>${livres.map((c) => `<option value="${c.id}">${esc(c.nome)}</option>`).join('')}<option value="__nova">+ Criar nova…</option></select></span>`;
    $$('[data-tirar]').forEach((b) => (b.onclick = () => { cats = cats.filter((x) => x != b.dataset.tirar); sujo = true; desenharCats(); }));
    $('#add-cat').onchange = async (e) => {
      let v = e.target.value;
      if (v === '__nova') {
        const nome = prompt('Nome da nova categoria:')?.trim();
        if (!nome) return desenharCats();
        const { data: c, error } = await sb.from('categorias').insert({ nome }).select().single();
        if (erro(error)) return desenharCats();
        await carregarCategorias(); v = c.id;
      }
      if (v) cats.push(Number(v));
      desenharCats();
    };
  };
  desenharCats();

  // contador da sinopse e cor do status
  const cont = () => ($('#contador').textContent = `${$('#sinopse').value.length} / 2000`);
  $('#sinopse').oninput = cont; cont();
  if (!nova) sb.rpc('estatisticas_obra', { p_obra: o.id }).then(({ data: n, error: e2 }) => {
    const el = $('#obra-app .obra-app-grade'); if (!el) return;
    el.innerHTML = e2 ? `<p class="vazio">${esc(e2.message)}</p>` : [['heart', n.salvos, 'salvaram', 'rosa'], ['bell-ring', n.alertas, 'com sino', 'pessego'], ['book-open-check', n.lendo, 'lendo agora', 'ceu'],
      ['thumbs-up', n.curtidas, 'curtiram', 'menta'], ['thumbs-down', n.nao_curtidas, 'não curtiram', 'lilas']]
      .map(([ic, val, t, cor]) => `<div class="mini-stat cor-${cor}"><i data-lucide="${ic}"></i><b>${Number(val || 0).toLocaleString('pt-BR')}</b><small>${t}</small></div>`).join('');
  });
  const f = $('#form-obra');
  // obra duplicada: avisa enquanto digita o título se já existe uma com nome parecido
  let tDup;
  f.elements.titulo.addEventListener('input', () => {
    clearTimeout(tDup);
    tDup = setTimeout(async () => {
      const t = f.elements.titulo?.value.trim() || '';
      const aviso = $('#aviso-dup'); if (!aviso) return;
      if (t.length < 3 || (!nova && t === o.titulo)) return aviso.classList.add('hidden');
      const { data: iguais } = await sb.rpc('obras_parecidas', { p_titulo: t, p_ignorar: nova ? null : o.id });
      if (!$('#aviso-dup')) return;
      aviso.classList.toggle('hidden', !iguais?.length);
      if (iguais?.length) aviso.innerHTML = `<b>⚠️ Já existe obra com nome parecido:</b>` + iguais.map((x) =>
        `<a href="#obra/${x.id}" target="_blank"><img src="${esc(x.capa_url || 'assets/moti.webp')}"/>${esc(x.titulo)} <em>${x.parecido}% parecido${x.publicacao !== 'publicado' ? ' · ' + esc(PUBLICACAO[x.publicacao]?.[0] || x.publicacao) : ''}</em></a>`).join('');
    }, 450);
  });
  f.elements.publicacao.onchange = (e) => ($('#ponto-pub').className = 'ponto ' + PUBLICACAO[e.target.value][1]);
  // marca "não salvo" quando mexem nos dados da obra (a aba Capítulos salva sozinha)
  let sujo = false;
  const marcar = (e) => { if (!e.target.closest('[data-painel="capitulos"]')) sujo = true; };
  f.addEventListener('input', marcar); f.addEventListener('change', marcar);
  temAlteracoes = () => sujo && !!$('#form-obra');

  // salvar
  f.onsubmit = async (e) => {
    e.preventDefault();
    if (!cats.length) { mostrarAba('info'); return toast('Escolha pelo menos uma categoria.'); }
    const btn = $('#salvar-obra'); btn.disabled = true;
    try {
      const val = (k) => f.elements[k].value.trim() || null;
      const num = (k) => (f.elements[k].value === '' ? null : Number(f.elements[k].value));
      const d = {
        titulo: val('titulo'), titulo_original: val('titulo_original'), publicacao: val('publicacao'),
        classificacao: val('classificacao'), publico: val('publico') || 'shoujo', descricao: val('descricao'), autor: val('autor'), artista: val('artista'),
        status: val('status'), ano: num('ano'), nota: num('nota'), visualizacoes: num('visualizacoes') || 0,
        destaque: f.elements.destaque.checked, comentarios: f.elements.comentarios.checked,
        slug: val('slug') || f.elements.titulo.value.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, ''),
        categoria_ids: cats, categoria_id: cats[0] ?? null,
      };
      if (arq.capa) d.capa_url = await upload(arq.capa, 'capas');
      if (arq.banner) d.banner_url = await upload(arq.banner, 'banners');
      if (nova) {
        const { data: criada, error } = await sb.from('obras').insert(d).select('id').single();
        if (erro(error)) return;
        sujo = false;
        toast(semAprovacao() ? 'Obra criada! 🌸' : 'Obra enviada para aprovação 🌸'); location.hash = `obra/${criada.id}/capitulos`;
      } else {
        if (erro((await sb.from('obras').update(d).eq('id', o.id)).error)) return;
        arq.capa = arq.banner = null; sujo = false;
        if (semAprovacao()) { Object.assign(o, d); toast('Alterações salvas! 🌸'); } else toast('Enviado para aprovação de um admin 🌸');
      }
    } catch (e2) { toast('Erro: ' + e2.message); } finally { btn.disabled = false; }
  };
  $('#excluir-obra')?.addEventListener('click', async () => {
    if (await moverLixeira(o.id, () => {})) { sujo = false; location.hash = 'obras'; }
  });
  if (!nova) prepararFormCapitulo(o);
}

// ---------- Capítulos (formulário + lista) ----------
const atras = (d) => {
  const m = Math.floor((Date.now() - new Date(d)) / 60000);
  if (m < 60) return `${Math.max(1, m)}min atrás`;
  if (m < 1440) return `${Math.floor(m / 60)}h atrás`;
  if (m < 43200) return `${Math.floor(m / 1440)}d atrás`;
  return data(d);
};
let capEditando = null, capArquivos = [], capsAtuais = [];

let libsCarregadas = {};
function carregarScript(url) {
  return libsCarregadas[url] ||= new Promise((ok, falha) => {
    const sc = document.createElement('script'); sc.src = url; sc.onload = ok; sc.onerror = () => falha(new Error('não carregou ' + url));
    document.head.appendChild(sc);
  });
}
const ehImagem = (nome) => /\.(jpe?g|png|webp|gif|avif|bmp)$/i.test(nome);
const ordemNome = (a, b) => a.name.localeCompare(b.name, undefined, { numeric: true });

async function extrairPaginas(arquivos, avisar) {
  const saida = [];
  for (const f of arquivos) {
    if (/\.zip$/i.test(f.name) || f.type.includes('zip')) {
      avisar(`Abrindo ${f.name}…`);
      await carregarScript('https://cdn.jsdelivr.net/npm/jszip@3.10.1/dist/jszip.min.js');
      const zip = await JSZip.loadAsync(f);
      const itens = Object.values(zip.files).filter((z) => !z.dir && ehImagem(z.name) && !z.name.includes('__MACOSX'))
        .sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true }));
      for (const z of itens) {
        const blob = await z.async('blob');
        saida.push(new File([blob], z.name.split('/').pop(), { type: blob.type || tipoPorNome(z.name) }));
      }
    } else if (/\.pdf$/i.test(f.name) || f.type === 'application/pdf') {
      avisar(`Abrindo ${f.name}…`);
      await carregarScript('https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/build/pdf.min.js');
      pdfjsLib.GlobalWorkerOptions.workerSrc = 'https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/build/pdf.worker.min.js';
      const pdf = await pdfjsLib.getDocument({ data: await f.arrayBuffer() }).promise;
      for (let n = 1; n <= pdf.numPages; n++) {
        avisar(`Convertendo página ${n} de ${pdf.numPages} do PDF…`);
        const pg = await pdf.getPage(n);
        const vp = pg.getViewport({ scale: Math.min(2, 1400 / pg.getViewport({ scale: 1 }).width) });
        const cv = document.createElement('canvas'); cv.width = vp.width; cv.height = vp.height;
        await pg.render({ canvasContext: cv.getContext('2d'), viewport: vp }).promise;
        const blob = await new Promise((ok) => cv.toBlob(ok, 'image/webp', 0.9));
        saida.push(new File([blob], `${String(n).padStart(3, '0')}.webp`, { type: 'image/webp' }));
      }
    } else if (ehImagem(f.name) || f.type.startsWith('image/')) saida.push(f);
  }
  // imagens soltas em ordem de nome; as de ZIP/PDF já vêm em ordem
  return saida;
}

function prepararFormCapitulo(o) {
  const zona = $('#soltar'), inp = $('#cap-arqs');
  const mostrar = () => {
    const n = capArquivos.length;
    $('#soltar-info').textContent = n ? `${n} arquivo(s): ${capArquivos.slice(0, 3).map((f) => f.name).join(', ')}${n > 3 ? '…' : ''}` : '';
    zona.classList.toggle('cheia', !!n);
  };
  inp.onchange = () => { capArquivos = [...inp.files].sort(ordemNome); mostrar(); };
  ['dragenter', 'dragover'].forEach((ev) => zona.addEventListener(ev, (e) => { e.preventDefault(); zona.classList.add('sobre'); }));
  ['dragleave', 'drop'].forEach((ev) => zona.addEventListener(ev, (e) => { e.preventDefault(); zona.classList.remove('sobre'); }));
  zona.addEventListener('drop', (e) => { capArquivos = [...e.dataTransfer.files].sort(ordemNome); mostrar(); });
  $$('#cap-form input').forEach((el) => el.addEventListener('keydown', (e) => { if (e.key === 'Enter') e.preventDefault(); }));

  const limpar = () => {
    capEditando = null; capArquivos = []; inp.value = '';
    $('#cap-tit').value = ''; $('#cap-links').value = ''; $('#cap-prog').textContent = '';
    $('#cap-form-titulo').innerHTML = '<i data-lucide="upload"></i> Novo capítulo';
    $('#cap-publicar').textContent = 'Publicar capítulo';
    $('#cap-cancelar').classList.add('hidden');
    const maior = Math.max(0, ...capsAtuais.map((c) => Number(c.numero) || 0));
    $('#cap-num').value = maior + 1; mostrar();
    if ($('#cap-preco')) $('#cap-preco').value = capsAtuais.find((c) => Number(c.numero) === maior)?.preco || 0;
  };
  window.editarCapitulo = (c) => abrirEditarCapitulo(o, c);
  $('#cap-cancelar').onclick = limpar;

  $('#cap-publicar').onclick = async () => {
    const numero = $('#cap-num').value === '' ? NaN : Number($('#cap-num').value);
    if (Number.isNaN(numero)) return toast('Informe o número do capítulo.');
    const links = $('#cap-links').value.split('\n').map((l) => l.trim()).filter((l) => /^https?:\/\//.test(l));
    if (!capArquivos.length && !links.length) return toast('Envie imagens, um .zip/.pdf ou cole os links.');
    const repetido = capsAtuais.find((c) => Number(c.numero) === numero && c.id !== capEditando?.id);
    if (repetido && !confirm(`Já existe o capítulo ${numero}. Publicar outro com o mesmo número?`)) return;
    const btn = $('#cap-publicar'); btn.disabled = true;
    const avisar = (t) => ($('#cap-prog').textContent = t);
    let enviadas = [];
    try {
      let paginas = links;
      if (capArquivos.length) {
        const imgs = await extrairPaginas(capArquivos, avisar);
        if (!imgs.length) throw new Error('nenhuma imagem encontrada nos arquivos');
        paginas = enviadas = await enviarPaginas(imgs, `obras/${o.id}/cap-${numero}`, avisar);
      }
      const d = { obra_id: o.id, numero, titulo: $('#cap-tit').value.trim() || null, paginas };
      if ($('#cap-preco')) d.preco = Math.max(0, parseInt($('#cap-preco').value, 10) || 0);
      // agendado: entra escondido e o banco publica sozinho na hora marcada
      const agendar = $('#cap-agendar')?.value ? new Date($('#cap-agendar').value) : null;
      if (agendar && agendar > new Date()) { d.publicar_em = agendar.toISOString(); d.publicado = false; }
      const { error } = capEditando ? await sb.from('capitulos').update(d).eq('id', capEditando.id) : await sb.from('capitulos').insert(d);
      if (error) throw error;
      toast(!semAprovacao() ? `Capítulo ${numero} enviado para aprovação 🌸` : d.publicar_em ? `Capítulo ${numero} agendado para ${dataHora(d.publicar_em)} ⏰` : capEditando ? 'Capítulo salvo! 🌸' : `Capítulo ${numero} publicado! 🌸`);
      enviadas = [];
      await carregarCapitulos(o); limpar();
    } catch (e) { avisar('Erro: ' + e.message); if (enviadas.length) apagarArquivos(enviadas).catch(() => {}); }
    btn.disabled = false;
  };
  window.limparFormCapitulo = limpar;
}

// ---------- Janela "Editar capítulo" ----------
function abrirEditarCapitulo(o, c) {
  let paginas = [...(c.paginas || [])];
  let novos = [];
  $('#modal-box').classList.add('largo', 'modal-cap');
  $('#modal-box').innerHTML = `
    <button type="button" class="fechar-x" id="cancelar" aria-label="Fechar"><i data-lucide="x"></i></button>
    <h3>Editar capítulo</h3>
    <div class="cap-linha2">
      <label>Número<input type="number" step="any" id="ec-num" value="${esc(c.numero)}"/></label>
      <label>Título<input id="ec-tit" value="${esc(c.titulo || '')}"/></label>
      ${ehAdmin() ? `<label title="0 = grátis">💎 Preço (gemas)<input type="number" min="0" step="1" id="ec-preco" value="${esc(c.preco || 0)}"/></label>` : ''}
    </div>
    <p class="ec-rot" id="ec-rot"></p>
    <div class="ec-lista" id="ec-lista"></div>
    <button type="button" class="btn ec-add" id="ec-add"><i data-lucide="link"></i> Adicionar link</button>
    <label class="soltar" id="ec-soltar">
      <input type="file" id="ec-arqs" multiple accept="image/*,.zip,application/zip,.pdf,application/pdf" hidden/>
      <i data-lucide="upload"></i><b>Arraste imagens, .zip ou .pdf ou toque para escolher</b>
      <small>As novas páginas entram no fim da lista. ZIP/PDF: só as imagens são salvas. Ordem pelo nome (01.jpg, 02.jpg…)</small>
      <span class="soltar-info" id="ec-info"></span>
    </label>
    <p class="cap-prog" id="ec-prog"></p>
    <button type="button" class="btn-publicar" id="ec-salvar"><i data-lucide="save"></i> Salvar capítulo</button>`;
  $('#modal').classList.remove('hidden');
  $('#cancelar').onclick = fecharModal;

  const ler = () => { $$('#ec-lista [data-i]').forEach((inp) => (paginas[inp.dataset.i] = inp.value.trim())); };
  const desenhar = () => {
    $('#ec-rot').textContent = `Páginas (${paginas.length}) — links editáveis`;
    $('#ec-lista').innerHTML = paginas.length ? paginas.map((u, i) => `
      <div class="ec-pag" draggable="true" data-arr="${i}">
        <img src="${esc(u)}" loading="lazy" alt=""/>
        <span class="ec-n">${i + 1}</span>
        <input data-i="${i}" value="${esc(u)}" placeholder="https://…"/>
        <span class="ec-setas"><button type="button" data-sobe="${i}" ${i ? '' : 'disabled'} aria-label="Subir"><i data-lucide="chevron-up"></i></button>
          <button type="button" data-desce="${i}" ${i < paginas.length - 1 ? '' : 'disabled'} aria-label="Descer"><i data-lucide="chevron-down"></i></button></span>
        <button type="button" class="ec-x" data-tira="${i}" aria-label="Remover página"><i data-lucide="x"></i></button>
      </div>`).join('') : '<p class="vazio">Nenhuma página. Adicione links ou envie imagens.</p>';
    $$('#ec-lista [data-i]').forEach((inp) => (inp.onchange = () => { ler(); inp.closest('.ec-pag').querySelector('img').src = inp.value; }));
    const mover = (de, para) => { ler(); const [x] = paginas.splice(de, 1); paginas.splice(para, 0, x); desenhar(); };
    $$('#ec-lista [data-sobe]').forEach((b) => (b.onclick = () => mover(+b.dataset.sobe, +b.dataset.sobe - 1)));
    $$('#ec-lista [data-desce]').forEach((b) => (b.onclick = () => mover(+b.dataset.desce, +b.dataset.desce + 1)));
    $$('#ec-lista [data-tira]').forEach((b) => (b.onclick = () => { ler(); paginas.splice(+b.dataset.tira, 1); desenhar(); }));
    let arrastando = null;
    $$('#ec-lista .ec-pag').forEach((el) => {
      el.ondragstart = () => { arrastando = +el.dataset.arr; el.classList.add('arrastando'); };
      el.ondragend = () => el.classList.remove('arrastando');
      el.ondragover = (e) => e.preventDefault();
      el.ondrop = (e) => { e.preventDefault(); if (arrastando !== null && arrastando !== +el.dataset.arr) mover(arrastando, +el.dataset.arr); arrastando = null; };
    });
  };
  desenhar();

  $('#ec-add').onclick = () => { ler(); paginas.push(''); desenhar(); const ult = $$('#ec-lista [data-i]'); ult[ult.length - 1]?.focus(); };
  const zona = $('#ec-soltar'), inp = $('#ec-arqs');
  const mostrar = () => ($('#ec-info').textContent = novos.length ? `${novos.length} arquivo(s) para adicionar ao salvar` : '');
  inp.onchange = () => { novos = [...inp.files].sort(ordemNome); mostrar(); };
  ['dragenter', 'dragover'].forEach((ev) => zona.addEventListener(ev, (e) => { e.preventDefault(); zona.classList.add('sobre'); }));
  ['dragleave', 'drop'].forEach((ev) => zona.addEventListener(ev, (e) => { e.preventDefault(); zona.classList.remove('sobre'); }));
  zona.addEventListener('drop', (e) => { novos = [...e.dataTransfer.files].sort(ordemNome); mostrar(); });

  $('#ec-salvar').onclick = async () => {
    ler();
    const numero = Number($('#ec-num').value);
    if ($('#ec-num').value === '' || Number.isNaN(numero)) return toast('Informe o número do capítulo.');
    const btn = $('#ec-salvar'); btn.disabled = true;
    const avisar = (t) => ($('#ec-prog').textContent = t);
    let enviadas = [];
    try {
      let lista = paginas.filter((u) => /^https?:\/\//.test(u));
      if (novos.length) {
        const imgs = await extrairPaginas(novos, avisar);
        enviadas = await enviarPaginas(imgs, `obras/${o.id}/cap-${numero}`, avisar);
        lista.push(...enviadas);
      }
      const mud = { numero, titulo: $('#ec-tit').value.trim() || null, paginas: lista };
      if ($('#ec-preco')) mud.preco = Math.max(0, parseInt($('#ec-preco').value, 10) || 0);
      const { error } = await sb.from('capitulos').update(mud).eq('id', c.id);
      if (error) throw error;
      enviadas = [];
      // admin: as páginas que foram removidas saem também do armazenamento
      // (moderador não: a mudança ainda vai para aprovação e o capítulo continua usando as antigas)
      if (semAprovacao()) apagarArquivos((c.paginas || []).filter((u) => !lista.includes(u))).catch(() => {});
      fecharModal(); toast(semAprovacao() ? 'Capítulo salvo! 🌸' : 'Alteração enviada para aprovação 🌸'); carregarCapitulos(o);
    } catch (e) { avisar('Erro: ' + e.message); if (enviadas.length) apagarArquivos(enviadas).catch(() => {}); }
    btn.disabled = false;
  };
}

// capa de cada capítulo (como aparece no app) no lugar do número
async function capasDosCapitulos(ids) {
  const mapa = {};
  for (let i = 0; i < ids.length; i += 150) {
    const { data } = await sb.from('capitulo_miniaturas').select('capitulo_id, url, y, fx, fy, zoom, rosto, manual, versao, fofura, mini_url').in('capitulo_id', ids.slice(i, i + 150));
    (data || []).forEach((m) => (mapa[m.capitulo_id] = m));
  }
  return mapa;
}
function capaDaLinha(c, m) {
  const selo = !m ? '<em class="cap-selo vazio" title="Ainda sem capa (a Central de Capas faz)">…</em>'
    : m.manual ? '<em class="cap-selo" title="Escolhida pela equipe">✋</em>'
    : m.fofura >= 0.5 ? '<em class="cap-selo" title="Expressão fofa">💗</em>'
    : m.versao !== (typeof CentralCapas !== 'undefined' ? CentralCapas.VERSAO : '3.5') ? '<em class="cap-selo vazio" title="Capa antiga: vai ser refeita">↻</em>' : '';
  const base = m || (c.miniatura || c.paginas?.[0] ? { url: c.miniatura || c.paginas[0], y: 0, fx: 0.5, fy: 0.5, zoom: 1 } : null);
  return `<span class="cap-capa ${m ? '' : 'sem'}" title="Capítulo ${esc(c.numero)}">${htmlMiniCapa(base)}<b class="cap-capa-num">${esc(c.numero)}</b>${selo}</span>`;
}

async function carregarCapitulos(o) {
  $('#caps').innerHTML = '<div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div>';
  const { data: caps, error: eCaps } = await sb.rpc('caps_equipe', { p_obra: o.id });
  if (eCaps) { $('#caps').innerHTML = `<p class="vazio">Erro: ${esc(eCaps.message)}</p>`; return; }
  capsAtuais = caps || [];
  const pl = $('#pl-aplicar');
  if (pl) {
    const lote = async (de, ate, preco) => {
      const { data: n, error: e } = await sb.rpc('definir_precos', { p_obra: o.id, p_de: de, p_ate: ate, p_preco: preco });
      if (erro(e)) return;
      toast(preco ? `💎 ${preco} gemas em ${n} capítulo(s)` : `${n} capítulo(s) grátis`); carregarCapitulos(o);
    };
    const num = (id) => ($(id).value === '' ? null : Number($(id).value));
    pl.onclick = () => lote(num('#pl-de'), num('#pl-ate'), Math.max(0, parseInt($('#pl-preco').value, 10) || 0));
    $('#pl-gratis').onclick = () => confirm('Deixar todos os capítulos desta obra grátis?') && lote(null, null, 0);
  }
  $('#cap-total').textContent = `${capsAtuais.length} no total`;
  if ($('#cap-rostos')) $('#cap-rostos').onclick = () => capasComRostoDaObra(o);
  if (!capEditando && window.limparFormCapitulo) window.limparFormCapitulo();
  const capas = await capasDosCapitulos(capsAtuais.map((c) => c.id));
  $('#caps').innerHTML = capsAtuais.length ? capsAtuais.map((c) => `
    <div class="cap-item ${c.publicado ? '' : 'off'}" data-cap="${c.id}">
      ${capaDaLinha(c, capas[c.id])}
      <div class="cap-info"><b>Capítulo ${esc(c.numero)}${c.titulo ? ' — ' + esc(c.titulo) : ''}</b>
        <small><i data-lucide="file-image"></i> ${c.paginas.length} páginas · ${atras(c.created_at)} · ${c.preco ? `<span class="preco-cap">💎 ${c.preco}</span>` : '<span class="preco-cap gratis">Grátis</span>'}${c.comentarios ? ` · <span class="preco-cap">💬 ${c.comentarios}</span>` : ''}${!c.publicado && c.publicar_em ? ` · <span class="agendado">⏰ sai ${dataHora(c.publicar_em)}</span>` : ''}</small></div>
      <label class="chave" title="${c.publicado ? 'Publicado' : 'Oculto'}"><input type="checkbox" data-pub="${c.id}" ${c.publicado ? 'checked' : ''}/><span></span></label>
      <button type="button" class="cap-btn" data-ver="${c.id}" title="Ler"><i data-lucide="eye"></i></button>
      <button type="button" class="cap-btn" data-capa="${c.id}" title="Capa do capítulo no app"><i data-lucide="image"></i></button>
      <button type="button" class="cap-btn" data-ed="${c.id}" title="Editar"><i data-lucide="pencil"></i></button>
      <button type="button" class="cap-btn perigo" data-del="${c.id}" title="Excluir"><i data-lucide="trash-2"></i></button>
    </div>`).join('') : '<p class="vazio">Nenhum capítulo ainda. Envie o primeiro! 🌸</p>';
  const acha = (id) => capsAtuais.find((c) => c.id == id);
  // a Central de Capas salvou a capa de um capítulo desta obra: troca na hora
  if (typeof CentralCapas !== 'undefined') {
    const parar = CentralCapas.aoSalvarCapa((m) => {
      const linha = document.querySelector(`#caps [data-cap="${m.capitulo_id}"]`);
      if (!document.body.contains($('#caps'))) return parar();
      if (linha) linha.querySelector('.cap-capa').outerHTML = capaDaLinha(acha(m.capitulo_id) || { numero: m.numero }, m);
    });
  }
  $$('#caps [data-pub]').forEach((c) => (c.onchange = async () => {
    const { error } = await sb.from('capitulos').update({ publicado: c.checked }).eq('id', c.dataset.pub);
    if (erro(error)) { c.checked = !c.checked; return; }
    if (!semAprovacao()) { toast('Pedido enviado para aprovação 🌸'); return carregarCapitulos(o); }
    c.closest('.cap-item').classList.toggle('off', !c.checked); toast(c.checked ? 'Capítulo publicado' : 'Capítulo ocultado');
  }));
  $$('#caps [data-ver]').forEach((b) => (b.onclick = () => verCapitulo(acha(b.dataset.ver))));
  $$('#caps [data-capa]').forEach((b) => (b.onclick = () => escolherCapaCapitulo(acha(b.dataset.capa))));
  $$('#caps [data-ed]').forEach((b) => (b.onclick = () => window.editarCapitulo(acha(b.dataset.ed))));
  $$('#caps [data-del]').forEach((b) => (b.onclick = async () => {
    const c = acha(b.dataset.del);
    if (await excluir('capitulos', 'id', c.id, () => carregarCapitulos(o), `Excluir o capítulo ${c.numero}? As páginas enviadas também serão apagadas.`))
      apagarArquivos(c.paginas).catch(() => {});
  }));
}

// ================= Detector de rostos (capas dos capítulos) =================
// Carrega a página em cinza (largura 300, igual ao app). A maioria das imagens libera a leitura direta (CORS);
// as que não liberam passam pelo proxy da equipe (função imagem-proxy, só para quem está logado no painel).
/** Página inteira como Blob (direto do site ou pelo proxy da equipe). */
async function baixarPaginaBlob(url) {
  try { const r = await fetch(url, { mode: 'cors', credentials: 'omit' }); if (r.ok) return await r.blob(); } catch (_) { /* sem CORS */ }
  const { data: { session } } = await sb.auth.getSession();
  const r = await fetch(`${SUPABASE_URL}/functions/v1/imagem-proxy?url=${encodeURIComponent(url)}`, { headers: { Authorization: `Bearer ${session?.access_token}`, apikey: SUPABASE_ANON_KEY } });
  if (!r.ok) throw new Error(`não consegui abrir a página (${r.status})`);
  return r.blob();
}
async function paginaParaAnalise(url, larg = 300) {
  const abrir = (src) => new Promise((ok, falha) => { const im = new Image(); im.crossOrigin = 'anonymous'; im.onload = () => ok(im); im.onerror = () => falha(new Error('imagem não abriu')); im.src = src; });
  const desenhar = (im) => {
    const w = larg; const h = Math.max(1, Math.round(im.naturalHeight * (larg / im.naturalWidth)));
    const altura = Math.min(h, w * 22); // páginas gigantes: só o começo (igual ao app)
    const cv = document.createElement('canvas'); cv.width = w; cv.height = altura;
    const cx = cv.getContext('2d', { willReadFrequently: true }); cx.drawImage(im, 0, 0, w, h);
    const px = cx.getImageData(0, 0, w, altura).data; // falha se a imagem "sujar" o canvas (sem CORS)
    const cinza = new Uint8Array(w * altura);
    for (let i = 0, j = 0; i < cinza.length; i++, j += 4) cinza[i] = (px[j] * 299 + px[j + 1] * 587 + px[j + 2] * 114) / 1000;
    return { cinza, rgba: px, w, h: altura, canvas: cv };
  };
  try { return desenhar(await abrir(url)); } catch (_) {
    const { data: { session } } = await sb.auth.getSession();
    const r = await fetch(`${SUPABASE_URL}/functions/v1/imagem-proxy?url=${encodeURIComponent(url)}`, { headers: { Authorization: `Bearer ${session?.access_token}`, apikey: SUPABASE_ANON_KEY } });
    if (!r.ok) throw new Error(`não consegui abrir a página (${r.status})`);
    const obj = URL.createObjectURL(await r.blob());
    try { return desenhar(await abrir(obj)); } finally { URL.revokeObjectURL(obj); }
  }
}
// ================= Ferramenta de rosto (capa do capítulo) =================
// Procura os rostos do capítulo todo em paralelo (trabalhadores, sem travar o painel) e mostra cada retrato
// assim que é achado, já com a miniatura nítida. A equipe escolhe um, ajusta arrastando a prévia (ou o
// quadrado na página) e o zoom, e salva — a miniatura leve vai junto para o app.
async function escolherCapaCapitulo(c) {
  if (!c.paginas?.length) return toast('Este capítulo não tem páginas.');
  const { data: atual } = await sb.from('capitulo_miniaturas').select('url, y, fx, fy, zoom, rosto, manual').eq('capitulo_id', c.id).maybeSingle();
  const marca = 'fr' + Date.now().toString(36);
  let url = atual?.url && c.paginas.includes(atual.url) ? atual.url : c.paginas[Math.min(1, c.paginas.length - 1)];
  let rosto = !!atual?.rosto, mexeu = false, pag = null, q = null;
  const paginas = new Map(); // url -> Promise<{ img, W, H, obj }>
  const objetos = [];
  $('#modal-box').classList.add('largo');
  $('#modal-box').innerHTML = `<div id="${marca}" class="fr">
    <h3>Capa do capítulo ${esc(c.numero)}</h3>
    <p class="dica">${atual ? `Capa atual ${atual.manual ? 'escolhida pela equipe ✋' : 'automática'}${atual.rosto ? ' · com rosto 🙂' : ''}. ` : 'Ainda sem capa. '}
      Toque em um rosto para usar. Ajuste <b>arrastando a prévia</b> (ou o quadrado na página) e o zoom.</p>
    <div class="fr-grade">
      <div class="fr-esq">
        <div class="fr-barra">
          <button type="button" class="btn btn-primario" id="fr-achar">✨ Achar rostos</button>
          <button type="button" class="btn" id="fr-parar" hidden>⏹ Parar</button>
          <div class="fr-filtros" id="fr-filtros" hidden>
            <button type="button" class="sel" data-f="todos">Todos</button><button type="button" data-f="fofos">💗 Fofos</button><button type="button" data-f="close">Close</button>
          </div>
        </div>
        <div class="fr-prog" id="fr-prog" hidden><i></i></div>
        <small class="fr-status" id="fr-status"></small>
        <div class="fr-rostos" id="fr-rostos"></div>
        <details class="fr-pags"><summary>Escolher a página na mão (${c.paginas.length} páginas)</summary>
          <div class="capa-cap-paginas">${c.paginas.map((p, i) => `<button type="button" class="capa-cap-pag" data-i="${i}" title="Página ${i + 1}"><img data-src="${esc(p)}" loading="lazy" decoding="async" alt=""/><span>${i + 1}</span></button>`).join('')}</div>
        </details>
      </div>
      <div class="fr-dir">
        <div class="fr-previa" id="fr-previa" title="Arraste para mover · role para aproximar"><canvas id="fr-canvas"></canvas><span class="fr-carregando" id="fr-carregando">Abrindo a página…</span></div>
        <label class="fr-zoom">Zoom <input type="range" id="fr-zoom" min="0" max="100" step="1"/></label>
        <div class="fr-app">
          <div><canvas id="fr-app"></canvas><small>No app</small></div>
          <div class="fr-mapa" id="fr-mapa" title="Toque na página para levar o quadrado até ali"><canvas id="fr-mapa-c"></canvas><i id="fr-ret"></i></div>
        </div>
      </div>
    </div>
    <div class="modal-acoes">
      <button class="btn" id="cc-auto" title="Apaga a escolha; a capa volta a ser automática">Usar automática</button>
      <button class="btn" id="cancelar">Cancelar</button>
      <button class="btn btn-primario" id="cc-salvar">Salvar capa</button>
    </div></div>`;
  $('#modal').classList.remove('hidden');
  const aberto = () => !!document.getElementById(marca) && !$('#modal').classList.contains('hidden');
  const dpr = Math.min(2, window.devicePixelRatio || 1);
  const limita = (v, a, b) => Math.min(Math.max(v, a), b);

  // ---------- página e recorte ----------
  function abrirPagina(u) {
    if (!paginas.has(u)) paginas.set(u, (async () => {
      const obj = URL.createObjectURL(await baixarPaginaBlob(u)); objetos.push(obj);
      const img = new Image(); img.src = obj; await img.decode();
      return { url: u, img, W: img.naturalWidth, H: img.naturalHeight };
    })());
    return paginas.get(u);
  }
  // (y, fx, fy, zoom) do app <-> quadrado em pixels da página
  function deApp(m, W, H) {
    const jan = Math.min(W, H); const z = limita(Number(m.zoom) || 1, 0.3, 1);
    const topo = (Number(m.y) || 0) * Math.max(0, H - jan); const base = (W - jan) / 2;
    return { x0: base + (m.fx ?? 0.5) * (1 - z) * jan, y0: topo + (m.fy ?? 0.5) * (1 - z) * jan, t: z * jan };
  }
  function paraApp() {
    const { W, H } = pag; const jan = Math.min(W, H); const base = (W - jan) / 2;
    const z = limita(q.t / jan, 0.3, 1); const cx = q.x0 + q.t / 2, cy = q.y0 + q.t / 2;
    const topo = limita(cy - jan / 2, 0, Math.max(0, H - jan));
    const fx = z >= 0.999 ? 0.5 : limita(((cx - base) / jan - z / 2) / (1 - z), 0, 1);
    const fy = z >= 0.999 ? 0.5 : limita(((cy - topo) / jan - z / 2) / (1 - z), 0, 1);
    return { y: H > jan ? topo / (H - jan) : 0.5, fx, fy, zoom: z };
  }
  function ajustar() {
    const jan = Math.min(pag.W, pag.H);
    q.t = limita(q.t, jan * 0.3, jan);
    q.x0 = limita(q.x0, 0, pag.W - q.t); q.y0 = limita(q.y0, 0, pag.H - q.t);
  }
  function desenhar() {
    if (!pag || !q || !aberto()) return;
    ajustar();
    for (const [id, lado] of [['fr-canvas', $('#fr-previa').clientWidth || 260], ['fr-app', 75]]) {
      const cv = document.getElementById(id); cv.width = cv.height = Math.round(lado * dpr); cv.style.width = cv.style.height = lado + 'px';
      const cx = cv.getContext('2d'); cx.imageSmoothingQuality = 'high';
      cx.drawImage(pag.img, q.x0, q.y0, q.t, q.t, 0, 0, cv.width, cv.height);
    }
    // mapa: a página inteira em miniatura com o quadrado marcado
    const mapa = $('#fr-mapa'); const larg = 64; const esc2 = larg / pag.W;
    const mc = $('#fr-mapa-c');
    if (mc.dataset.url !== pag.url) {
      mc.width = Math.round(larg * dpr); mc.height = Math.round(Math.min(pag.H * esc2, 4000) * dpr);
      mc.style.width = larg + 'px'; mc.style.height = Math.round(pag.H * esc2) + 'px';
      mc.getContext('2d').drawImage(pag.img, 0, 0, mc.width, Math.round(pag.H * esc2 * dpr)); mc.dataset.url = pag.url;
    }
    const r = $('#fr-ret');
    Object.assign(r.style, { left: q.x0 * esc2 + 'px', top: q.y0 * esc2 + 'px', width: q.t * esc2 + 'px', height: q.t * esc2 + 'px' });
    const alvo = q.y0 * esc2 - mapa.clientHeight / 2 + (q.t * esc2) / 2;
    if (Math.abs(mapa.scrollTop - alvo) > mapa.clientHeight / 3) mapa.scrollTop = alvo;
    $('#fr-zoom').value = Math.round((1 - q.t / Math.min(pag.W, pag.H)) / 0.7 * 100);
    $$('.capa-cap-pag').forEach((b) => b.classList.toggle('sel', c.paginas[b.dataset.i] === pag.url));
  }
  async function mostrar(u, m) {
    url = u; $('#fr-carregando').hidden = false;
    try {
      const p = await abrirPagina(u); if (url !== u || !aberto()) return;
      pag = p; q = m ? deApp(m, p.W, p.H) : { x0: 0, y0: Math.max(0, p.H * 0.2 - p.W / 2), t: p.W };
      $('#fr-carregando').hidden = true; desenhar();
    } catch (e) { $('#fr-carregando').textContent = 'Não consegui abrir: ' + e.message; }
  }

  // ---------- arrastar, rolar e zoom ----------
  const prev = $('#fr-previa'); let arraste = null;
  prev.onpointerdown = (e) => { if (!q) return; arraste = { x: e.clientX, y: e.clientY, x0: q.x0, y0: q.y0 }; prev.setPointerCapture(e.pointerId); };
  prev.onpointermove = (e) => {
    if (!arraste) return;
    const k = q.t / prev.clientWidth; q.x0 = arraste.x0 - (e.clientX - arraste.x) * k; q.y0 = arraste.y0 - (e.clientY - arraste.y) * k;
    mexeu = true; desenhar();
  };
  prev.onpointerup = prev.onpointercancel = () => { arraste = null; };
  const zoomEm = (novoT) => { const cx = q.x0 + q.t / 2, cy = q.y0 + q.t / 2; q.t = novoT; q.x0 = cx - q.t / 2; q.y0 = cy - q.t / 2; mexeu = true; desenhar(); };
  prev.onwheel = (e) => { if (!q) return; e.preventDefault(); zoomEm(q.t * (e.deltaY > 0 ? 1.08 : 1 / 1.08)); };
  $('#fr-zoom').oninput = (e) => { if (q) zoomEm(Math.min(pag.W, pag.H) * (1 - 0.7 * Number(e.target.value) / 100)); };
  $('#fr-mapa').onclick = (e) => {
    if (!q) return; const r = $('#fr-mapa-c').getBoundingClientRect(); const k = pag.W / r.width;
    q.x0 = (e.clientX - r.left) * k - q.t / 2; q.y0 = (e.clientY - r.top) * k - q.t / 2; mexeu = true; desenhar();
  };
  $('.fr-pags').ontoggle = (e) => { if (e.target.open) $$('.capa-cap-pag img[data-src]').forEach((im) => { im.src = im.dataset.src; im.removeAttribute('data-src'); }); };
  $$('.capa-cap-pag').forEach((b) => (b.onclick = () => { rosto = false; mexeu = true; $$('.fr-rosto').forEach((x) => x.classList.remove('sel')); mostrar(c.paginas[b.dataset.i], null); }));
  window.addEventListener('resize', desenhar);

  // ---------- achar rostos (vários trabalhadores ao mesmo tempo) ----------
  const achados = [];
  let workers = [], parado = false;
  const filtro = { f: 'todos' };
  function aplicarFiltro() {
    $$('.fr-rosto').forEach((b) => { const it = achados[b.dataset.k]; b.hidden = filtro.f === 'fofos' ? it.fofura < 0.5 : filtro.f === 'close' ? it.zoom > 0.55 : false; });
  }
  $$('#fr-filtros button').forEach((b) => (b.onclick = () => { filtro.f = b.dataset.f; $$('#fr-filtros button').forEach((x) => x.classList.toggle('sel', x === b)); aplicarFiltro(); }));
  function usar(k) {
    const it = achados[k]; rosto = true;
    $$('.fr-rosto').forEach((x) => x.classList.toggle('sel', Number(x.dataset.k) === k));
    mostrar(it.url, it);
  }
  function cartao(it, k) {
    const b = document.createElement('button'); b.type = 'button'; b.className = 'fr-rosto'; b.dataset.k = k;
    const obj = URL.createObjectURL(it.mini); objetos.push(obj);
    const conf = it.chance >= 0.8 ? 'alta' : it.chance >= 0.5 ? 'media' : 'baixa';
    b.title = `Página ${it.pagina} · nota ${it.nota.toFixed(1)} · ${Math.round(it.chance * 100)}% de certeza de ser rosto${it.fofura >= 0.5 ? ' · expressão fofa' : ''}`;
    b.innerHTML = `<img src="${obj}" alt=""/><span class="fr-pag">pág. ${it.pagina}</span>${it.fofura >= 0.5 ? '<span class="fr-fofo">💗</span>' : ''}<i class="fr-conf ${conf}"></i>`;
    b.onclick = () => { mexeu = true; usar(k); };
    // entra na posição certa (melhor nota primeiro)
    const lista = $('#fr-rostos'); const depois = [...lista.children].find((x) => achados[x.dataset.k].nota < it.nota);
    lista.insertBefore(b, depois || null);
    lista.firstElementChild?.classList.add('fr-melhor'); [...lista.children].slice(1).forEach((x) => x.classList.remove('fr-melhor'));
  }
  function pararTudo() { parado = true; workers.forEach((w) => w.terminate()); workers = []; }
  $('#fr-parar').onclick = () => { pararTudo(); $('#fr-status').textContent = `Parado. ${achados.length} rosto(s) achado(s).`; $('#fr-parar').hidden = true; $('#fr-prog').hidden = true; $('#fr-achar').disabled = false; };
  $('#fr-achar').onclick = async () => {
    const b = $('#fr-achar'); b.disabled = true; parado = false; $('#fr-parar').hidden = false; $('#fr-prog').hidden = false; $('#fr-filtros').hidden = false;
    achados.length = 0; $('#fr-rostos').innerHTML = '';
    const ordem = Rostos.ordemPaginas(c.paginas.length, Math.min(c.paginas.length, 120));
    const ver = (document.querySelector('script[src*="js/app.js"]')?.src.match(/v=(\d+)/) || [])[1] || '';
    const juntos = Math.min(4, Math.max(2, Math.floor((navigator.hardwareConcurrency || 4) / 2)));
    const { data: { session } } = await sb.auth.getSession();
    const auth = { token: session?.access_token, base: SUPABASE_URL, chave: SUPABASE_ANON_KEY };
    let prox = 0, feitas = 0, erros = 0;
    const status = () => {
      $('#fr-prog i').style.width = `${Math.round((feitas / ordem.length) * 100)}%`;
      $('#fr-status').textContent = `Procurando… ${feitas} de ${ordem.length} páginas · ${achados.length} rosto(s)${erros ? ` · ${erros} página(s) não abriram` : ''}`;
    };
    status();
    const um = (w) => new Promise((ok) => { w.onmessage = (e) => ok(e.data); w.onerror = (e) => ok({ ok: false, erro: e.message }); });
    await Promise.all(Array.from({ length: juntos }, async () => {
      const w = new Worker(`js/capas-worker.js?v=${ver}`); workers.push(w);
      while (!parado && aberto() && prox < ordem.length) {
        const i = ordem[prox++];
        const espera = um(w); w.postMessage({ tipo: 'rostos', url: c.paginas[i], auth, max: 6 });
        const r = await espera;
        if (parado || !aberto()) break;
        feitas++;
        if (r.ok) r.itens.forEach((it) => { const k = achados.push({ ...it, url: c.paginas[i], pagina: i + 1 }) - 1; cartao(achados[k], k); });
        else erros++;
        // primeiro rosto bom: já mostra (se a equipe ainda não escolheu nada)
        if (!mexeu && !atual?.manual && achados.length) usar(achados.reduce((m, x, k) => (x.nota > achados[m].nota ? k : m), 0));
        aplicarFiltro(); status();
      }
      w.terminate();
    }));
    if (!aberto()) return pararTudo();
    workers = []; b.disabled = false; $('#fr-parar').hidden = true; $('#fr-prog').hidden = true;
    if (!parado) $('#fr-status').textContent = achados.length
      ? `${achados.length} rosto(s) em ${feitas} páginas — o melhor retrato vem primeiro (⭐). Toque para usar.`
      : 'Nenhum rosto achado neste capítulo. Escolha a página na mão, logo abaixo.';
  };

  // ---------- salvar ----------
  const fechar = () => { pararTudo(); window.removeEventListener('resize', desenhar); objetos.forEach((o) => URL.revokeObjectURL(o)); fecharModal(); };
  $('#cancelar').onclick = fechar;
  $('#cc-salvar').onclick = async () => {
    if (!pag || !q) return toast('A página ainda está abrindo.');
    const b = $('#cc-salvar'); b.disabled = true; b.textContent = 'Salvando…';
    const m = paraApp();
    // miniatura leve do recorte escolhido (o app mostra ela na hora, sem baixar a página inteira)
    let mini_url = null;
    try {
      const bmp = await createImageBitmap(pag.img);
      try { mini_url = await CentralCapas.enviarMiniatura(c.id, await Rostos.miniaturaBlob(bmp, m)); } finally { bmp.close(); }
    } catch (_) { /* sem miniatura: o app usa a página */ }
    const { error } = await sb.from('capitulo_miniaturas').upsert({ capitulo_id: c.id, url: pag.url, ...m, rosto, manual: true, mini_url, criado_em: new Date().toISOString() });
    b.disabled = false; b.textContent = 'Salvar capa';
    if (erro(error)) return;
    if (typeof CentralCapas !== 'undefined') CentralCapas.avisarCapaSalva?.({ capitulo_id: c.id, numero: c.numero, url: pag.url, ...m, rosto, manual: true, mini_url });
    toast('Capa do capítulo salva 🌸'); fechar();
  };
  $('#cc-auto').onclick = async () => {
    const { error } = await sb.from('capitulo_miniaturas').delete().eq('capitulo_id', c.id);
    if (erro(error)) return;
    toast('Pronto! A capa volta a ser automática (a Central de Capas faz).'); fechar();
  };
  if (window.lucide) lucide.createIcons();
  await mostrar(url, atual || null);
  // sem capa ainda: já começa procurando
  if (!atual && aberto()) $('#fr-achar').click();
}

// "Capas com rosto" da obra: a Central de Capas faz todos os capítulos desta obra (versão nova do algoritmo)
function capasComRostoDaObra(o) {
  if (CentralCapas.st.rodando) return toast('A Central de Capas já está rodando — acompanhe no canto da tela.');
  CentralCapas.iniciar({ modo: 'obra', obra: o.id });
  toast(`Central de Capas: fazendo as capas de “${o.titulo}” ⚡`);
}

function verCapitulo(c) {
  $('#modal-box').innerHTML = `<h3>Capítulo ${c.numero}${c.titulo ? ' — ' + esc(c.titulo) : ''}</h3>
    <div class="leitor">${c.paginas.map((p) => `<img src="${esc(p)}" loading="lazy" decoding="async"/>`).join('') || '<p class="vazio">Sem páginas.</p>'}</div>
    <div class="modal-acoes"><button class="btn" id="cancelar">Fechar</button></div>`;
  $('#modal').classList.remove('hidden');
  $('#cancelar').onclick = fecharModal;
}

// ================= 3. USUÁRIOS =================
async function paginaUsuarios() {
  const vivo = navAtual();
  $('#pagina').innerHTML = `${cabecalho('Usuários', 'Contas criadas no app e no site. Novas contas entram pelo cadastro (Supabase Auth); aqui você define cargos e bane.', '<button class="btn" id="exp-us"><i data-lucide="download"></i> Exportar</button>', 'users')}
    <div class="resumo-us" id="resumo-us">${[['', 'Todos', 'users'], ['admin', 'Admins', 'crown'], ['moderador', 'Moderadores', 'shield'], ['leitor', 'Leitores', 'book-heart'], ['banido', 'Banidos', 'ban']]
      .map(([k, n, ic]) => `<button type="button" class="resumo-item r-${k || 'todos'}" data-rcargo="${k}"><i data-lucide="${ic}"></i><span><b id="r-${k || 'todos'}">…</b>${n}</span></button>`).join('')}</div>
    <div class="caixa"><div class="barra-topo">
      <div class="campo-ic"><i data-lucide="search"></i><input id="busca" placeholder="Buscar por nome ou e-mail…"/></div>
      <select id="f-cargo"><option value="">Todos os cargos</option><option value="admin">Admin</option><option value="moderador">Moderador</option><option value="leitor">Leitor</option></select>
    </div><div id="tab" class="tabela-wrap"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>`;
  // contagem por cargo (os cartões também filtram a lista)
  const contaCargo = (k) => {
    let q = sb.from('perfis').select('id', { count: 'exact', head: true });
    if (k === 'banido') q = q.eq('banido', true); else if (k) q = q.eq('cargo', k);
    return q.then((r) => r.count ?? 0);
  };
  Promise.all(['', 'admin', 'moderador', 'leitor', 'banido'].map(contaCargo)).then((ns) => {
    if (!vivo()) return;
    ['todos', 'admin', 'moderador', 'leitor', 'banido'].forEach((k, i) => { const el = $('#r-' + k); if (el) el.textContent = ns[i].toLocaleString('pt-BR'); });
  });
  let soBanidos = false;
  $$('[data-rcargo]').forEach((b) => (b.onclick = () => {
    const k = b.dataset.rcargo; soBanidos = k === 'banido';
    $('#f-cargo').value = soBanidos ? '' : k; limite = 100;
    $$('[data-rcargo]').forEach((x) => x.classList.toggle('ativo', x === b)); filtrar();
  }));
  // cor do avatar sempre igual para a mesma pessoa
  const CORES_AV = ['#ff9ad5,#c08cff', '#9fd6ff,#a98bff', '#ffc49a,#ff8fb8', '#8ff0cf,#5fb8ff', '#ffd36b,#ff9a7a', '#d8b4ff,#ff9ad5'];
  const corAv = (id) => CORES_AV[[...String(id)].reduce((t, c) => t + c.charCodeAt(0), 0) % CORES_AV.length];
  let tm, limite = 100;
  const filtrar = async () => {
    let q = sb.from('perfis').select('*', { count: 'exact' }).order('created_at', { ascending: false }).limit(limite);
    // vírgula, parênteses e aspas quebram o filtro "or" do Supabase
    const b = $('#busca').value.trim().replace(/[,()"\\%*]/g, ' ').trim(), c = $('#f-cargo').value;
    if (b) q = q.or(`nome.ilike.%${b}%,email.ilike.%${b}%`);
    if (c) q = q.eq('cargo', c);
    if (soBanidos) q = q.eq('banido', true);
    const { data: us, count, error } = await q;
    if (!vivo()) return;
    if (error) return ($('#tab').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    const mais = count > us.length ? `<div class="rodape-tab"><span>Mostrando ${us.length} de ${count.toLocaleString('pt-BR')}</span>
      <button class="btn" id="mais-usuarios">Carregar mais</button></div>` : '';
    $('#tab').innerHTML = us.length ? `<table class="tab-us"><thead><tr><th>Usuário</th><th>Cargo</th><th>Desde</th><th>Situação</th><th></th></tr></thead><tbody>
      ${us.map((u) => `<tr class="${u.banido ? 'linha-banida' : ''}"><td><div class="pessoa"><div class="avatar pq" data-foto="${u.id}" style="background:linear-gradient(135deg,${corAv(u.id)})">${esc((u.nome || u.email || '?')[0].toUpperCase())}</div>
          <div><b class="link-ficha" data-ficha="${u.id}">${esc(u.nome || '—')}</b><small>${esc(u.email || '')}</small></div></div></td>
        <td><select class="sel-cargo cargo-${esc(u.cargo)}" data-cargo="${u.id}" ${u.id === usuarioAtual.id ? 'disabled' : ''}>${[['leitor', '📖 Leitor'], ['moderador', '🛡️ Moderador'], ['admin', '👑 Admin']].map(([c2, n2]) => `<option value="${c2}" ${c2 === u.cargo ? 'selected' : ''}>${n2}</option>`).join('')}</select></td>
        <td class="nowrap">${data(u.created_at)}</td><td>${u.banido ? '<span class="tag vermelha">Banido</span>' : '<span class="tag verde">Ativo</span>'}</td>
        <td class="nowrap"><button class="btn" data-ficha="${u.id}"><i data-lucide="id-card"></i> Ficha</button> <button class="btn" data-nome="${u.id}">Renomear</button>
        ${u.id === usuarioAtual.id ? '' : `<button class="btn ${u.banido ? '' : 'btn-perigo'}" data-ban="${u.id}">${u.banido ? 'Desbanir' : 'Banir'}</button>`}</td></tr>`).join('')}
      </tbody></table>${mais}` : '<p class="vazio">Nenhum usuário encontrado.</p>';
    const acha = (id) => us.find((u) => u.id === id);
    $('#mais-usuarios')?.addEventListener('click', () => { limite += 100; filtrar(); });
    $$('[data-ficha]').forEach((b2) => (b2.onclick = () => abrirFicha(b2.dataset.ficha, filtrar)));
    $$('[data-cargo]').forEach((s) => (s.onchange = async () => {
      const u = acha(s.dataset.cargo), antes = u.cargo;
      if (s.value === 'admin' && !confirm(`Tornar ${u.nome || u.email} ADMINISTRADOR? Admins podem apagar obras, mexer em gemas e mudar cargos.`)) { s.value = antes; return; }
      if (erro((await sb.from('perfis').update({ cargo: s.value }).eq('id', u.id)).error)) { s.value = antes; return; }
      u.cargo = s.value; s.className = 'sel-cargo cargo-' + s.value; toast('Cargo atualizado!');
    }));
    $$('[data-ban]').forEach((b2) => (b2.onclick = async () => {
      const u = acha(b2.dataset.ban);
      if (!confirm(u.banido ? 'Desbanir este usuário?' : 'Banir este usuário?')) return;
      if (!erro((await sb.from('perfis').update({ banido: !u.banido }).eq('id', u.id)).error)) { toast('Feito!'); filtrar(); }
    }));
    $$('[data-nome]').forEach((b2) => (b2.onclick = () => {
      const u = acha(b2.dataset.nome);
      formulario({ titulo: 'Renomear usuário', valores: u, campos: [{ k: 'nome', l: 'Nome', req: true }],
        aoSalvar: async (d) => { if (erro((await sb.from('perfis').update(d).eq('id', u.id)).error)) return false; filtrar(); } });
    }));
  };
  $('#exp-us').onclick = () => exportarTudo('perfis', 'nome, email, cargo, banido, created_at', 'usuarios-motiscan', (q) => q.order('created_at'));
  $('#busca').oninput = () => { clearTimeout(tm); tm = setTimeout(() => { limite = 100; filtrar(); }, 400); };
  $('#f-cargo').onchange = () => { limite = 100; soBanidos = false; $$('[data-rcargo]').forEach((x) => x.classList.toggle('ativo', x.dataset.rcargo === $('#f-cargo').value)); filtrar(); };
  filtrar();
}

// ================= 4. CATEGORIAS =================
function formCategoria(c = null) {
  formulario({
    titulo: c ? 'Renomear categoria' : 'Nova categoria', valores: c || {}, campos: [{ k: 'nome', l: 'Nome', req: true }],
    aoSalvar: async (d) => {
      const { error } = c ? await sb.from('categorias').update(d).eq('id', c.id) : await sb.from('categorias').insert(d);
      if (erro(error)) return false;
      await carregarCategorias();
      location.hash === '#categorias' ? recarregar() : (location.hash = 'categorias');
    },
  });
}
async function paginaCategorias() {
  $('#pagina').innerHTML = `${cabecalho('Categorias', 'Gêneros usados para organizar as obras.', '<button class="btn btn-primario" id="nova">+ Nova categoria</button>', 'tag')}
    <div class="caixa"><div id="cats" class="chips"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>`;
  $('#nova').onclick = () => formCategoria();
  await carregarCategorias();
  const vivo = navAtual();
  const { data: obras } = await sb.from('obras').select('categoria_ids');
  if (!vivo()) return;
  const conta = {}; (obras || []).forEach((o) => (o.categoria_ids || []).forEach((id) => (conta[id] = (conta[id] || 0) + 1)));
  $('#cats').innerHTML = categorias.length ? categorias.map((c) => `<div class="chip"><span><i data-lucide="tag"></i> <b>${esc(c.nome)}</b> <small>${conta[c.id] || 0} obras</small></span>
      <span><button class="btn" data-ed="${c.id}"><i data-lucide="pencil"></i></button><button class="btn btn-perigo" data-del="${c.id}"><i data-lucide="trash-2"></i></button></span></div>`).join('')
    : '<p class="vazio">Nenhuma categoria ainda 🌸</p>';
  $$('[data-ed]').forEach((b) => (b.onclick = () => formCategoria(categorias.find((c) => c.id == b.dataset.ed))));
  $$('[data-del]').forEach((b) => (b.onclick = () => excluir('categorias', 'id', b.dataset.del, async () => { await carregarCategorias(); recarregar(); })));
}

// ================= 5. ANÚNCIOS =================
const POSICOES = [
  ['topo', 'App · faixas no Início'], ['lateral', 'App · carrossel em Destaques'],
  ['leitor', 'App · fim do capítulo (leitor)'], ['popup', 'App · pop-up ao abrir (1x por dia)'],
];
async function formAnuncio(a = null) {
  // obra que o anúncio abre no app (vira o link #obra/ID)
  const { data: obras } = await sb.from('obras').select('id, titulo, capa_url, tipo').order('titulo').limit(2000);
  const obraAtual = (a?.link || '').match(/^#obra\/(\d+)/)?.[1] || '';
  formulario({
    titulo: a ? 'Editar anúncio' : 'Novo anúncio', valores: { prioridade: '3', limite_dia: 3, ...(a || {}), prioridade: String(a?.prioridade ?? 3), obra: obraAtual, link: obraAtual ? '' : a?.link }, pasta: 'anuncios',
    campos: [
      { k: 'obra', l: 'Obra que o anúncio abre no app', t: 'select', op: [['', '— Nenhuma (usar o link abaixo) —'], ...(obras || []).map((o) => [String(o.id), `${o.titulo} (${(o.tipo || '').toUpperCase()})`])] },
      { k: 'titulo', l: 'Título (vazio usa o nome da obra)' },
      { k: 'link', l: 'Ou link de site (só quando não escolher obra)' },
      { k: 'imagem_url', l: 'Imagem / banner (vazio usa a capa da obra)', t: 'imagem' },
      { k: 'posicao', l: 'Onde aparece', t: 'select', op: POSICOES }, { k: 'ativo', l: 'Ativo', t: 'bool' },
      { k: 'prioridade', l: 'Prioridade (o algoritmo mostra mais os de prioridade alta)', t: 'select', op: [['1', '1 — baixa'], ['2', '2'], ['3', '3 — normal'], ['4', '4'], ['5', '5 — máxima']] },
      { k: 'limite_dia', l: 'Máximo de vezes por dia para a mesma pessoa', t: 'numero' },
      { k: 'inicio', l: 'Começa em (opcional)', t: 'datahora' }, { k: 'fim', l: 'Termina em (opcional)', t: 'datahora' },
      { t: 'nota', l: `<b>Como fica no app:</b><br>• <b>Faixas</b> (Início, Destaques e fim do capítulo): faixa colorida com o título em letras grandes e a imagem pequena à direita.<br>
        • <b>Pop-up</b>: imagem em pé (proporção 4:5) com o título por cima e o botão <i>LER AGORA</i>, que abre a obra escolhida.<br>
        • Escolhendo uma obra, tocar no anúncio abre a página dela dentro do app.` },
    ],
    aoSalvar: async (d) => {
      const o = (obras || []).find((x) => String(x.id) === d.obra);
      if (o) {
        d.link = `#obra/${o.id}`;
        if (!d.titulo) d.titulo = o.titulo;
        if (!d.imagem_url) d.imagem_url = o.capa_url;
      }
      delete d.obra;
      d.prioridade = Number(d.prioridade) || 3;
      d.limite_dia = Math.max(1, Math.min(50, Math.round(Number(d.limite_dia) || (d.posicao === 'popup' ? 1 : 3))));
      if (d.inicio && d.fim && d.fim <= d.inicio) { toast('O fim precisa ser depois do começo.'); return false; }
      if (!d.titulo) { toast('Escolha uma obra ou escreva um título.'); return false; }
      const { error } = a ? await sb.from('anuncios').update(d).eq('id', a.id) : await sb.from('anuncios').insert(d);
      if (erro(error)) return false;
      location.hash === '#anuncios' ? recarregar() : (location.hash = 'anuncios');
    },
  });
}
async function paginaAnuncios() {
  $('#pagina').innerHTML = `${cabecalho('Anúncios', 'Faixas e pop-ups do app. O algoritmo escolhe o que mostrar para cada pessoa: prioridade, taxa de cliques, gosto da leitora e cansaço (não repete demais).', '<button class="btn btn-primario" id="novo">+ Novo anúncio</button>', 'megaphone')}
    <div id="ans" class="grade-anuncios"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div>`;
  $('#novo').onclick = () => formAnuncio();
  const vivo = navAtual();
  const [{ data: ans }, { data: nums }] = await Promise.all([
    sb.from('anuncios').select('*').order('created_at', { ascending: false }),
    sb.rpc('anuncios_numeros', { p_dias: 30 }),
  ]);
  const agora = new Date();
  const situacao = (a) => (a.fim && new Date(a.fim) < agora ? '⌛ terminou' : a.inicio && new Date(a.inicio) > agora ? `⏰ começa ${dataHora(a.inicio)}` : '');
  const idsObra = [...new Set((ans || []).map((x) => (x.link || '').match(/^#obra\/(\d+)/)?.[1]).filter(Boolean))];
  const { data: obrasAn } = idsObra.length ? await sb.from('obras').select('id, titulo').in('id', idsObra) : { data: [] };
  if (!vivo()) return;
  const nomeObra = (l) => { const id = (l || '').match(/^#obra\/(\d+)/)?.[1]; return id ? (obrasAn || []).find((o) => String(o.id) === id)?.titulo || `obra ${id}` : null; };
  $('#ans').innerHTML = ans?.length ? ans.map((a) => `<div class="caixa anuncio ${a.ativo ? '' : 'off'}">
      ${a.imagem_url ? `<img src="${esc(a.imagem_url)}"/>` : '<div class="sem-img"><i data-lucide="megaphone"></i></div>'}
      <b>${esc(a.titulo)}</b>${(() => {
        const n = (nums || {})[a.id] || { vistas: 0, cliques: 0, pessoas: 0 };
        const ctr = n.vistas ? ((n.cliques / n.vistas) * 100).toFixed(1).replace('.', ',') : '0';
        return `<div class="an-nums"><span title="Vezes que apareceu (30 dias)">👁️ ${n.vistas}</span><span title="Toques">👆 ${n.cliques}</span><span title="Taxa de cliques">📈 ${ctr}%</span><span title="Prioridade">⭐ ${a.prioridade ?? 3}</span>${situacao(a) ? `<span>${situacao(a)}</span>` : ''}</div>`;
      })()}<small>${esc(POSICOES.find((p) => p[0] === a.posicao)?.[1] || a.posicao)} · ${nomeObra(a.link) ? `abre <a href="${esc(a.link)}">📖 ${esc(nomeObra(a.link))}</a>` : a.link ? `<a href="${esc(a.link)}" target="_blank" rel="noopener">link</a>` : 'sem link'}</small>
      <div class="mini"><label class="chave-rot"><span class="chave"><input type="checkbox" data-on="${a.id}" ${a.ativo ? 'checked' : ''}/><span></span></span> ${a.ativo ? 'Ativo' : 'Desligado'}</label>
      <span><button class="btn" data-ed="${a.id}">Editar</button><button class="btn btn-perigo" data-del="${a.id}"><i data-lucide="trash-2"></i></button></span></div></div>`).join('')
    : '<div class="caixa"><p class="vazio">Nenhum anúncio ainda 🌸</p></div>';
  $$('[data-on]').forEach((c) => (c.onchange = async () => {
    if (!erro((await sb.from('anuncios').update({ ativo: c.checked }).eq('id', c.dataset.on)).error)) { toast(c.checked ? 'Ativado' : 'Desativado'); recarregar(); }
  }));
  $$('[data-ed]').forEach((b) => (b.onclick = () => formAnuncio(ans.find((a) => a.id == b.dataset.ed))));
  $$('[data-del]').forEach((b) => (b.onclick = () => excluir('anuncios', 'id', b.dataset.del, recarregar)));
}

// ================= 6. ADS UNITY =================
const TIPOS_AD = [['banner', 'Banner'], ['interstitial', 'Intersticial'], ['rewarded', 'Recompensado']];
async function paginaAds() {
  $('#pagina').innerHTML = `${cabecalho('Ads Unity', 'Game IDs e placements do Unity Ads. O app nativo ainda não mostra Unity Ads — fica guardado para quando entrar.', '<button class="btn btn-primario" id="novo">+ Novo placement</button>', 'box')}
    <div class="caixa"><div id="tab" class="tabela-wrap"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div></div>`;
  const form = (a = null) => formulario({
    titulo: a ? 'Editar placement' : 'Novo placement', valores: a || {},
    campos: [
      { k: 'game_id', l: 'Game ID', req: true }, { k: 'placement_id', l: 'Placement ID', req: true },
      { k: 'tipo', l: 'Tipo', t: 'select', op: TIPOS_AD }, { k: 'ativo', l: 'Ativo', t: 'bool' },
      { k: 'modo_teste', l: 'Modo de teste', t: 'bool', padrao: false },
    ],
    aoSalvar: async (d) => {
      const { error } = a ? await sb.from('ads_unity').update(d).eq('id', a.id) : await sb.from('ads_unity').insert(d);
      if (erro(error)) return false; recarregar();
    },
  });
  $('#novo').onclick = () => form();
  const vivo = navAtual();
  const { data: ads } = await sb.from('ads_unity').select('*').order('created_at', { ascending: false });
  if (!vivo()) return;
  $('#tab').innerHTML = ads?.length ? `<table><thead><tr><th>Game ID</th><th>Placement</th><th>Tipo</th><th>Ativo</th><th>Teste</th><th></th></tr></thead><tbody>
    ${ads.map((a) => `<tr><td><code>${esc(a.game_id)}</code></td><td><code>${esc(a.placement_id)}</code></td>
      <td><span class="tag">${TIPOS_AD.find((t) => t[0] === a.tipo)?.[1]}</span></td>
      <td><label class="chave"><input type="checkbox" class="sw" data-campo="ativo" data-id="${a.id}" ${a.ativo ? 'checked' : ''}/><span></span></label></td>
      <td><label class="chave"><input type="checkbox" class="sw" data-campo="modo_teste" data-id="${a.id}" ${a.modo_teste ? 'checked' : ''}/><span></span></label></td>
      <td class="nowrap"><button class="btn" data-ed="${a.id}">Editar</button><button class="btn btn-perigo" data-del="${a.id}"><i data-lucide="trash-2"></i></button></td></tr>`).join('')}
    </tbody></table>` : '<p class="vazio">Nenhum placement cadastrado 🎮</p>';
  $$('.sw').forEach((c) => (c.onchange = async () => {
    if (!erro((await sb.from('ads_unity').update({ [c.dataset.campo]: c.checked }).eq('id', c.dataset.id)).error)) toast('Atualizado!');
  }));
  $$('[data-ed]').forEach((b) => (b.onclick = () => form(ads.find((a) => a.id == b.dataset.ed))));
  $$('[data-del]').forEach((b) => (b.onclick = () => excluir('ads_unity', 'id', b.dataset.del, recarregar)));
}

// ================= 7. MODERADO =================
const TIPOS_MOD = {
  obra: ['Obra', 'book-open'], capitulo: ['Capítulo', 'layers'], capa: ['Capa', 'image'],
  edicao: ['Edição', 'pencil'], denuncia: ['Denúncia', 'flag'], comentario: ['Comentário', 'message-circle'],
};
const STATUS_MOD = { pendente: ['Pendente', 'clock', 'laranja'], aprovado: ['Aprovado', 'circle-check', 'verde'], rejeitado: ['Rejeitado', 'circle-x', 'vermelho'] };
const dataHora = (d) => (d ? new Date(d).toLocaleString('pt-BR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' }).replace(',', '') : '—');

async function paginaModerado() {
  let aba = 'fila', pagina = 1;
  $('#pagina').innerHTML = `${cabecalho('Moderado', 'Revise e gerencie conteúdos que aguardam moderação.', '', 'shield-check')}
    <div class="stats stats-mod">
      <div class="stat"><div class="bola" style="background:rgba(178,108,240,.3);color:#d3a6ff"><i data-lucide="layers"></i></div><div><div class="rot">Pendentes</div><div class="num" id="m-pend">…</div></div></div>
      <div class="stat stat-verde"><div class="bola" style="background:rgba(40,190,110,.25);color:#4ee08b"><i data-lucide="circle-check"></i></div><div><div class="rot">Aprovados</div><div class="num" id="m-apr">…</div></div></div>
      <div class="stat stat-verm"><div class="bola" style="background:rgba(255,70,100,.25);color:#ff6f8f"><i data-lucide="circle-x"></i></div><div><div class="rot">Rejeitados</div><div class="num" id="m-rej">…</div></div></div>
      <div class="stat stat-lar"><div class="bola" style="background:rgba(255,150,40,.25);color:#ffb14d"><i data-lucide="flag"></i></div><div><div class="rot">Denúncias</div><div class="num" id="m-den">…</div></div></div>
    </div>
    <div class="abas-mod">
      <button class="aba-mod ativa" data-aba="fila"><i data-lucide="layers"></i> Fila de Moderação</button>
      <button class="aba-mod" data-aba="denuncias"><i data-lucide="flag"></i> Denúncias</button>
      <button class="aba-mod" data-aba="historico"><i data-lucide="history"></i> Histórico</button>
    </div>
    <div class="filtros filtros-mod">
      <div class="campo-ic"><i data-lucide="search"></i><input id="m-busca" placeholder="Buscar por título, usuário ou ID…"/></div>
      <button class="btn btn-rosa" id="m-atualizar"><i data-lucide="refresh-cw"></i> Atualizar</button>
      <div class="campo-ic"><i data-lucide="layers"></i><select id="m-tipo"><option value="">Todos os tipos</option>${Object.entries(TIPOS_MOD).filter(([k]) => k !== 'denuncia').map(([k, v]) => `<option value="${k}">${v[0]}</option>`).join('')}</select></div>
      <div class="campo-ic"><i data-lucide="clock"></i><select id="m-ordem"><option value="desc">Mais recentes</option><option value="asc">Mais antigos</option></select></div>
    </div>
    <div class="caixa tabela-obras">
      <div class="lote hidden" id="m-lote"><span id="m-lote-n"></span>
        <button class="btn btn-aprovar" data-lote="aprovar"><i data-lucide="check"></i> Aprovar</button>
        <button class="btn btn-perigo" data-lote="rejeitar"><i data-lucide="x"></i> Rejeitar</button></div>
      <div class="tabela-wrap" id="m-tab"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div>
      <div class="rodape-tab"><span id="m-mostrando"></span><div class="paginacao" id="m-pag"></div></div>
    </div>`;

  const contar = async () => {
    const c = (st, den) => { let q = sb.from('moderacao').select('id', { count: 'exact', head: true }).eq('status', st); return (den ? q.eq('tipo', 'denuncia') : q.neq('tipo', 'denuncia')).then((r) => r.count ?? 0); };
    const [p, a, r, d] = await Promise.all([c('pendente'), c('aprovado'), c('rejeitado'), c('pendente', true)]);
    if (!$('#m-pend')) return;
    $('#m-pend').textContent = p.toLocaleString('pt-BR'); $('#m-apr').textContent = a.toLocaleString('pt-BR');
    $('#m-rej').textContent = r.toLocaleString('pt-BR'); $('#m-den').textContent = d.toLocaleString('pt-BR');
  };

  const selecionados = () => [...$$('[data-msel]:checked')].map((c) => Number(c.dataset.msel));
  const atualizarLote = () => { const n = selecionados().length; $('#m-lote').classList.toggle('hidden', !n); $('#m-lote-n').textContent = `${n} selecionado(s)`; };

  async function decidir(ids, acao) {
    if (!ids.length) return;
    if (acao === 'rejeitar' && !confirm(`Rejeitar ${ids.length} item(ns)?`)) return;
    const { data: n, error } = await sb.rpc('moderar', { ids, acao });
    if (erro(error)) return;
    toast(`${n} item(ns) ${acao === 'aprovar' ? 'aprovado(s)' : 'rejeitado(s)'} 🌸`);
    carregar(); contar(); atualizarSino();
  }
  $$('[data-lote]').forEach((b) => (b.onclick = () => decidir(selecionados(), b.dataset.lote)));

  async function carregar() {
    const de = (pagina - 1) * POR_PAGINA;
    let q = sb.from('moderacao')
      .select('id, tipo, titulo, subtitulo, conteudo, autor, status, created_at, decidido_em, obra_id, capitulo_id, dados, antes, obras(titulo, capa_url), enviado:perfis!moderacao_enviado_por_fkey(nome, email)', { count: 'exact' })
      .order('created_at', { ascending: $('#m-ordem').value === 'asc' }).range(de, de + POR_PAGINA - 1);
    if (aba === 'fila') q = q.eq('status', 'pendente').neq('tipo', 'denuncia');
    if (aba === 'denuncias') q = q.eq('tipo', 'denuncia');
    if (aba === 'historico') q = q.neq('status', 'pendente');
    const tipo = $('#m-tipo').value; if (tipo && aba !== 'denuncias') q = q.eq('tipo', tipo);
    const b = $('#m-busca').value.trim().replace(/[,()]/g, ' ');
    if (b) q = /^\d+$/.test(b) ? q.eq('id', Number(b)) : q.or(`titulo.ilike.%${b}%,subtitulo.ilike.%${b}%,autor.ilike.%${b}%,conteudo.ilike.%${b}%`);
    const { data: itens, count, error } = await q;
    if (error) return ($('#m-tab').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    const pend = aba !== 'historico';
    $('#m-tab').innerHTML = itens.length ? `<table class="tab-obras tab-mod"><thead><tr>
        ${pend ? '<th class="col-sel"><input type="checkbox" id="m-todos"/></th>' : ''}<th>Conteúdo</th><th>Tipo</th><th>Enviado por</th><th>Data</th><th>Status</th><th class="col-acoes">Ações</th></tr></thead><tbody>
      ${itens.map((m) => {
        const [tn, tic] = TIPOS_MOD[m.tipo] || [m.tipo, 'circle'];
        const [sn, sic, scor] = STATUS_MOD[m.status] || STATUS_MOD.pendente;
        const quem = m.enviado?.nome || m.enviado?.email || m.autor || 'anônimo';
        const capa = m.tipo === 'capa' && m.dados?.capa_url ? m.dados.capa_url : m.obras?.capa_url;
        return `<tr>${pend ? `<td class="col-sel">${m.status === 'pendente' ? `<input type="checkbox" data-msel="${m.id}"/>` : ''}</td>` : ''}
          <td class="m-cont"><div class="conteudo-mod"><img class="capa-mini" src="${esc(capa || 'assets/moti.webp')}" loading="lazy" decoding="async"/>
            <div><b>${esc(m.titulo || m.obras?.titulo || curto(m.conteudo, 40) || 'Sem título')}</b><small>${esc(m.subtitulo || curto(m.conteudo, 60))}</small></div></div></td>
          <td class="m-tipo"><span class="pilula-tipo"><i data-lucide="${tic}"></i> ${tn}</span></td>
          <td class="m-quem"><div class="pessoa"><div class="avatar pq">${esc(quem[0].toUpperCase())}</div><span>${esc(quem)}</span></div></td>
          <td class="nowrap m-data">${dataHora(m.created_at)}</td>
          <td class="m-status"><span class="status-mod ${scor}"><i data-lucide="${sic}"></i> ${sn}</span></td>
          <td class="col-acoes nowrap">
            ${m.status === 'pendente' ? `<button class="btn-ic ok" data-apr="${m.id}" title="Aprovar"><i data-lucide="check"></i></button>
            <button class="btn-ic perigo" data-rej="${m.id}" title="Rejeitar"><i data-lucide="x"></i></button>` : ''}
            <button class="btn-ic ver" data-mver="${m.id}" title="Ver"><i data-lucide="eye"></i></button></td></tr>`;
      }).join('')}</tbody></table>`
      : `<p class="vazio">${aba === 'fila' ? 'Nada aguardando moderação ✨' : aba === 'denuncias' ? 'Nenhuma denúncia 🌸' : 'Nada no histórico ainda.'}</p>`;
    $('#m-mostrando').textContent = count ? `Mostrando ${de + 1} – ${de + itens.length} de ${count.toLocaleString('pt-BR')} itens` : '';
    paginacaoMod(Math.ceil((count || 0) / POR_PAGINA));
    $('#m-todos')?.addEventListener('change', (e) => { $$('[data-msel]').forEach((c) => (c.checked = e.target.checked)); atualizarLote(); });
    $$('[data-msel]').forEach((c) => (c.onchange = atualizarLote));
    $$('[data-apr]').forEach((b2) => (b2.onclick = () => decidir([Number(b2.dataset.apr)], 'aprovar')));
    $$('[data-rej]').forEach((b2) => (b2.onclick = () => decidir([Number(b2.dataset.rej)], 'rejeitar')));
    $$('[data-mver]').forEach((b2) => (b2.onclick = () => verModeracao(itens.find((m) => m.id == b2.dataset.mver), decidir)));
    atualizarLote();
  }
  function paginacaoMod(total) {
    if (total <= 1) return ($('#m-pag').innerHTML = '');
    const nums = [...new Set([1, 2, 3, pagina - 1, pagina, pagina + 1, total])].filter((n) => n >= 1 && n <= total).sort((a, b) => a - b);
    let html = `<button class="pg" data-mpg="${pagina - 1}" ${pagina === 1 ? 'disabled' : ''}><i data-lucide="chevron-left"></i></button>`;
    nums.forEach((n, i) => { if (i && n - nums[i - 1] > 1) html += '<span class="pg-reti">…</span>'; html += `<button class="pg ${n === pagina ? 'atual' : ''}" data-mpg="${n}">${n}</button>`; });
    html += `<button class="pg" data-mpg="${pagina + 1}" ${pagina === total ? 'disabled' : ''}><i data-lucide="chevron-right"></i></button>`;
    $('#m-pag').innerHTML = html;
    $$('[data-mpg]').forEach((b) => (b.onclick = () => { pagina = Number(b.dataset.mpg); carregar(); }));
  }

  $$('.aba-mod').forEach((b) => (b.onclick = () => {
    aba = b.dataset.aba; pagina = 1;
    $$('.aba-mod').forEach((x) => x.classList.toggle('ativa', x === b));
    $('#m-tipo').closest('.campo-ic').classList.toggle('hidden', aba === 'denuncias');
    carregar();
  }));
  let tm;
  $('#m-busca').oninput = () => { clearTimeout(tm); tm = setTimeout(() => { pagina = 1; carregar(); }, 400); };
  $('#m-tipo').onchange = $('#m-ordem').onchange = () => { pagina = 1; carregar(); };
  $('#m-atualizar').onclick = () => { carregar(); contar(); };
  contar(); carregar();
}

// ---------- Ver um item da fila ----------
// nomes que a equipe entende, no lugar dos nomes das colunas do banco
const NOMES_CAMPOS = {
  titulo: 'Título', titulo_original: 'Título alternativo', descricao: 'Sinopse', capa_url: 'Capa', banner_url: 'Banner',
  autor: 'Autor', artista: 'Artista', tipo: 'Tipo', status: 'Situação', classificacao: 'Classificação', publicacao: 'Publicação',
  categoria_ids: 'Categorias', categoria_id: 'Categoria principal', generos: 'Gêneros', publico: 'Tipo', destaque: 'Destaque',
  comentarios: 'Comentários', ano: 'Ano', nota: 'Nota', slug: 'Endereço (slug)', numero: 'Número', paginas: 'Páginas',
  publicado: 'Publicado', preco: 'Preço (gemas)', miniatura: 'Miniatura',
};
async function verModeracao(m, decidir) {
  const [tn] = TIPOS_MOD[m.tipo] || [m.tipo];
  const quem = m.enviado?.nome || m.enviado?.email || m.autor || 'anônimo';
  let corpo = '';
  if (m.tipo === 'capitulo' && m.capitulo_id) {
    const { data: c0 } = await sb.from('capitulos').select('numero, titulo').eq('id', m.capitulo_id).maybeSingle();
    const { data: pags } = c0 ? await sb.rpc('capitulo_paginas', { p_cap: m.capitulo_id }) : { data: null };
    const c = c0 ? { ...c0, paginas: pags || [] } : null;
    corpo = c ? `<p class="desc">${c.paginas.length} páginas</p><div class="leitor">${c.paginas.map((p) => `<img src="${esc(p)}" loading="lazy"/>`).join('')}</div>` : '<p class="vazio">Capítulo não encontrado.</p>';
  } else if (m.tipo === 'obra' && m.obra_id) {
    const { data: o } = await sb.from('obras').select('titulo, titulo_original, descricao, capa_url, autor, publico').eq('id', m.obra_id).maybeSingle();
    corpo = o ? `<div class="mod-obra"><img src="${esc(o.capa_url || 'assets/moti.webp')}"/><div><b>${esc(o.titulo)}</b><small>${esc(o.titulo_original || '')}</small>
      <small>${o.publico === 'yaoi' ? '💙 Yaoi' : '🌸 Shoujo'} · ${esc(o.autor || 'autor desconhecido')}</small><p>${curto(o.descricao, 400)}</p>
      <a class="btn" href="#obra/${m.obra_id}"><i data-lucide="square-pen"></i> Abrir obra</a></div></div>` : '<p class="vazio">Obra não encontrada.</p>';
  } else if (m.dados) {
    const img = (v) => (typeof v === 'string' && /^https?:\/\/.*\.(jpe?g|png|webp|gif|avif)/i.test(v) ? `<img src="${esc(v)}"/>` : '');
    const txt = (v) => (Array.isArray(v) ? `${v.length} itens` : v === null || v === undefined ? '—' : esc(typeof v === 'object' ? JSON.stringify(v) : String(v)));
    corpo = `<table class="dif"><thead><tr><th>Campo</th><th>Antes</th><th>Depois</th></tr></thead><tbody>
      ${Object.keys(m.dados).map((k) => `<tr><td><b>${esc(NOMES_CAMPOS[k] || k)}</b></td><td>${img(m.antes?.[k]) || txt(m.antes?.[k])}</td><td>${img(m.dados[k]) || txt(m.dados[k])}</td></tr>`).join('')}</tbody></table>`;
  } else corpo = `<p>${esc(m.conteudo || 'Sem conteúdo.')}</p>`;

  $('#modal-box').classList.add('largo', 'modal-cap');
  $('#modal-box').innerHTML = `<button type="button" class="fechar-x" id="cancelar" aria-label="Fechar"><i data-lucide="x"></i></button>
    <h3>${tn}: ${esc(m.titulo || m.obras?.titulo || '')}</h3>
    <p class="desc" style="margin:-8px 0 14px">${esc(m.subtitulo || '')} · enviado por <b>${esc(quem)}</b> em ${dataHora(m.created_at)}</p>
    ${corpo}
    ${m.status === 'pendente' ? `<div class="modal-acoes"><button class="btn btn-perigo" id="v-rej"><i data-lucide="x"></i> Rejeitar</button>
      <button class="btn btn-aprovar" id="v-apr"><i data-lucide="check"></i> Aprovar</button></div>` : `<p class="desc">Decidido em ${dataHora(m.decidido_em)}.</p>`}`;
  $('#modal').classList.remove('hidden');
  $('#cancelar').onclick = fecharModal;
  $('#v-apr')?.addEventListener('click', () => { fecharModal(); decidir([m.id], 'aprovar'); });
  $('#v-rej')?.addEventListener('click', () => { fecharModal(); decidir([m.id], 'rejeitar'); });
}

// ================= Ficha do leitor =================
async function abrirFicha(uid, depois = () => {}) {
  $('#modal-box').classList.add('largo');
  $('#modal-box').innerHTML = '<div class="esqueleto"><i></i><i></i><i></i></div>';
  $('#modal').classList.remove('hidden');
  const { data: f, error } = await sb.rpc('leitor_ficha', { p_user: uid });
  if (error || !f?.perfil) { $('#modal-box').innerHTML = `<p class="vazio">Não deu para abrir a ficha: ${esc(error?.message || 'usuário não encontrado')}</p>`; return; }
  const p = f.perfil, l = f.leitura || {}, cart = f.carteira || {};
  const horas = (s) => (s >= 3600 ? `${Math.floor(s / 3600)}h ${Math.floor((s % 3600) / 60)}min` : `${Math.floor(s / 60)}min`);
  $('#modal-box').innerHTML = `<div class="form-cab"><span class="form-ic"><i data-lucide="id-card"></i></span><h3>${esc(p.nome || p.email)}</h3>
      <button type="button" class="fechar-x" id="fechar-form" aria-label="Fechar"><i data-lucide="x"></i></button></div>
    <div class="ficha-topo"><div class="avatar grande" data-foto="${uid}">${esc((p.nome || p.email || '?')[0].toUpperCase())}</div>
      <div><b>${esc(p.email || '')}</b><small>${esc({ admin: '👑 Admin', moderador: '🛡️ Moderador', leitor: '📖 Leitor' }[p.cargo] || p.cargo)}${p.banido ? ' · <span class="tag vermelha">Banido</span>' : ''}</small>
      <small>Conta desde ${data(p.created_at)}${f.ultimo_acesso ? ` · último acesso ${atras(f.ultimo_acesso)}` : ''}</small></div></div>
    <div class="ficha-nums">${[['gem', (cart.gemas ?? 0).toLocaleString('pt-BR'), 'gemas'], ['timer', horas(Number(l.segundos || 0)), 'lendo no app'],
      ['circle-check', l.validos || 0, 'capítulos lidos'], ['book-open', l.obras_lendo || 0, 'obras começadas'], ['heart', l.favoritos || 0, 'favoritas'],
      ['lock-open', l.desbloqueios || 0, 'desbloqueios'], ['message-circle', f.total_comentarios || 0, 'comentários'], ['calendar-check', cart.checkin_seq || 0, 'check-ins seguidos']]
      .map(([ic, n, t]) => `<div class="mini-stat"><i data-lucide="${ic}"></i><b>${n}</b><small>${t}</small></div>`).join('')}</div>
    <div class="duas ficha-listas">
      <div><h4 class="sub-tit">📖 Lendo agora</h4><div class="lista">${(f.lendo || []).map((o) => `<a class="item" href="#obra/${o.id}"><img src="${esc(o.capa_url || 'assets/moti.webp')}"/><div><b>${esc(o.titulo)}</b><small>Cap. ${o.numero ?? '—'} · ${atras(o.atualizado_em)}</small></div></a>`).join('') || '<p class="vazio">Ainda não começou nenhuma obra.</p>'}</div></div>
      <div><h4 class="sub-tit">💎 Gemas</h4><div class="lista">${(f.transacoes || []).map((t) => `<div class="item"><span class="pos-rank">${t.qtd > 0 ? '➕' : '➖'}</span><div><b>${t.qtd > 0 ? '+' : ''}${t.qtd} · ${esc(t.motivo || '')}</b><small>${atras(t.created_at)}</small></div></div>`).join('') || '<p class="vazio">Sem movimentações.</p>'}</div></div>
    </div>
    <h4 class="sub-tit">💬 Últimos comentários</h4>
    <div class="lista">${(f.comentarios || []).map((k) => `<div class="item"><div><b>${esc(k.titulo)} · Cap. ${k.numero}</b><small>${esc(k.texto)}</small><small>${atras(k.created_at)}</small></div></div>`).join('') || '<p class="vazio">Nenhum comentário.</p>'}</div>
    ${p.id === usuarioAtual.id ? '' : `<div class="modal-acoes"><button class="btn" id="fi-gemas"><i data-lucide="gift"></i> Dar gemas</button>
      <button class="btn ${p.banido ? '' : 'btn-perigo'}" id="fi-ban">${p.banido ? 'Desbanir' : 'Banir'}</button></div>`}`;
  $('#fechar-form').onclick = fecharModal;
  $('#fi-gemas')?.addEventListener('click', () => { fecharModal(); location.hash = 'gemas'; setTimeout(() => { const e = $('#g-email'); if (e) { e.value = p.email; e.focus(); } }, 500); });
  $('#fi-ban')?.addEventListener('click', async () => {
    if (!confirm(p.banido ? 'Desbanir este usuário?' : 'Banir este usuário? Ele não poderá comentar nem ganhar gemas.')) return;
    if (!erro((await sb.from('perfis').update({ banido: !p.banido }).eq('id', p.id)).error)) { toast('Feito!'); fecharModal(); depois(); }
  });
}

// ================= Comentários =================
async function paginaComentarios(obraParam) {
  const vivo = navAtual();
  const adm = ehAdmin();
  const desdeVisto = lerComVisto(); // o que chegou depois disso ganha o selo "novo"
  marcarComVisto(); comNovos = 0; $('#menu a[href="#comentarios"] .menu-bolha')?.remove();
  $('#pagina').innerHTML = `${cabecalho('Comentários', adm ? 'O que os leitores estão falando no fim dos capítulos. Apague o que for ofensivo e abra a ficha de quem comentou.'
      : 'O que os leitores estão falando das obras que <b>você</b> publicou. Você pode apagar comentários ofensivos.', '<button class="btn" id="exp-com"><i data-lucide="download"></i> Exportar</button>', 'message-circle')}
    <div class="resumo-com" id="k-resumo"></div>
    <div class="filtros filtros-mod">
      <div class="campo-ic"><i data-lucide="search"></i><input id="k-busca" placeholder="Buscar no texto ou pelo nome…"/></div>
      <div class="campo-ic"><i data-lucide="book-open"></i><select id="k-obra"><option value="">Todas as obras</option></select></div>
      <div class="campo-ic"><i data-lucide="shield"></i><select id="k-quem"><option value="">Todos</option><option value="equipe">Só da equipe</option><option value="leitores">Só de leitores</option></select></div>
    </div>
    <div class="caixa"><div id="k-lista" class="lista lista-com"><div class="esqueleto"><i></i><i></i><i></i></div></div>
      <div class="rodape-tab"><span id="k-info"></span><button class="btn hidden" id="k-mais">Carregar mais</button></div></div>`;
  let limite = 30, tm;
  let qo = sb.from('obras').select('id, titulo, capa_url').neq('publicacao', 'lixeira').order('titulo').limit(1000);
  if (!adm) qo = qo.eq('criado_por', usuarioAtual.id); // moderador: só as obras dele
  const { data: obrasCom } = await qo;
  if (!vivo()) return;
  const minhas = (obrasCom || []).map((o) => o.id);
  $('#k-obra').innerHTML = `<option value="">${adm ? 'Todas as obras' : 'Todas as minhas obras'}</option>` + (obrasCom || []).map((o) => `<option value="${o.id}">${esc(o.titulo)}</option>`).join('');
  if (obraParam && minhas.includes(Number(obraParam))) $('#k-obra').value = obraParam;
  if (!adm && !minhas.length) {
    $('#k-lista').innerHTML = '<p class="vazio">Você ainda não publicou nenhuma obra. Quando publicar, os comentários dos leitores aparecem aqui 🌸<br><br><a class="btn btn-primario" href="#obra/nova">Nova Obra</a></p>';
    $('#exp-com').classList.add('hidden'); return;
  }
  // resumo: obras com mais comentários (moderador vê as dele)
  sb.rpc('comentarios_contagem', { p_ids: adm ? minhas.slice(0, 1000) : minhas }).then(({ data: cont }) => {
    if (!vivo() || !cont?.length) return;
    const porId = Object.fromEntries((obrasCom || []).map((o) => [o.id, o]));
    const total = cont.reduce((a, c) => a + c.total, 0), semana = cont.reduce((a, c) => a + c.semana, 0);
    const top = [...cont].sort((a, b) => b.total - a.total).slice(0, 4);
    $('#k-resumo').innerHTML = `<div class="caixa resumo-com-caixa">
      <div class="resumo-num"><b>${total.toLocaleString('pt-BR')}</b><small>comentários${adm ? '' : ' nas suas obras'}</small></div>
      <div class="resumo-num"><b>${semana.toLocaleString('pt-BR')}</b><small>nos últimos 7 dias</small></div>
      <div class="resumo-top">${top.map((c) => `<button type="button" class="top-obra" data-kobra="${c.obra_id}" title="Ver só esta obra">
        <img src="${esc(porId[c.obra_id]?.capa_url || 'assets/moti.webp')}" loading="lazy"/><span>${esc(porId[c.obra_id]?.titulo || 'Obra')}</span><em>💬 ${c.total}</em></button>`).join('')}</div></div>`;
    $$('[data-kobra]').forEach((b) => (b.onclick = () => { $('#k-obra').value = b.dataset.kobra; limite = 30; carregar(); }));
  });
  const carregar = async () => {
    let q = sb.from('comentarios').select('id, texto, created_at, user_id, autor_nome, autor_equipe, autor_avatar, imagem_url, super, super_gemas, spoiler, resposta_a, obra_id, capitulo_id, obras(titulo, capa_url), capitulos(numero)', { count: 'exact' })
      .order('created_at', { ascending: false }).limit(limite);
    if (!adm) q = q.in('obra_id', minhas);
    const t = $('#k-busca').value.trim().replace(/[,()"\\%*]/g, ' ').trim();
    if (t) q = q.or(`texto.ilike.%${t}%,autor_nome.ilike.%${t}%`);
    if ($('#k-obra').value) q = q.eq('obra_id', $('#k-obra').value);
    if ($('#k-quem').value) q = q.eq('autor_equipe', $('#k-quem').value === 'equipe');
    const { data: ks, count, error } = await q;
    if (!vivo()) return;
    if (error) return ($('#k-lista').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    $('#k-lista').innerHTML = ks.length ? ks.map((k) => `<div class="com-item ${k.super ? 'com-super' : ''}">
        <img src="${esc(k.obras?.capa_url || 'assets/moti.webp')}" loading="lazy"/>
        <div class="com-corpo"><div class="com-topo"><span class="avatar pq com-av ${k.autor_avatar ? 'com-foto' : ''}" ${k.autor_avatar ? '' : `data-foto="${k.user_id}"`}>${k.autor_avatar ? `<img src="${esc(k.autor_avatar)}" alt="" loading="lazy" referrerpolicy="no-referrer"/>` : esc((k.autor_nome || 'L')[0].toUpperCase())}</span>${adm ? `<b class="link-ficha" data-ficha="${k.user_id}">${esc(k.autor_nome || 'Leitor')}</b>` : `<b>${esc(k.autor_nome || 'Leitor')}</b>`}${k.autor_equipe ? '<span class="tag">Equipe</span>' : ''}${desdeVisto && k.created_at > desdeVisto && k.user_id !== usuarioAtual.id ? '<span class="tag tag-novo">Novo</span>' : ''}
          <small>em <a href="#obra/${k.obra_id}">${esc(k.obras?.titulo || 'obra')}</a> · <a href="#obra/${k.obra_id}/capitulos">Cap. ${k.capitulos?.numero ?? '—'}</a> · ${atras(k.created_at)}</small></div>
          ${k.super ? `<span class="tag tag-super">💎 Super chat · ${k.super_gemas} gemas</span>` : ''}${k.resposta_a ? '<span class="tag">↳ resposta</span>' : ''}${k.spoiler ? '<span class="tag">⚠️ spoiler</span>' : ''}
          ${k.texto ? `<p>${esc(k.texto)}</p>` : ''}${k.imagem_url ? `<a href="${esc(k.imagem_url)}" target="_blank" rel="noopener"><img class="com-img" src="${esc(k.imagem_url)}" loading="lazy" alt="Imagem do comentário"/></a>` : ''}</div>
        <button class="btn-ic perigo" data-kdel="${k.id}" title="Apagar"><i data-lucide="trash-2"></i></button></div>`).join('')
      : `<p class="vazio">${t || $('#k-obra').value || $('#k-quem').value ? 'Nada encontrado com esse filtro.' : `Ninguém comentou ainda${adm ? '' : ' nas suas obras'}. Os comentários aparecem no fim de cada capítulo do app 🌸`}</p>`;
    $('#k-info').textContent = count ? `Mostrando ${ks.length} de ${count.toLocaleString('pt-BR')}` : '';
    $('#k-mais').classList.toggle('hidden', !(count > ks.length));
    $$('[data-kdel]').forEach((b) => (b.onclick = async () => {
      if (!confirm('Apagar este comentário?')) return;
      if (!erro((await sb.from('comentarios').delete().eq('id', b.dataset.kdel)).error)) { toast('Comentário apagado'); carregar(); }
    }));
    $$('[data-ficha]').forEach((b) => (b.onclick = () => abrirFicha(b.dataset.ficha, carregar)));
  };
  $('#k-busca').oninput = () => { clearTimeout(tm); tm = setTimeout(() => { limite = 30; carregar(); }, 350); };
  $('#k-obra').onchange = $('#k-quem').onchange = () => { limite = 30; carregar(); };
  $('#k-mais').onclick = () => { limite += 30; carregar(); };
  $('#exp-com').onclick = () => exportarTudo('comentarios', 'autor_nome, texto, created_at, obra_id, capitulo_id', 'comentarios-motiscan',
    (q) => (adm ? q : q.in('obra_id', minhas)).order('created_at', { ascending: false }));
  carregar();
}

// ================= Fotos de perfil (avatares dos perfis do app) =================
// Corta a imagem em quadrado (um pouco acima do centro, onde costuma ficar o rosto) e reduz para 320px webp
async function recortarAvatar(arquivo) {
  const img = await createImageBitmap(arquivo);
  const lado = Math.min(img.width, img.height);
  const x = (img.width - lado) / 2;
  const y = img.height > img.width ? Math.min((img.height - lado) * 0.18, img.height - lado) : (img.height - lado) / 2;
  const tam = Math.min(320, lado);
  const cv = document.createElement('canvas'); cv.width = cv.height = tam;
  const ctx = cv.getContext('2d'); ctx.imageSmoothingQuality = 'high';
  ctx.drawImage(img, x, y, lado, lado, 0, 0, tam, tam);
  img.close?.();
  const blob = await new Promise((ok) => cv.toBlob(ok, 'image/webp', 0.9));
  return new File([blob], arquivo.name.replace(/\.\w+$/, '') + '.webp', { type: 'image/webp' });
}
async function paginaAvatares() {
  const vivo = navAtual();
  $('#pagina').innerHTML = `${cabecalho('Fotos de perfil', 'As fotos que os leitores escolhem para os perfis do app. Organize por coleção (por exemplo, o nome da obra) — no app cada coleção vira uma fileira.', '', 'circle-user-round')}
    <div class="caixa av-envio">
      <div class="av-envio-topo">
        <label>Coleção <small class="rot-dica">Vira o título da fileira no app</small>
          <div class="campo-ic"><i data-lucide="folder-heart"></i><input id="av-colecao" list="av-colecoes" placeholder="Ex.: Flor de Cerejeira" maxlength="40"/></div></label>
        <datalist id="av-colecoes"></datalist>
        <label>Obra ligada <small class="rot-dica">Opcional</small>
          <div class="campo-ic"><i data-lucide="book-open"></i><select id="av-obra"><option value="">Nenhuma</option></select></div></label>
      </div>
      <label class="soltar av-zona" id="av-zona"><input type="file" id="av-arq" accept="image/*" multiple hidden/>
        <i data-lucide="image-plus"></i><b>Solte as imagens aqui ou toque para escolher</b>
        <small>Várias de uma vez. Cada uma é cortada em círculo e reduzida para ficar leve no app.</small></label>
      <div class="av-links">
        <label>Ou por link <small class="rot-dica">Cole um link de imagem por linha</small>
          <textarea id="av-links" rows="2" placeholder="https://site.com/foto1.jpg&#10;https://site.com/foto2.png"></textarea></label>
        <button type="button" class="btn" id="av-add-links"><i data-lucide="link"></i> Adicionar links</button>
      </div>
      <div class="av-previa" id="av-previa"></div>
      <div class="modal-acoes"><span class="desc" id="av-prog" style="margin:0 auto 0 0"></span>
        <button class="btn" id="av-limpar" hidden>Limpar</button>
        <button class="btn btn-rosa" id="av-enviar" disabled><i data-lucide="upload"></i> Enviar fotos</button></div>
    </div>
    <div class="av-resumo" id="av-resumo"></div>
    <div id="av-lista"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div>`;

  let novos = []; // [{arq, url}]
  const { data: obrasAv } = await sb.from('obras').select('id, titulo').neq('publicacao', 'lixeira').order('titulo').limit(2000);
  if (!vivo()) return;
  $('#av-obra').innerHTML += (obrasAv || []).map((o) => `<option value="${o.id}">${esc(o.titulo)}</option>`).join('');
  $('#av-obra').onchange = () => { const t = $('#av-obra').selectedOptions[0]; if ($('#av-obra').value && !$('#av-colecao').value.trim()) $('#av-colecao').value = t.textContent.slice(0, 40); };

  const mostrarPrevia = () => {
    $('#av-previa').innerHTML = novos.map((n, i) => `<div class="av-item novo${n.link ? ' link' : ''}"><img src="${esc(n.url)}" referrerpolicy="no-referrer"/>${n.link ? '<span class="av-link-ic" title="Usa o link direto">🔗</span>' : ''}<button type="button" class="av-x" data-tirar="${i}" title="Tirar">×</button></div>`).join('');
    $$('[data-tirar]').forEach((b) => (b.onclick = () => { const n = novos[b.dataset.tirar]; if (!n.link) URL.revokeObjectURL(n.url); novos.splice(Number(b.dataset.tirar), 1); mostrarPrevia(); }));
    $('#av-enviar').disabled = !novos.length; $('#av-limpar').hidden = !novos.length;
    $('#av-prog').textContent = novos.length ? `${novos.length} foto(s) prontas para enviar` : '';
  };
  const ehImagem = (f) => f.type.startsWith('image/') || /\.(jpe?g|png|webp|gif|avif|bmp|heic|heif)$/i.test(f.name);
  const adicionar = async (lista) => {
    const imgs = [...lista].filter(ehImagem);
    if (!imgs.length) return toast('Escolha arquivos de imagem (JPG, PNG, WebP…).');
    $('#av-prog').textContent = 'Preparando…';
    for (const f of imgs) {
      // tenta cortar em círculo e reduzir; se o navegador não conseguir abrir o formato, envia a imagem como está
      try { const arq = await recortarAvatar(f); novos.push({ arq, url: URL.createObjectURL(arq) }); }
      catch { novos.push({ arq: f, url: URL.createObjectURL(f) }); }
    }
    mostrarPrevia();
  };
  // por link: se o site deixar, a imagem é baixada, cortada e enviada (fica leve);
  // se não deixar, o próprio link é usado como foto
  const carregaImagem = (url) => new Promise((ok, falha) => { const im = new Image(); im.onload = ok; im.onerror = falha; im.src = url; });
  $('#av-add-links').onclick = async () => {
    const links = $('#av-links').value.split(/\s+/).map((x) => x.trim()).filter((x) => /^https?:\/\//i.test(x));
    if (!links.length) return toast('Cole pelo menos um link começando com http.');
    const btn = $('#av-add-links'); btn.disabled = true;
    let ruins = 0;
    for (const [i, link] of links.entries()) {
      $('#av-prog').textContent = `Conferindo link ${i + 1} de ${links.length}…`;
      try {
        const r = await fetch(link, { mode: 'cors', referrerPolicy: 'no-referrer' });
        if (!r.ok) throw new Error();
        const blob = await r.blob();
        if (!blob.type.startsWith('image/')) throw new Error();
        const arq = await recortarAvatar(new File([blob], 'link.' + (blob.type.split('/')[1] || 'jpg'), { type: blob.type }));
        novos.push({ arq, url: URL.createObjectURL(arq) });
      } catch {
        // o site não deixa baixar: usa o link direto (a prévia mostra se ele abre)
        try { await carregaImagem(link); } catch { ruins++; }
        novos.push({ link, url: link });
      }
    }
    btn.disabled = false;
    if (ruins) toast(`${ruins} link(s) não abriram aqui na prévia — confira se é o link da imagem (termina em .jpg, .png…) e não da página.`);
    $('#av-links').value = '';
    mostrarPrevia();
  };
  const zona = $('#av-zona');
  $('#av-arq').onchange = (e) => { adicionar(e.target.files); e.target.value = ''; };
  ['dragenter', 'dragover'].forEach((ev) => zona.addEventListener(ev, (e) => { e.preventDefault(); zona.classList.add('sobre'); }));
  ['dragleave', 'drop'].forEach((ev) => zona.addEventListener(ev, (e) => { e.preventDefault(); zona.classList.remove('sobre'); }));
  zona.addEventListener('drop', (e) => {
    // imagem arrastada de outro site vem como link, não como arquivo
    if (e.dataTransfer.files?.length) return adicionar(e.dataTransfer.files);
    const link = (e.dataTransfer.getData('text/uri-list') || e.dataTransfer.getData('text/plain') || '').split('\n')[0].trim();
    if (/^https?:\/\//i.test(link)) { $('#av-links').value = link; $('#av-add-links').click(); }
  });
  // colar (Ctrl+V) uma imagem copiada também funciona
  document.onpaste = (e) => {
    if (!$('#av-zona')) { document.onpaste = null; return; }
    const arqs = [...(e.clipboardData?.files || [])];
    if (arqs.length) { e.preventDefault(); adicionar(arqs); }
  };
  $('#av-limpar').onclick = () => { novos.forEach((n) => { if (!n.link) URL.revokeObjectURL(n.url); }); novos = []; mostrarPrevia(); };
  $('#av-enviar').onclick = async () => {
    const colecao = $('#av-colecao').value.trim() || 'MotiScan';
    const obra = $('#av-obra').value ? Number($('#av-obra').value) : null;
    const btn = $('#av-enviar'); btn.disabled = true;
    const maxOrdem = Math.max(-1, ...lista.filter((a) => a.colecao === colecao).map((a) => a.ordem));
    let ok = 0;
    try {
      for (let i = 0; i < novos.length; i++) {
        $('#av-prog').textContent = `Enviando ${i + 1} de ${novos.length}…`;
        const enviado = !novos[i].link;
        const url = enviado ? await upload(novos[i].arq, 'avatares') : novos[i].link;
        const { error } = await sb.from('avatares').insert({ url, colecao, obra_id: obra, ordem: maxOrdem + 1 + i });
        if (error) { if (enviado) apagarArquivos([url]).catch(() => {}); throw error; }
        ok++;
      }
      toast(`${ok} foto(s) enviadas! 🌸`);
      novos.forEach((n) => { if (!n.link) URL.revokeObjectURL(n.url); }); novos = []; mostrarPrevia(); carregar();
    } catch (e) { toast('Erro ao enviar: ' + (e.message || e)); $('#av-prog').textContent = 'Erro: ' + (e.message || e); novos = novos.slice(ok); mostrarPrevia(); if (ok) carregar(); }
    btn.disabled = !novos.length;
  };

  let lista = [];
  async function carregar() {
    const [{ data, error }, { data: uso }] = await Promise.all([
      sb.from('avatares').select('id, url, colecao, obra_id, ativo, ordem, created_at').order('colecao').order('ordem').order('id'),
      sb.rpc('avatares_uso'),
    ]);
    if (!vivo()) return;
    if (error) return ($('#av-lista').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    lista = data || [];
    const usos = Object.fromEntries((uso || []).map((u) => [u.avatar_id, u.n]));
    const grupos = [...new Set(lista.map((a) => a.colecao))];
    $('#av-colecoes').innerHTML = grupos.map((g) => `<option value="${esc(g)}">`).join('');
    const ativos = lista.filter((a) => a.ativo).length, emUso = Object.values(usos).reduce((x, y) => x + y, 0);
    $('#av-resumo').innerHTML = lista.length ? `<span><b>${lista.length}</b> fotos</span><span><b>${grupos.length}</b> coleções</span><span><b>${ativos}</b> aparecendo no app</span><span><b>${emUso}</b> perfis usando</span>` : '';
    $('#av-lista').innerHTML = grupos.length ? grupos.map((g) => {
      const itens = lista.filter((a) => a.colecao === g);
      const todosOff = itens.every((a) => !a.ativo);
      return `<div class="caixa av-grupo ${todosOff ? 'off' : ''}">
        <div class="av-grupo-topo"><h3>${esc(g)} <small>${itens.length}</small></h3>
          <span class="barra-topo" style="margin:0">
            <button class="btn btn-mini" data-gren="${esc(g)}"><i data-lucide="pencil"></i> Renomear</button>
            <button class="btn btn-mini" data-gativo="${esc(g)}"><i data-lucide="${todosOff ? 'eye' : 'eye-off'}"></i> ${todosOff ? 'Mostrar' : 'Esconder'}</button>
            <button class="btn btn-mini btn-perigo" data-gdel="${esc(g)}"><i data-lucide="trash-2"></i></button></span></div>
        <div class="av-fileira">${itens.map((a) => `<div class="av-item ${a.ativo ? '' : 'off'}" title="${usos[a.id] ? `${usos[a.id]} perfil(is) usando` : 'Ninguém usando ainda'}">
          <img src="${esc(a.url)}" loading="lazy"/>
          ${usos[a.id] ? `<em class="av-uso">${usos[a.id]}</em>` : ''}
          <div class="av-acoes"><button type="button" data-aativo="${a.id}" title="${a.ativo ? 'Esconder do app' : 'Mostrar no app'}"><i data-lucide="${a.ativo ? 'eye-off' : 'eye'}"></i></button>
            <button type="button" data-adel="${a.id}" title="Apagar"><i data-lucide="trash-2"></i></button></div></div>`).join('')}</div></div>`;
    }).join('') : '<div class="caixa"><p class="vazio">Nenhuma foto ainda. Envie as primeiras acima — sem fotos, os perfis do app usam o mochi com uma cor 🌸</p></div>';

    $$('[data-aativo]').forEach((b) => (b.onclick = async () => {
      const a = lista.find((x) => x.id == b.dataset.aativo);
      if (!erro((await sb.from('avatares').update({ ativo: !a.ativo }).eq('id', a.id)).error)) carregar();
    }));
    $$('[data-adel]').forEach((b) => (b.onclick = async () => {
      const a = lista.find((x) => x.id == b.dataset.adel);
      if (!confirm(usos[a.id] ? `${usos[a.id]} perfil(is) usam esta foto. Apagar mesmo assim? Eles voltam para o mochi.` : 'Apagar esta foto?')) return;
      if (!erro((await sb.from('avatares').delete().eq('id', a.id)).error)) { apagarArquivos([a.url]).catch(() => {}); toast('Foto apagada'); carregar(); }
    }));
    $$('[data-gativo]').forEach((b) => (b.onclick = async () => {
      const g = b.dataset.gativo, itens = lista.filter((a) => a.colecao === g), ligar = itens.every((a) => !a.ativo);
      if (!erro((await sb.from('avatares').update({ ativo: ligar }).eq('colecao', g)).error)) { toast(ligar ? 'Coleção aparecendo no app' : 'Coleção escondida'); carregar(); }
    }));
    $$('[data-gren]').forEach((b) => (b.onclick = async () => {
      const g = b.dataset.gren, novo = prompt('Novo nome da coleção:', g)?.trim();
      if (!novo || novo === g) return;
      if (!erro((await sb.from('avatares').update({ colecao: novo.slice(0, 40) }).eq('colecao', g)).error)) { toast('Coleção renomeada'); carregar(); }
    }));
    $$('[data-gdel]').forEach((b) => (b.onclick = async () => {
      const g = b.dataset.gdel, itens = lista.filter((a) => a.colecao === g);
      if (!confirm(`Apagar a coleção "${g}" com ${itens.length} foto(s)? Perfis que usam essas fotos voltam para o mochi.`)) return;
      if (!erro((await sb.from('avatares').delete().eq('colecao', g)).error)) { apagarArquivos(itens.map((a) => a.url)).catch(() => {}); toast('Coleção apagada'); carregar(); }
    }));
  }
  carregar();
}

// ================= Equipe: acesso dos moderadores =================
async function paginaEquipe() {
  const vivo = navAtual();
  $('#pagina').innerHTML = `${cabecalho('Equipe', 'Crie contas de moderador, veja quem tem acesso ao painel e o que cada um pode fazer. As mudanças valem na hora no banco; o painel do moderador se ajusta quando ele recarregar.', '', 'users-round')}
    <div class="caixa novo-mod">
      <div class="abas-novo-mod">
        <button type="button" class="ativa" data-nm="criar"><i data-lucide="user-plus"></i> Criar conta de moderador</button>
        <button type="button" data-nm="existe"><i data-lucide="user-check"></i> Já tem conta no app</button>
      </div>
      <form class="form-novo-mod" id="form-criar-mod" autocomplete="off">
        <p class="desc">Crie a conta aqui e mande o e-mail e a senha para a pessoa. Ela já entra no painel na hora, sem confirmar e-mail.</p>
        <div class="novo-mod-campos">
          <label>Nome<div class="campo-ic"><i data-lucide="user"></i><input id="nm-nome" placeholder="Como vai aparecer na equipe" maxlength="40" required/></div></label>
          <label>E-mail<div class="campo-ic"><i data-lucide="mail"></i><input type="email" id="nm-email" placeholder="email@exemplo.com" required autocomplete="off"/></div></label>
          <label>Senha<div class="campo-ic campo-senha"><i data-lucide="lock"></i><input id="nm-senha" minlength="6" required autocomplete="new-password"/>
            <button type="button" class="btn-ic" id="nm-gerar" title="Gerar outra senha"><i data-lucide="dices"></i></button></div></label>
        </div>
        <div class="opcoes">${PERMISSOES.map(([k, l, d, padrao, ic]) => `<label class="opcao ${k === 'publicar_direto' ? 'perigo' : ''}">
          <span class="chave"><input type="checkbox" data-nmperm="${k}" ${padrao ? 'checked' : ''}/><span></span></span>
          <span class="opcao-txt"><span class="rot-tit"><i data-lucide="${ic}"></i> ${l}</span><small class="rot-dica">${d}</small></span></label>`).join('')}</div>
        <div class="modal-acoes"><button class="btn btn-rosa" type="submit" id="nm-criar"><i data-lucide="sparkles"></i> Criar moderador</button></div>
        <div id="nm-pronto"></div>
      </form>
      <form class="form-novo-mod hidden" id="form-add-mod">
        <p class="desc">Para quem já criou conta no app: digite o e-mail e ela vira moderador.</p>
        <div class="add-mod-form">
          <div class="campo-ic"><i data-lucide="mail"></i><input type="email" id="add-mod-email" placeholder="email@exemplo.com" required/></div>
          <button class="btn btn-rosa" type="submit"><i data-lucide="shield-plus"></i> Tornar moderador</button>
        </div>
      </form>
    </div>
    <div id="equipe-lista" class="equipe-lista"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div>`;

  // ---- criar conta nova
  const gerarSenha = () => {
    const sil = ['mo', 'ti', 'sa', 'ku', 'ra', 'lu', 'na', 'fi', 'mi', 'ko', 'yu', 'ri', 'pe', 'to'];
    const r = (n) => crypto.getRandomValues(new Uint32Array(1))[0] % n;
    return Array.from({ length: 4 }, () => sil[r(sil.length)]).join('') + (r(900) + 100) + '!';
  };
  $('#nm-senha').value = gerarSenha();
  $('#nm-gerar').onclick = () => { $('#nm-senha').value = gerarSenha(); };
  $$('[data-nm]').forEach((b) => (b.onclick = () => {
    $$('[data-nm]').forEach((x) => x.classList.toggle('ativa', x === b));
    $('#form-criar-mod').classList.toggle('hidden', b.dataset.nm !== 'criar');
    $('#form-add-mod').classList.toggle('hidden', b.dataset.nm !== 'existe');
  }));
  $('[data-nmperm="publicar_direto"]').onchange = (e) => {
    if (e.target.checked && !confirm('Deixar este moderador publicar SEM aprovação?\n\nObras, capítulos e edições dele vão direto para o app.')) e.target.checked = false;
  };
  $('#form-criar-mod').onsubmit = async (e) => {
    e.preventDefault();
    const nome = $('#nm-nome').value.trim(), email = $('#nm-email').value.trim().toLowerCase(), senha = $('#nm-senha').value;
    if (!nome || !email) return toast('Preencha nome e e-mail.');
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) return toast('E-mail inválido.');
    if (senha.length < 6) return toast('A senha precisa ter pelo menos 6 caracteres.');
    const permissoes = Object.fromEntries([...$$('[data-nmperm]')].map((c) => [c.dataset.nmperm, c.checked]));
    const btn = $('#nm-criar'); btn.disabled = true;
    const { error } = await sb.rpc('criar_moderador', { p_email: email, p_senha: senha, p_nome: nome, p_permissoes: permissoes });
    btn.disabled = false;
    if (error) {
      if (/já tem conta/i.test(error.message)) {
        if (confirm('Esse e-mail já tem conta no app.\n\nQuer só dar acesso de moderador para essa conta? (a senha continua a que a pessoa já usa)')) {
          $('[data-nm="existe"]').click(); $('#add-mod-email').value = email; $('#form-add-mod').requestSubmit();
        }
        return;
      }
      return erro(error);
    }
    const link = location.origin + location.pathname;
    const texto = `Oi, ${nome}! Sua conta de moderador da MotiScan está pronta 🌸\n\nPainel: ${link}\nE-mail: ${email}\nSenha: ${senha}\n\nSe quiser trocar a senha, use "Esqueceu a senha?" na tela de login.`;
    $('#nm-pronto').innerHTML = `<div class="nm-pronto"><b><i data-lucide="party-popper"></i> Conta criada! Mande estes dados para ${esc(nome)}:</b>
      <pre>${esc(texto)}</pre>
      <div class="barra-topo" style="margin:0"><button type="button" class="btn btn-rosa" id="nm-copiar"><i data-lucide="copy"></i> Copiar mensagem</button>
      <button type="button" class="btn" id="nm-outro"><i data-lucide="user-plus"></i> Criar outro</button></div>
      <small>A senha não aparece de novo depois que você sair desta página.</small></div>`;
    $('#nm-copiar').onclick = async () => { try { await navigator.clipboard.writeText(texto); toast('Copiado! 🌸'); } catch { prompt('Copie:', texto); } };
    $('#nm-outro').onclick = () => { $('#nm-pronto').innerHTML = ''; $('#nm-nome').value = ''; $('#nm-email').value = ''; $('#nm-senha').value = gerarSenha(); $('#nm-nome').focus(); };
    toast('Moderador criado! 🌸'); carregar();
  };

  // ---- dar acesso a uma conta que já existe
  $('#form-add-mod').onsubmit = async (e) => {
    e.preventDefault();
    const email = $('#add-mod-email').value.trim().toLowerCase(); if (!email) return;
    const { data: u, error } = await sb.from('perfis').select('id, nome, email, cargo, banido').ilike('email', email).maybeSingle();
    if (erro(error)) return;
    if (!u) return toast('Nenhuma conta com esse e-mail. A pessoa precisa criar a conta no app primeiro.');
    if (u.cargo === 'admin') return toast(`${u.nome || u.email} já é admin.`);
    if (u.cargo === 'moderador') return toast(`${u.nome || u.email} já é moderador.`);
    if (u.banido && !confirm(`${u.nome || u.email} está BANIDO. Tornar moderador mesmo assim? (o ban continua até você tirar na página Usuários)`)) return;
    if (!confirm(`Dar acesso de moderador para ${u.nome || u.email}?\n\nEla vai poder entrar no painel e enviar obras e capítulos.`)) return;
    if (erro((await sb.from('perfis').update({ cargo: 'moderador', permissoes: {} }).eq('id', u.id)).error)) return;
    $('#add-mod-email').value = ''; toast('Novo moderador na equipe! 🌸'); carregar();
  };

  async function carregar() {
    const { data, error } = await sb.rpc('equipe_resumo');
    if (!vivo()) return;
    if (error) return ($('#equipe-lista').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    const lista = data || [];
    const mods = lista.filter((p) => p.cargo === 'moderador');
    $('#equipe-lista').innerHTML = lista.map((p) => {
      const adm = p.cargo === 'admin', perm = p.permissoes || {};
      const nome = esc(p.nome || p.email || 'Sem nome');
      return `<div class="caixa membro ${adm ? 'membro-admin' : ''} ${p.banido ? 'membro-banido' : ''}" data-membro="${p.id}">
        <div class="membro-topo">
          <span class="membro-av" style="--h:${[...(p.email || p.id)].reduce((a, c) => a + c.charCodeAt(0), 0) % 360}">${nome[0]?.toUpperCase() || '?'}</span>
          <div class="membro-nome"><b>${nome}${p.id === usuarioAtual.id ? ' <small>(você)</small>' : ''}</b><small>${esc(p.email || '')}</small></div>
          <span class="membro-cargo ${adm ? 'c-admin' : 'c-mod'}"><i data-lucide="${adm ? 'crown' : 'shield'}"></i> ${adm ? 'Admin' : 'Moderador'}</span>
          ${p.banido ? '<span class="membro-cargo c-ban"><i data-lucide="ban"></i> Banido</span>' : ''}
        </div>
        <div class="membro-nums">
          <span><b>${p.obras}</b>obras</span><span><b>${p.capitulos}</b>capítulos</span>
          <span class="${p.pendentes ? 'tem-pend' : ''}"><b>${p.pendentes}</b>esperando aprovação</span>
          <span><b>${p.ultimo_envio ? atras(p.ultimo_envio) : '—'}</b>último envio</span>
        </div>
        ${adm ? '<p class="membro-nota"><i data-lucide="sparkles"></i> Admin pode tudo: não precisa de permissões.</p>' : `
        <div class="opcoes membro-perms">${PERMISSOES.map(([k, l, d, padrao, ic]) => `<label class="opcao ${k === 'publicar_direto' ? 'perigo' : ''}">
          <span class="chave"><input type="checkbox" data-perm="${k}" data-quem="${p.id}" ${(perm[k] ?? padrao) ? 'checked' : ''}/><span></span></span>
          <span class="opcao-txt"><span class="rot-tit"><i data-lucide="${ic}"></i> ${l}</span><small class="rot-dica">${d}</small></span></label>`).join('')}</div>
        <div class="membro-acoes">
          ${p.pendentes ? '<a class="btn" href="#moderado"><i data-lucide="shield-check"></i> Ver o que está esperando</a>' : ''}
          <button class="btn btn-perigo" data-tirar="${p.id}"><i data-lucide="user-minus"></i> Tirar acesso</button></div>`}
      </div>`;
    }).join('') + (mods.length ? '' : '<p class="vazio">Ainda não tem moderadores. Crie a primeira conta acima 🌸</p>');

    $$('[data-perm]').forEach((c) => (c.onchange = async () => {
      const m = lista.find((p) => p.id === c.dataset.quem);
      const nova = { ...(m.permissoes || {}), [c.dataset.perm]: c.checked };
      if (c.dataset.perm === 'publicar_direto' && c.checked && !confirm(`Deixar ${m.nome || m.email} publicar SEM aprovação?\n\nObras, capítulos e edições dela vão direto para o app.`)) { c.checked = false; return; }
      const { error: e2 } = await sb.from('perfis').update({ permissoes: nova }).eq('id', m.id);
      if (erro(e2)) { c.checked = !c.checked; return; }
      m.permissoes = nova; toast('Acesso atualizado ✨');
    }));
    $$('[data-tirar]').forEach((b) => (b.onclick = async () => {
      const m = lista.find((p) => p.id === b.dataset.tirar);
      if (!confirm(`Tirar o acesso de ${m.nome || m.email} ao painel?\n\nA conta continua existindo como leitor. As obras que ela enviou continuam no site.`)) return;
      if (erro((await sb.from('perfis').update({ cargo: 'leitor' }).eq('id', m.id)).error)) return;
      toast('Acesso removido'); carregar();
    }));
  }
  carregar();
}

// ================= Baixar APK =================
const APK_REPO = 'sakueaffsakura-sys/motiscan-painel';
const APK_TAG = 'app-leitor';
const APK_LINK = `https://github.com/${APK_REPO}/releases/download/${APK_TAG}/MotiScan.apk`;
async function paginaApk() {
  const vivo = navAtual();
  $('#pagina').innerHTML = `${cabecalho('Baixar APK', 'O app MotiScan para Android, sempre na versão mais nova. Baixe aqui ou aponte a câmera do celular para o QR code.', '', 'smartphone')}
    <div class="apk-grade">
      <div class="caixa apk-card">
        <div class="apk-ic"><img src="assets/moti.webp" alt=""/></div>
        <div class="apk-info">
          <h2>MotiScan <small>para Android</small></h2>
          <div class="apk-chips" id="apk-chips"><span class="chip-apk carregando">Buscando a versão…</span></div>
          <div class="apk-botoes">
            <a class="btn btn-rosa btn-grande" id="apk-baixar" href="${APK_LINK}" download><i data-lucide="download"></i> Baixar APK</a>
            <button class="btn" id="apk-copiar"><i data-lucide="link"></i> Copiar link</button>
            <a class="btn" href="https://github.com/${APK_REPO}/releases/tag/${APK_TAG}" target="_blank" rel="noopener"><i data-lucide="external-link"></i> Página da versão</a>
          </div>
          <p class="apk-nota" id="apk-nota"></p>
        </div>
      </div>
      <div class="caixa apk-qr">
        <b><i data-lucide="qr-code"></i> No celular</b>
        <img id="apk-qr-img" alt="QR code para baixar o APK" src="https://api.qrserver.com/v1/create-qr-code/?size=360x360&margin=8&data=${encodeURIComponent(APK_LINK)}"/>
        <small>Aponte a câmera e toque no link</small>
      </div>
    </div>
    <div class="caixa apk-passos">
      <h3><i data-lucide="list-checks"></i> Como instalar</h3>
      <ol>
        <li><b>Baixe o arquivo</b> MotiScan.apk pelo botão ou pelo QR code.</li>
        <li><b>Abra o arquivo</b> nas notificações ou na pasta Downloads.</li>
        <li>Se o Android pedir, toque em <b>Configurações</b> e ligue <b>“Permitir desta fonte”</b>.</li>
        <li>Toque em <b>Instalar</b>. Para atualizar, é só instalar por cima: a leitura e os favoritos continuam.</li>
      </ol>
    </div>`;
  $('#apk-copiar').onclick = async () => {
    try { await navigator.clipboard.writeText(APK_LINK); toast('Link copiado! 🌸'); } catch { prompt('Copie o link:', APK_LINK); }
  };
  $('#apk-qr-img').onerror = (e) => { e.target.closest('.apk-qr').classList.add('hidden'); };
  try {
    const r = await fetch(`https://api.github.com/repos/${APK_REPO}/releases/tags/${APK_TAG}`, { headers: { Accept: 'application/vnd.github+json' } });
    if (!r.ok) throw new Error(r.status);
    const rel = await r.json();
    if (!vivo()) return;
    const apk = (rel.assets || []).find((a) => a.name.endsWith('.apk'));
    const versao = (rel.body || '').match(/vers[aã]o\s+([\d.]+)/i)?.[1];
    if (apk?.browser_download_url) $('#apk-baixar').href = apk.browser_download_url;
    const mb = apk ? (apk.size / 1048576).toLocaleString('pt-BR', { maximumFractionDigits: 1 }) + ' MB' : null;
    const quando = apk?.updated_at || rel.published_at;
    $('#apk-chips').innerHTML = [
      versao && `<span class="chip-apk destaque"><i data-lucide="sparkles"></i> Versão ${esc(versao)}</span>`,
      quando && `<span class="chip-apk"><i data-lucide="calendar"></i> ${data(quando)} · ${atras(quando)}</span>`,
      mb && `<span class="chip-apk"><i data-lucide="hard-drive"></i> ${mb}</span>`,
      apk && `<span class="chip-apk"><i data-lucide="download"></i> ${compacto(apk.download_count)} downloads</span>`,
    ].filter(Boolean).join('');
  } catch (e) {
    if (!vivo()) return;
    $('#apk-chips').innerHTML = '<span class="chip-apk">Versão mais recente</span>';
    $('#apk-nota').textContent = 'Não deu para ler os detalhes da versão agora, mas o botão de baixar funciona normalmente.';
  }
}

// ================= 8. CONFIGURAÇÃO =================
const CONFIGS = [
  { t: 'nota', l: '<b class="nota-tit">Geral</b>' },
  { k: 'nome_site', l: 'Nome do site', padrao: 'MotiScan' },
  { k: 'slogan', l: 'Slogan', padrao: 'Scan de Shoujo' },
  { k: 'logo_url', l: 'Logo', t: 'imagem' },
  { t: 'nota', l: '<b class="nota-tit">📱 App Android</b>' },
  { k: 'aviso_global', l: 'Aviso — aparece numa faixa no topo do Início do app (a pessoa pode fechar)', t: 'textarea' },
  { k: 'discord', l: 'Link do Discord — faixa na página da obra e menu Mais' },
  { k: 'instagram', l: 'Link do Instagram — menu Mais' },
  { k: 'apoio', l: 'Link de apoio (Pix, Ko-fi…) — menu Mais' },
  { k: 'app_versao', l: 'Versão mais nova do app — quem tiver uma versão menor vê “Atualização disponível” (use o botão no Painel)', t: 'numero' },
  { k: 'app_link', l: 'Link para baixar o APK', padrao: APK_URL },
  { k: 'app_obrigatoria', l: 'Atualização obrigatória — quem estiver com versão antiga fica bloqueado numa tela “Atualização obrigatória” até instalar a nova', t: 'bool', padrao: true },
  { k: 'notif_sugestoes_ativo', l: 'Notificações inteligentes — sugerem obra parada com capítulo novo, recomendações e o que está em alta (1 por dia, no horário em que cada pessoa costuma ler)', t: 'bool', padrao: true },
  { k: 'notif_sugestoes_semana', l: 'Máximo de notificações inteligentes por semana para cada pessoa', t: 'numero', padrao: 4 },
  { k: 'superchat_preco', l: 'Preço do Super chat (gemas) — comentário em destaque no fim do capítulo', t: 'numero', padrao: 50 },
  { k: 'manutencao', l: 'Em manutenção — o app mostra a tela de manutenção (admins e moderadores continuam entrando)', t: 'bool', padrao: false, perigo: true },
];
async function paginaConfig() {
  $('#pagina').innerHTML = `${cabecalho('Configuração', 'Configurações gerais e do app Android.', '', 'settings')}<div class="caixa" id="cfg"><div class="esqueleto" aria-label="Carregando"><i></i><i></i><i></i></div></div>`;
  const vivo = navAtual();
  const { data: linhas } = await sb.from('configuracoes').select('*');
  if (!vivo()) return;
  const v = {}; (linhas || []).forEach((l) => (v[l.chave] = l.valor));
  // cada título (nota) abre um grupo; os grupos ficam lado a lado em telas largas
  let grupos = '';
  CONFIGS.forEach((c, i) => {
    if (c.t === 'nota') { grupos += `${i ? '</fieldset>' : ''}<fieldset class="cfg-grupo"><legend>${c.l}</legend>`; return; }
    const val = v[c.k] ?? (c.t === 'bool' ? String(c.padrao) : c.padrao ?? '');
    grupos += campoHtml(c, c.t === 'bool' ? val === 'true' : val);
  });
  $('#cfg').innerHTML = `<form id="form-cfg"><div class="cfg-grupos">${grupos}</fieldset></div>
    <div class="cfg-rodape"><span class="cfg-dica">✿ As mudanças aparecem no app na próxima vez que ele abrir.</span><button class="btn btn-primario" id="salvar-cfg"><i data-lucide="save"></i> Salvar configurações</button></div></form>`;
  // prévia da marca (logo + nome + slogan) no grupo Geral, atualizando enquanto digita
  const geral = $('#form-cfg .cfg-grupo');
  geral?.insertAdjacentHTML('beforeend', `<div class="cfg-prev"><span class="cfg-prev-rot">Prévia</span>
    <img id="cp-logo" src="assets/moti.webp" alt=""/><div><b id="cp-nome"></b><small id="cp-slogan"></small></div></div>`);
  const fc = $('#form-cfg');
  const previa = () => {
    if (!$('#cp-nome')) return;
    $('#cp-nome').textContent = fc.elements.nome_site?.value || 'MotiScan';
    $('#cp-slogan').textContent = fc.elements.slogan?.value || '';
    const lg = fc.elements.logo_url?.value.trim();
    if (lg && !$('[data-img="logo_url"]')?.files[0]) $('#cp-logo').src = lg;
  };
  fc.addEventListener('input', previa); previa();
  $$('[data-img]').forEach((inp) => (inp.onchange = () => {
    const prev = inp.parentElement.querySelector('.prev');
    if (inp.files[0]) {
      const u = URL.createObjectURL(inp.files[0]); prev.src = u; prev.hidden = false;
      if (inp.dataset.img === 'logo_url' && $('#cp-logo')) $('#cp-logo').src = u;
    }
  }));
  $('#form-cfg').onsubmit = async (e) => {
    e.preventDefault();
    const f = e.target; const btn = $('#salvar-cfg'); btn.disabled = true; btn.textContent = 'Salvando…';
    try {
      const linhasNovas = [];
      for (const c of CONFIGS.filter((c2) => c2.k)) {
        let valor;
        if (c.t === 'bool') valor = String(f.elements[c.k].checked);
        else if (c.t === 'imagem') { const a = f.querySelector(`[data-img="${c.k}"]`).files[0]; valor = a ? await upload(a, 'site') : f.elements[c.k].value.trim(); }
        else valor = f.elements[c.k].value.trim();
        linhasNovas.push({ chave: c.k, valor });
      }
      if (!erro((await sb.from('configuracoes').upsert(linhasNovas)).error)) toast('Configurações salvas! 🌸');
    } catch (e2) { toast('Erro: ' + e2.message); }
    btn.disabled = false; btn.innerHTML = '<i data-lucide="save"></i> Salvar configurações';
  };
}

// ================= Ícones, sino e menu do usuário =================
let tIcones;
function desenharIcones() { if (window.lucide && document.querySelector('i[data-lucide]')) lucide.createIcons(); }
new MutationObserver((muds) => {
  if (!muds.some((m) => [...m.addedNodes].some((n) => n.nodeType === 1 && (n.matches?.('i[data-lucide]') || n.querySelector?.('i[data-lucide]'))))) return;
  clearTimeout(tIcones); tIcones = setTimeout(desenharIcones, 16);
}).observe(document.body, { childList: true, subtree: true });
// "visto" guardado por pessoa, para a bolinha do menu Comentários
const chaveComVisto = () => 'motiscan_com_visto_' + (usuarioAtual?.id || '');
function lerComVisto() { try { return localStorage.getItem(chaveComVisto()); } catch { return null; } }
function marcarComVisto() { try { localStorage.setItem(chaveComVisto(), new Date().toISOString()); } catch { /* sem storage */ } }
async function atualizarComentariosNovos() {
  let desde = lerComVisto();
  if (!desde) { marcarComVisto(); desde = new Date().toISOString(); }
  const { data } = await sb.rpc('comentarios_novos', { p_desde: desde });
  comNovos = location.hash.startsWith('#comentarios') ? 0 : Number(data) || 0;
  const item = $('#menu a[href="#comentarios"]');
  if (item) { item.querySelector('.menu-bolha')?.remove(); if (comNovos) item.insertAdjacentHTML('beforeend', `<em class="menu-bolha bolha-com">${comNovos > 99 ? '99+' : comNovos}</em>`); }
}
async function atualizarSino() {
  atualizarComentariosNovos().catch(() => {});
  if (!ehAdmin()) return;
  const { count } = await sb.from('moderacao').select('id', { count: 'exact', head: true }).eq('status', 'pendente');
  const b = $('#badge'); b.textContent = count > 99 ? '99+' : count; b.classList.toggle('hidden', !count);
  // mesma contagem numa bolinha no item Moderado do menu
  pendentesMod = count || 0;
  const item = $('#menu a[href="#moderado"]');
  if (item) { item.querySelector('.menu-bolha')?.remove(); if (pendentesMod) item.insertAdjacentHTML('beforeend', `<em class="menu-bolha">${pendentesMod > 99 ? '99+' : pendentesMod}</em>`); }
}
$('#sino').onclick = () => (location.hash = 'moderado');
$('#usuario').onclick = (e) => { e.stopPropagation(); $('#dropdown').classList.toggle('hidden'); };
document.addEventListener('click', () => $('#dropdown').classList.add('hidden'));
$('#fundo-menu').onclick = () => $('#sidebar').classList.remove('aberta');

// ================= Exportar para planilha (CSV) =================
function baixarCsv(nome, linhas) {
  if (!linhas.length) return toast('Nada para exportar.');
  const cols = Object.keys(linhas[0]);
  const cel = (v) => { const t = v == null ? '' : Array.isArray(v) ? v.join(', ') : String(v); return /[;"\n]/.test(t) ? `"${t.replace(/"/g, '""')}"` : t; };
  // ponto e vírgula + BOM: abre certinho no Excel em português
  const csv = '\ufeff' + [cols.join(';'), ...linhas.map((l) => cols.map((c) => cel(l[c])).join(';'))].join('\n');
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
  a.download = `${nome}-${new Date().toISOString().slice(0, 10)}.csv`; a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 2000);
  toast(`${linhas.length} linha(s) exportadas 📄`);
}
async function exportarTudo(tabela, campos, nome, filtro = (q) => q) {
  const todas = [];
  for (let de = 0; ; de += 1000) {
    const { data, error } = await filtro(sb.from(tabela).select(campos)).range(de, de + 999);
    if (erro(error)) return;
    todas.push(...data); if (data.length < 1000) break;
  }
  baixarCsv(nome, todas);
}

// ================= Busca rápida (Ctrl+K) =================
function abrirBuscaRapida() {
  if (!usuarioAtual) return;
  $('#modal-box').innerHTML = `<div class="br-campo"><i data-lucide="search"></i><input id="br-txt" placeholder="Título da obra${ehAdmin() ? ', nome ou e-mail do leitor' : ''}…" autocomplete="off"/><kbd>Esc</kbd></div>
    <div id="br-res" class="br-res"><p class="br-dica">Digite pelo menos 2 letras ✿ <span>Enter abre o primeiro resultado</span></p></div>`;
  $('#modal-box').classList.add('modal-busca');
  $('#modal').classList.remove('hidden');
  const txt = $('#br-txt'); txt.focus();
  let tm, vez = 0;
  const buscar = async () => {
    const t = txt.value.trim().replace(/[,()"\\%*]/g, ' ').trim();
    if (t.length < 2) return;
    const minha = ++vez;
    const [{ data: obras }, { data: us }] = await Promise.all([
      sb.from('obras').select('id, titulo, capa_url, publicacao, publico').or(`titulo.ilike.%${t}%,titulo_original.ilike.%${t}%`).neq('publicacao', 'lixeira')
        .match(ehAdmin() ? {} : { criado_por: usuarioAtual.id }).order('visualizacoes', { ascending: false }).limit(8),
      ehAdmin() ? sb.from('perfis').select('id, nome, email, cargo').or(`nome.ilike.%${t}%,email.ilike.%${t}%`).limit(5) : Promise.resolve({ data: [] }),
    ]);
    if (minha !== vez || !$('#br-res')) return; // chegou uma busca mais nova
    const itens = [
      ...(obras || []).map((o) => `<a class="br-item" href="#obra/${o.id}"><img src="${esc(o.capa_url || 'assets/moti.webp')}"/>
        <span><b>${esc(o.titulo)}</b><small>Obra · ${esc(PUBLICACAO[o.publicacao]?.[0] || '')}${o.publico === 'yaoi' ? ' · 💙 Yaoi' : ''}</small></span><i data-lucide="corner-down-left"></i></a>`),
      ...(us || []).map((u) => `<a class="br-item" href="#usuarios" data-email="${esc(u.email || '')}"><span class="avatar pq" data-foto="${u.id}">${esc((u.nome || u.email || '?')[0].toUpperCase())}</span>
        <span><b>${esc(u.nome || u.email)}</b><small>Leitor · ${esc(u.email || '')} · ${esc(u.cargo)}</small></span><i data-lucide="corner-down-left"></i></a>`),
    ];
    $('#br-res').innerHTML = itens.length ? itens.join('') : '<p class="vazio">Nada encontrado.</p>';
    $$('.br-item').forEach((a) => (a.onclick = () => {
      fecharModal(); $('#modal-box').classList.remove('modal-busca');
      if (a.dataset.email !== undefined) setTimeout(() => { const b = $('#busca'); if (b) { b.value = a.dataset.email; b.dispatchEvent(new Event('input')); } }, 400);
    }));
  };
  txt.oninput = () => { clearTimeout(tm); tm = setTimeout(buscar, 250); };
  txt.onkeydown = (e) => { if (e.key === 'Enter') $('.br-item')?.click(); };
}
$('#busca-rapida').onclick = abrirBuscaRapida;
document.addEventListener('keydown', (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k' && !$('#tela-app').classList.contains('hidden')) { e.preventDefault(); abrirBuscaRapida(); }
});

// ================= Detalhes gerais =================
// imagem quebrada (capa apagada, link fora do ar): mostra o mochi no lugar do ícone de erro
document.addEventListener('error', (e) => {
  const img = e.target;
  if (img.tagName === 'IMG' && !img.dataset.caiu && !img.closest('#tela-login')) { img.dataset.caiu = '1'; img.src = 'assets/moti.webp'; img.classList.add('img-caiu'); }
}, true);
// botão "voltar ao topo" nas páginas compridas
document.body.insertAdjacentHTML('beforeend', '<button type="button" class="ao-topo" id="ao-topo" aria-label="Voltar ao topo"><i data-lucide="arrow-up"></i></button>');
$('#ao-topo').onclick = () => window.scrollTo({ top: 0, behavior: 'smooth' });
let topoMostrando = false, topoRolado = false;
window.addEventListener('scroll', () => {
  // barra do topo ganha fundo quando a página rola por baixo dela
  const rolado = scrollY > 12;
  if (rolado !== topoRolado) { topoRolado = rolado; document.body.classList.toggle('rolou', rolado); }
  const mostrar = scrollY > 900;
  if (mostrar !== topoMostrando) { topoMostrando = mostrar; $('#ao-topo').classList.toggle('mostrar', mostrar); }
}, { passive: true });

// ================= Início =================
petalas();
try { $('#data-hoje').textContent = new Date().toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'short' }) + ' ✿'; } catch (_) {}
setInterval(() => { if (!document.hidden && usuarioAtual) atualizarSino(); }, 60000);
sb.auth.onAuthStateChange((ev) => { if (ev === 'SIGNED_OUT') mostrarLogin(); });
checarSessao();
