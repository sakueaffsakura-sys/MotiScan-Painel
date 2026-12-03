// MotiScan — Painel Admin (Supabase)
const { SUPABASE_URL, SUPABASE_ANON_KEY } = window.MOTI_CONFIG;
const sb = supabase.createClient(SUPABASE_URL, SUPABASE_ANON_KEY);
const $ = (s) => document.querySelector(s);
const $$ = (s) => document.querySelectorAll(s);
const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const curto = (v, n = 80) => { const s = String(v ?? ''); return esc(s.length > n ? s.slice(0, n) + '…' : s); };
const data = (d) => (d ? new Date(d).toLocaleDateString('pt-BR') : '—');
let categorias = [];
let usuarioAtual = null;

const MENU = [
  ['painel', 'Painel', 'house'], ['obras', 'Obras', 'book-open'], ['usuarios', 'Usuários', 'users'],
  ['categorias', 'Categorias', 'tag'], ['anuncios', 'Anúncios', 'megaphone'], ['ads', 'Ads Unity', 'box'],
  ['moderado', 'Moderado', 'shield-check'], ['config', 'Configuração', 'settings'],
];
const STATUS_OBRA = { em_andamento: 'Em andamento', completo: 'Completo', hiato: 'Hiato' };

// ================= Utilidades =================
function toast(msg) {
  const t = $('#toast'); t.textContent = msg; t.classList.add('ver');
  clearTimeout(t._t); t._t = setTimeout(() => t.classList.remove('ver'), 2600);
}
function erro(e) { if (e) { toast('Erro: ' + e.message); return true; } return false; }
function petalas() {
  const box = $('#petalas');
  for (let i = 0; i < 14; i++) {
    const p = document.createElement('i'); p.className = 'petala';
    p.style.left = Math.random() * 110 + '%';
    p.style.animationDuration = 8 + Math.random() * 10 + 's';
    p.style.animationDelay = -Math.random() * 15 + 's';
    box.appendChild(p);
  }
}
function cabecalho(titulo, desc, botao = '') {
  return `<div class="cab"><div><h1 class="titulo">${titulo}</h1><p class="desc">${desc}</p></div>${botao}</div>`;
}
async function upload(arquivo, pasta) {
  const nome = `${pasta}/${Date.now()}-${Math.random().toString(36).slice(2, 7)}-${arquivo.name.replace(/[^\w.-]/g, '_')}`;
  const { error } = await sb.storage.from('midia').upload(nome, arquivo);
  if (error) throw error;
  return sb.storage.from('midia').getPublicUrl(nome).data.publicUrl;
}

// ---------- Modal com formulário ----------
// campos: {k, l, t: text|textarea|select|bool|categoria|imagem|numero, op, req}
function campoHtml(c, v) {
  const val = v ?? '';
  switch (c.t) {
    case 'bool': return `<label class="check"><input type="checkbox" name="${c.k}" ${v ?? c.padrao ?? true ? 'checked' : ''}/> ${c.l}</label>`;
    case 'textarea': return `<label>${c.l}<textarea name="${c.k}" rows="3">${esc(val)}</textarea></label>`;
    case 'select': return `<label>${c.l}<select name="${c.k}">${c.op.map(([o, n]) => `<option value="${o}" ${o === val ? 'selected' : ''}>${n}</option>`).join('')}</select></label>`;
    case 'categoria': return `<label>${c.l}<select name="${c.k}"><option value="">—</option>${categorias.map((o) => `<option value="${o.id}" ${o.id === v ? 'selected' : ''}>${esc(o.nome)}</option>`).join('')}</select></label>`;
    case 'imagem': return `<label>${c.l}<div class="up"><img class="prev" src="${esc(val)}" ${val ? '' : 'hidden'}/>
      <input type="file" accept="image/*" data-img="${c.k}"/><input name="${c.k}" value="${esc(val)}" placeholder="ou cole uma URL"/></div></label>`;
    case 'numero': return `<label>${c.l}<input type="number" step="any" name="${c.k}" value="${esc(val)}" ${c.req ? 'required' : ''}/></label>`;
    default: return `<label>${c.l}<input name="${c.k}" value="${esc(val)}" ${c.req ? 'required' : ''}/></label>`;
  }
}
function formulario({ titulo, campos, valores = {}, pasta = 'geral', extra = '', aoSalvar }) {
  $('#modal-box').innerHTML = `<h3>${titulo}</h3><form id="form-reg">${campos.map((c) => campoHtml(c, valores[c.k])).join('')}${extra}
    <div class="modal-acoes"><button type="button" class="btn" id="cancelar">Cancelar</button>
    <button class="btn btn-primario" id="salvar">Salvar</button></div></form>`;
  $('#modal').classList.remove('hidden');
  $('#cancelar').onclick = fecharModal;
  $$('[data-img]').forEach((inp) => (inp.onchange = () => {
    const prev = inp.parentElement.querySelector('.prev');
    if (inp.files[0]) { prev.src = URL.createObjectURL(inp.files[0]); prev.hidden = false; }
  }));
  $('#form-reg').onsubmit = async (e) => {
    e.preventDefault();
    const f = e.target; const btn = $('#salvar'); btn.disabled = true; btn.textContent = 'Salvando…';
    try {
      const dados = {};
      for (const c of campos) {
        const el = f.elements[c.k];
        if (c.t === 'bool') dados[c.k] = el.checked;
        else if (c.t === 'categoria') dados[c.k] = el.value ? Number(el.value) : null;
        else if (c.t === 'numero') dados[c.k] = el.value === '' ? null : Number(el.value);
        else if (c.t === 'imagem') {
          const arq = f.querySelector(`[data-img="${c.k}"]`).files[0];
          dados[c.k] = arq ? await upload(arq, pasta) : el.value.trim() || null;
        } else dados[c.k] = el.value.trim() || null;
      }
      const ok = await aoSalvar(dados, f);
      if (ok !== false) { fecharModal(); toast('Salvo! 🌸'); }
    } catch (e2) { toast('Erro: ' + e2.message); }
    btn.disabled = false; btn.textContent = 'Salvar';
  };
}
function fecharModal() { $('#modal').classList.add('hidden'); $('#modal-box').classList.remove('largo'); }
$('#modal').addEventListener('click', (e) => { if (e.target.id === 'modal') fecharModal(); });

async function excluir(tabela, campo, valor, depois) {
  if (!confirm('Tem certeza que quer excluir?')) return;
  const { error } = await sb.from(tabela).delete().eq(campo, valor);
  if (erro(error)) return;
  toast('Excluído!'); depois();
}

// ================= Autenticação =================
async function checarSessao() {
  const { data: { session } } = await sb.auth.getSession();
  if (!session) return mostrarLogin();
  const { data: perfil } = await sb.from('perfis').select('nome, cargo').eq('id', session.user.id).maybeSingle();
  if (!perfil || perfil.cargo !== 'admin') {
    await sb.auth.signOut();
    return mostrarLogin('Esta conta não tem permissão de administrador.');
  }
  usuarioAtual = session.user;
  $('#user-nome').textContent = perfil.nome || session.user.email;
  $('#avatar').textContent = (perfil.nome || session.user.email)[0].toUpperCase();
  $('#tela-login').classList.add('hidden');
  $('#tela-app').classList.remove('hidden');
  await carregarCategorias();
  navegar();
}
function mostrarLogin(msg = '') {
  $('#tela-app').classList.add('hidden');
  $('#tela-login').classList.remove('hidden');
  $('#login-erro').textContent = msg;
}
$('#form-login').addEventListener('submit', async (e) => {
  e.preventDefault();
  const btn = $('#btn-entrar'); btn.disabled = true; btn.textContent = 'Entrando…';
  const { error } = await sb.auth.signInWithPassword({ email: $('#login-email').value, password: $('#login-senha').value });
  btn.disabled = false; btn.textContent = 'Entrar';
  if (error) return ($('#login-erro').textContent = 'E-mail ou senha incorretos.');
  checarSessao();
});
$('#btn-sair').addEventListener('click', async () => { await sb.auth.signOut(); mostrarLogin(); });
async function carregarCategorias() {
  const { data: d } = await sb.from('categorias').select('id, nome').order('nome');
  categorias = d || [];
}

// ================= Navegação =================
const PAGINAS = {
  painel: paginaPainel, obras: paginaObras, obra: paginaObra, usuarios: paginaUsuarios,
  categorias: paginaCategorias, anuncios: paginaAnuncios, ads: paginaAds,
  moderado: paginaModerado, config: paginaConfig,
};
function navegar() {
  const [rota, param] = (location.hash.slice(1) || 'painel').split('/');
  const menuAtivo = rota === 'obra' ? 'obras' : rota;
  $('#menu').innerHTML = MENU.map(([id, n, ic]) =>
    `<a href="#${id}" class="${id === menuAtivo ? 'ativo' : ''}"><i data-lucide="${ic}"></i>${n}</a>`).join('');
  $('#sidebar').classList.remove('aberta');
  window.scrollTo(0, 0);
  (PAGINAS[rota] || paginaPainel)(param);
  atualizarSino();
}
const recarregar = () => navegar();
window.addEventListener('hashchange', () => { if (!$('#tela-app').classList.contains('hidden')) navegar(); });
$('#menu-btn').addEventListener('click', () => $('#sidebar').classList.toggle('aberta'));

// ================= 1. PAINEL =================
async function paginaPainel() {
  const cards = [
    ['obras', 'Obras', 'book-open', '#b26cf0', 'rgba(178,108,240,.3)', 'linear-gradient(90deg,#c27bff,#8f4ce0)'],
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
    <div class="cab"><div><h1 class="titulo">Painel</h1>
      <p class="desc">Gerencie as obras, usuários, categorias, anúncios, Ads Unity, moderado e as configurações do site.</p></div>
      <img src="assets/moti.webp" class="moti-cab" alt=""/></div>
    <div class="stats">${cards.map(([t, n, ic, cor, fundo, barra]) => `
      <div class="stat"><div class="bola" style="background:${fundo};color:${cor};box-shadow:0 0 18px ${fundo}"><i data-lucide="${ic}"></i></div>
        <div style="flex:1"><div class="rot">${n}</div><div class="num" id="n-${t}">…</div>
        <div class="barra"><i id="b-${t}" style="background:${barra}"></i></div></div></div>`).join('')}
    </div>
    <div class="caixa"><div class="ondas" aria-hidden="true"></div>
      <h2><i data-lucide="zap"></i> Ações Rápidas</h2>
      <div class="acoes">${acoes.map(([a, n, ic, mais]) => `
        <button class="acao" data-acao="${a}"><span class="ic"><i data-lucide="${ic}"></i>${mais ? '<i data-lucide="plus" class="mais"></i>' : ''}</span>${n}</button>`).join('')}
      </div></div>
    <div class="duas">
      <div class="caixa"><h2><i data-lucide="sparkles"></i> Últimas obras</h2><div id="ultimas" class="lista"><p class="vazio">Carregando…</p></div></div>
      <div class="caixa"><h2><i data-lucide="shield-alert"></i> Aguardando moderação</h2><div id="pendentes" class="lista"><p class="vazio">Carregando…</p></div></div>
    </div>`;
  const novos = { obra: () => formObra(), cat: () => formCategoria(), anuncio: () => formAnuncio() };
  $$('[data-acao]').forEach((b) => (b.onclick = () => {
    const [tipo, alvo] = b.dataset.acao.split(':');
    tipo === 'ir' ? (location.hash = alvo) : novos[alvo]();
  }));

  const contagens = await Promise.all(cards.map(([t]) => sb.from(t).select('*', { count: 'exact', head: true }).then((r) => r.count ?? 0)));
  const maior = Math.max(...contagens, 1);
  cards.forEach(([t], i) => {
    const el = $('#n-' + t); if (el) el.textContent = contagens[i].toLocaleString('pt-BR');
    const b = $('#b-' + t); if (b) b.style.width = (35 + 60 * Math.log(contagens[i] + 1) / Math.log(maior + 1)) + '%';
  });
  const { data: ult } = await sb.from('obras').select('id, titulo, capa_url, created_at').order('created_at', { ascending: false }).limit(5);
  $('#ultimas').innerHTML = ult?.length ? ult.map((o) => `<a class="item" href="#obra/${o.id}">
      <img src="${esc(o.capa_url || 'assets/moti.webp')}"/><div><b>${esc(o.titulo)}</b><small>${data(o.created_at)}</small></div></a>`).join('')
    : '<p class="vazio">Nenhuma obra ainda 🌸</p>';
  const { data: pend } = await sb.from('moderacao').select('id, tipo, conteudo, autor').eq('status', 'pendente').order('created_at', { ascending: false }).limit(5);
  $('#pendentes').innerHTML = pend?.length ? pend.map((m) => `<a class="item" href="#moderado">
      <span class="tag">${esc(m.tipo)}</span><div><b>${curto(m.conteudo, 60)}</b><small>${esc(m.autor || 'anônimo')}</small></div></a>`).join('')
    : '<p class="vazio">Tudo limpo por aqui ✨</p>';
}

// ================= 2. OBRAS =================
function formObra(o = null) {
  formulario({
    titulo: o ? 'Editar obra' : 'Nova obra', valores: o || {}, pasta: 'capas',
    campos: [
      { k: 'titulo', l: 'Título', req: true }, { k: 'autor', l: 'Autor(a)' },
      { k: 'descricao', l: 'Sinopse', t: 'textarea' }, { k: 'capa_url', l: 'Capa', t: 'imagem' },
      { k: 'categoria_id', l: 'Categoria', t: 'categoria' },
      { k: 'status', l: 'Status', t: 'select', op: Object.entries(STATUS_OBRA) },
      { k: 'destaque', l: 'Destaque na página inicial', t: 'bool', padrao: false },
    ],
    aoSalvar: async (d) => {
      const { error } = o ? await sb.from('obras').update(d).eq('id', o.id) : await sb.from('obras').insert(d);
      if (erro(error)) return false;
      location.hash.startsWith('#obra') || location.hash === '#obras' ? recarregar() : (location.hash = 'obras');
    },
  });
}
async function paginaObras() {
  $('#pagina').innerHTML = `${cabecalho('Obras', 'Todas as obras da scan. Clique numa obra para ver e enviar capítulos.', '<span class="barra-topo" style="margin:0"><button class="btn" id="importar"><i data-lucide="download"></i> Importar do AniList</button><button class="btn btn-primario" id="nova">+ Nova obra</button></span>')}
    <div class="caixa"><div class="barra-topo">
      <input id="busca" placeholder="Buscar por título…"/>
      <select id="f-cat"><option value="">Todas as categorias</option>${categorias.map((c) => `<option value="${c.id}">${esc(c.nome)}</option>`).join('')}</select>
      <select id="f-status"><option value="">Todos os status</option>${Object.entries(STATUS_OBRA).map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}</select>
    </div><div id="grade" class="grade"><p class="vazio">Carregando…</p></div></div>`;
  $('#nova').onclick = () => formObra();
  $('#importar').onclick = () => abrirAniList();
  let tm;
  const filtrar = async () => {
    let q = sb.from('obras').select('*').order('created_at', { ascending: false }).limit(300);
    const b = $('#busca').value.trim(), c = $('#f-cat').value, s = $('#f-status').value;
    if (b) q = q.ilike('titulo', `%${b}%`);
    if (c) q = q.eq('categoria_id', c);
    if (s) q = q.eq('status', s);
    const { data: obras, error } = await q;
    if (error) return ($('#grade').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    $('#grade').innerHTML = obras.length ? obras.map((o) => `
      <div class="obra-card"><a href="#obra/${o.id}"><img src="${esc(o.capa_url || 'assets/moti.webp')}"/>
        ${o.destaque ? '<span class="selo"><i data-lucide="star"></i></span>' : ''}
        <b>${esc(o.titulo)}</b><small>${esc(categorias.find((c2) => c2.id === o.categoria_id)?.nome || 'Sem categoria')} · ${STATUS_OBRA[o.status]}</small></a>
        <div class="mini"><button class="btn" data-ed="${o.id}">Editar</button><button class="btn btn-perigo" data-del="${o.id}"><i data-lucide="trash-2"></i></button></div></div>`).join('')
      : '<p class="vazio">Nenhuma obra encontrada 🌸</p>';
    $$('[data-ed]').forEach((b2) => (b2.onclick = () => formObra(obras.find((o) => o.id == b2.dataset.ed))));
    $$('[data-del]').forEach((b2) => (b2.onclick = () => excluir('obras', 'id', b2.dataset.del, filtrar)));
  };
  $('#busca').oninput = () => { clearTimeout(tm); tm = setTimeout(filtrar, 400); };
  $('#f-cat').onchange = filtrar; $('#f-status').onchange = filtrar;
  filtrar();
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
    tag: $('#ani-shoujo').checked ? ['Shoujo'] : undefined,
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
        <img src="${esc(m.coverImage.large)}" loading="lazy"/>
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
      <label class="check" style="margin:0"><input type="checkbox" id="ani-shoujo" checked/> Só shoujo</label>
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
  $('#ani-pais').onchange = nova; $('#ani-shoujo').onchange = nova;
  $('#ani-ant').onclick = () => { aniPagina--; buscarAniList(); };
  $('#ani-prox').onclick = () => { aniPagina++; buscarAniList(); };
  $('#ani-importar').onclick = async (e) => {
    const sel = [...$$('[data-ani]:checked')].map((c) => aniResultados[c.dataset.ani]);
    if (!sel.length) return toast('Marque pelo menos uma obra.');
    e.target.disabled = true; await importarAniList(sel); e.target.disabled = false;
  };
  buscarAniList();
}

// ---------- 2b. Obra + capítulos ----------
async function paginaObra(id) {
  const { data: o, error } = await sb.from('obras').select('*').eq('id', id).maybeSingle();
  if (error || !o) return ($('#pagina').innerHTML = '<p class="vazio">Obra não encontrada.</p>');
  $('#pagina').innerHTML = `<a href="#obras" class="voltar"><i data-lucide="arrow-left"></i> Voltar para Obras</a>
    <div class="caixa obra-det">
      <img src="${esc(o.capa_url || 'assets/moti.webp')}"/>
      <div><h1 class="titulo sem-flor">${esc(o.titulo)}</h1>
        <p class="desc">${esc(o.autor || 'Autor desconhecido')} · ${esc(categorias.find((c) => c.id === o.categoria_id)?.nome || 'Sem categoria')} · <span class="tag">${STATUS_OBRA[o.status]}</span></p>
        <p>${esc(o.descricao || 'Sem sinopse.')}</p>
        <div class="barra-topo" style="margin-top:14px"><button class="btn" id="ed">Editar obra</button>
        <button class="btn btn-primario" id="novo-cap">+ Novo capítulo</button></div></div>
    </div>
    <div class="caixa"><h2><i data-lucide="library"></i> Capítulos</h2><div id="caps" class="tabela-wrap"><p class="vazio">Carregando…</p></div></div>`;
  $('#ed').onclick = () => formObra(o);
  $('#novo-cap').onclick = () => formCapitulo(o);
  const { data: caps } = await sb.from('capitulos').select('*').eq('obra_id', id).order('numero', { ascending: false });
  $('#caps').innerHTML = caps?.length ? `<table><thead><tr><th>Nº</th><th>Título</th><th>Páginas</th><th>Data</th><th></th></tr></thead><tbody>
    ${caps.map((c) => `<tr><td><b>${c.numero}</b></td><td>${esc(c.titulo || '—')}</td><td>${c.paginas.length}</td><td>${data(c.created_at)}</td>
      <td class="nowrap"><button class="btn" data-ver="${c.id}">Ver</button><button class="btn" data-ed="${c.id}">Editar</button>
      <button class="btn btn-perigo" data-del="${c.id}"><i data-lucide="trash-2"></i></button></td></tr>`).join('')}</tbody></table>`
    : '<p class="vazio">Nenhum capítulo ainda. Envie o primeiro! 🌸</p>';
  const acha = (b) => caps.find((c) => c.id == b.dataset.ver || c.id == b.dataset.ed);
  $$('[data-ver]').forEach((b) => (b.onclick = () => verCapitulo(acha(b))));
  $$('#caps [data-ed]').forEach((b) => (b.onclick = () => formCapitulo(o, acha(b))));
  $$('#caps [data-del]').forEach((b) => (b.onclick = () => excluir('capitulos', 'id', b.dataset.del, recarregar)));
}
function formCapitulo(obra, cap = null) {
  formulario({
    titulo: cap ? `Editar capítulo ${cap.numero}` : `Novo capítulo — ${esc(obra.titulo)}`, valores: cap || {},
    campos: [{ k: 'numero', l: 'Número', t: 'numero', req: true }, { k: 'titulo', l: 'Título (opcional)' }],
    extra: `<label>${cap ? 'Substituir páginas (opcional)' : 'Páginas'} — selecione todas as imagens, em ordem de nome
      <input type="file" accept="image/*" multiple id="pags" ${cap ? '' : 'required'}/></label><p id="prog" class="desc"></p>`,
    aoSalvar: async (d) => {
      const arqs = [...$('#pags').files].sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true }));
      if (arqs.length) {
        d.paginas = [];
        for (const [i, a] of arqs.entries()) {
          $('#prog').textContent = `Enviando página ${i + 1} de ${arqs.length}…`;
          d.paginas.push(await upload(a, `obras/${obra.id}/cap-${d.numero}`));
        }
      }
      d.obra_id = obra.id;
      const { error } = cap ? await sb.from('capitulos').update(d).eq('id', cap.id) : await sb.from('capitulos').insert(d);
      if (erro(error)) return false;
      recarregar();
    },
  });
}
function verCapitulo(c) {
  $('#modal-box').innerHTML = `<h3>Capítulo ${c.numero}${c.titulo ? ' — ' + esc(c.titulo) : ''}</h3>
    <div class="leitor">${c.paginas.map((p) => `<img src="${esc(p)}" loading="lazy"/>`).join('') || '<p class="vazio">Sem páginas.</p>'}</div>
    <div class="modal-acoes"><button class="btn" id="cancelar">Fechar</button></div>`;
  $('#modal').classList.remove('hidden');
  $('#cancelar').onclick = fecharModal;
}

// ================= 3. USUÁRIOS =================
async function paginaUsuarios() {
  $('#pagina').innerHTML = `${cabecalho('Usuários', 'Contas cadastradas no site. Novas contas entram pelo cadastro (Supabase Auth); aqui você define cargos e bane.')}
    <div class="caixa"><div class="barra-topo">
      <input id="busca" placeholder="Buscar por nome ou e-mail…"/>
      <select id="f-cargo"><option value="">Todos os cargos</option><option>admin</option><option>moderador</option><option>leitor</option></select>
    </div><div id="tab" class="tabela-wrap"><p class="vazio">Carregando…</p></div></div>`;
  let tm;
  const filtrar = async () => {
    let q = sb.from('perfis').select('*').order('created_at', { ascending: false }).limit(300);
    const b = $('#busca').value.trim(), c = $('#f-cargo').value;
    if (b) q = q.or(`nome.ilike.%${b}%,email.ilike.%${b}%`);
    if (c) q = q.eq('cargo', c);
    const { data: us, error } = await q;
    if (error) return ($('#tab').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
    $('#tab').innerHTML = us.length ? `<table><thead><tr><th>Usuário</th><th>Cargo</th><th>Desde</th><th>Situação</th><th></th></tr></thead><tbody>
      ${us.map((u) => `<tr><td><div class="pessoa"><div class="avatar pq">${esc((u.nome || u.email || '?')[0].toUpperCase())}</div>
          <div><b>${esc(u.nome || '—')}</b><small>${esc(u.email || '')}</small></div></div></td>
        <td><select data-cargo="${u.id}" ${u.id === usuarioAtual.id ? 'disabled' : ''}>${['leitor', 'moderador', 'admin'].map((c2) => `<option ${c2 === u.cargo ? 'selected' : ''}>${c2}</option>`).join('')}</select></td>
        <td>${data(u.created_at)}</td><td>${u.banido ? '<span class="tag vermelha">Banido</span>' : '<span class="tag">Ativo</span>'}</td>
        <td class="nowrap"><button class="btn" data-nome="${u.id}">Renomear</button>
        ${u.id === usuarioAtual.id ? '' : `<button class="btn ${u.banido ? '' : 'btn-perigo'}" data-ban="${u.id}">${u.banido ? 'Desbanir' : 'Banir'}</button>`}</td></tr>`).join('')}
      </tbody></table>` : '<p class="vazio">Nenhum usuário encontrado.</p>';
    const acha = (id) => us.find((u) => u.id === id);
    $$('[data-cargo]').forEach((s) => (s.onchange = async () => {
      if (!erro((await sb.from('perfis').update({ cargo: s.value }).eq('id', s.dataset.cargo)).error)) toast('Cargo atualizado!');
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
  $('#busca').oninput = () => { clearTimeout(tm); tm = setTimeout(filtrar, 400); };
  $('#f-cargo').onchange = filtrar;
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
  $('#pagina').innerHTML = `${cabecalho('Categorias', 'Gêneros usados para organizar as obras.', '<button class="btn btn-primario" id="nova">+ Nova categoria</button>')}
    <div class="caixa"><div id="cats" class="chips"><p class="vazio">Carregando…</p></div></div>`;
  $('#nova').onclick = () => formCategoria();
  await carregarCategorias();
  const { data: obras } = await sb.from('obras').select('categoria_id');
  const conta = {}; (obras || []).forEach((o) => (conta[o.categoria_id] = (conta[o.categoria_id] || 0) + 1));
  $('#cats').innerHTML = categorias.length ? categorias.map((c) => `<div class="chip"><span><i data-lucide="tag"></i> <b>${esc(c.nome)}</b> <small>${conta[c.id] || 0} obras</small></span>
      <span><button class="btn" data-ed="${c.id}"><i data-lucide="pencil"></i></button><button class="btn btn-perigo" data-del="${c.id}"><i data-lucide="trash-2"></i></button></span></div>`).join('')
    : '<p class="vazio">Nenhuma categoria ainda 🌸</p>';
  $$('[data-ed]').forEach((b) => (b.onclick = () => formCategoria(categorias.find((c) => c.id == b.dataset.ed))));
  $$('[data-del]').forEach((b) => (b.onclick = () => excluir('categorias', 'id', b.dataset.del, async () => { await carregarCategorias(); recarregar(); })));
}

// ================= 5. ANÚNCIOS =================
const POSICOES = [['topo', 'Topo do site'], ['lateral', 'Lateral'], ['leitor', 'Dentro do leitor'], ['popup', 'Pop-up']];
function formAnuncio(a = null) {
  formulario({
    titulo: a ? 'Editar anúncio' : 'Novo anúncio', valores: a || {}, pasta: 'anuncios',
    campos: [
      { k: 'titulo', l: 'Título', req: true }, { k: 'link', l: 'Link de destino' },
      { k: 'imagem_url', l: 'Imagem / banner', t: 'imagem' },
      { k: 'posicao', l: 'Posição', t: 'select', op: POSICOES }, { k: 'ativo', l: 'Ativo', t: 'bool' },
    ],
    aoSalvar: async (d) => {
      const { error } = a ? await sb.from('anuncios').update(d).eq('id', a.id) : await sb.from('anuncios').insert(d);
      if (erro(error)) return false;
      location.hash === '#anuncios' ? recarregar() : (location.hash = 'anuncios');
    },
  });
}
async function paginaAnuncios() {
  $('#pagina').innerHTML = `${cabecalho('Anúncios', 'Banners e avisos exibidos no site.', '<button class="btn btn-primario" id="novo">+ Novo anúncio</button>')}
    <div id="ans" class="grade-anuncios"><p class="vazio">Carregando…</p></div>`;
  $('#novo').onclick = () => formAnuncio();
  const { data: ans } = await sb.from('anuncios').select('*').order('created_at', { ascending: false });
  $('#ans').innerHTML = ans?.length ? ans.map((a) => `<div class="caixa anuncio ${a.ativo ? '' : 'off'}">
      ${a.imagem_url ? `<img src="${esc(a.imagem_url)}"/>` : '<div class="sem-img"><i data-lucide="megaphone"></i></div>'}
      <b>${esc(a.titulo)}</b><small>${esc(POSICOES.find((p) => p[0] === a.posicao)?.[1] || a.posicao)} · ${a.link ? `<a href="${esc(a.link)}" target="_blank" rel="noopener">link</a>` : 'sem link'}</small>
      <div class="mini"><label class="check"><input type="checkbox" data-on="${a.id}" ${a.ativo ? 'checked' : ''}/> Ativo</label>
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
  $('#pagina').innerHTML = `${cabecalho('Ads Unity', 'Game IDs e placements do Unity Ads usados pelo app.', '<button class="btn btn-primario" id="novo">+ Novo placement</button>')}
    <div class="caixa"><div id="tab" class="tabela-wrap"><p class="vazio">Carregando…</p></div></div>`;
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
  const { data: ads } = await sb.from('ads_unity').select('*').order('created_at', { ascending: false });
  $('#tab').innerHTML = ads?.length ? `<table><thead><tr><th>Game ID</th><th>Placement</th><th>Tipo</th><th>Ativo</th><th>Teste</th><th></th></tr></thead><tbody>
    ${ads.map((a) => `<tr><td><code>${esc(a.game_id)}</code></td><td><code>${esc(a.placement_id)}</code></td>
      <td><span class="tag">${TIPOS_AD.find((t) => t[0] === a.tipo)?.[1]}</span></td>
      <td><input type="checkbox" class="sw" data-campo="ativo" data-id="${a.id}" ${a.ativo ? 'checked' : ''}/></td>
      <td><input type="checkbox" class="sw" data-campo="modo_teste" data-id="${a.id}" ${a.modo_teste ? 'checked' : ''}/></td>
      <td class="nowrap"><button class="btn" data-ed="${a.id}">Editar</button><button class="btn btn-perigo" data-del="${a.id}"><i data-lucide="trash-2"></i></button></td></tr>`).join('')}
    </tbody></table>` : '<p class="vazio">Nenhum placement cadastrado 🎮</p>';
  $$('.sw').forEach((c) => (c.onchange = async () => {
    if (!erro((await sb.from('ads_unity').update({ [c.dataset.campo]: c.checked }).eq('id', c.dataset.id)).error)) toast('Atualizado!');
  }));
  $$('[data-ed]').forEach((b) => (b.onclick = () => form(ads.find((a) => a.id == b.dataset.ed))));
  $$('[data-del]').forEach((b) => (b.onclick = () => excluir('ads_unity', 'id', b.dataset.del, recarregar)));
}

// ================= 7. MODERADO =================
async function paginaModerado(aba = 'pendente') {
  const abas = [['pendente', 'Pendentes', 'clock'], ['aprovado', 'Aprovados', 'circle-check'], ['removido', 'Removidos', 'ban']];
  $('#pagina').innerHTML = `${cabecalho('Moderado', 'Comentários e denúncias enviados pelos leitores.')}
    <div class="abas">${abas.map(([k, n, ic]) => `<button class="aba ${k === aba ? 'ativa' : ''}" data-aba="${k}"><i data-lucide="${ic}"></i>${n} <span id="c-${k}"></span></button>`).join('')}</div>
    <div id="itens" class="lista"><p class="vazio">Carregando…</p></div>`;
  $$('[data-aba]').forEach((b) => (b.onclick = () => paginaModerado(b.dataset.aba)));
  abas.forEach(async ([k]) => {
    const { count } = await sb.from('moderacao').select('*', { count: 'exact', head: true }).eq('status', k);
    const el = $('#c-' + k); if (el) el.textContent = `(${count ?? 0})`;
  });
  const { data: itens } = await sb.from('moderacao').select('*, obras(titulo)').eq('status', aba).order('created_at', { ascending: false }).limit(100);
  $('#itens').innerHTML = itens?.length ? itens.map((m) => `<div class="caixa mod">
      <div class="mod-topo"><span class="tag">${esc(m.tipo)}</span><small>${esc(m.autor || 'anônimo')} · ${data(m.created_at)}${m.obras ? ' · ' + esc(m.obras.titulo) : ''}</small></div>
      <p>${esc(m.conteudo || '')}</p>
      <div class="mini">${aba !== 'aprovado' ? `<button class="btn" data-st="aprovado" data-id="${m.id}"><i data-lucide="circle-check"></i> Aprovar</button>` : ''}
        ${aba !== 'removido' ? `<button class="btn btn-perigo" data-st="removido" data-id="${m.id}"><i data-lucide="ban"></i> Remover</button>` : ''}
        ${aba !== 'pendente' ? `<button class="btn" data-st="pendente" data-id="${m.id}"><i data-lucide="undo-2"></i> Voltar p/ pendente</button>` : ''}
        <button class="btn btn-ghost" data-del="${m.id}"><i data-lucide="trash-2"></i> Apagar</button></div></div>`).join('')
    : '<div class="caixa"><p class="vazio">Nada aqui ✨</p></div>';
  $$('[data-st]').forEach((b) => (b.onclick = async () => {
    if (!erro((await sb.from('moderacao').update({ status: b.dataset.st }).eq('id', b.dataset.id)).error)) { toast('Feito!'); paginaModerado(aba); }
  }));
  $$('[data-del]').forEach((b) => (b.onclick = () => excluir('moderacao', 'id', b.dataset.del, () => paginaModerado(aba))));
}

// ================= 8. CONFIGURAÇÃO =================
const CONFIGS = [
  { k: 'nome_site', l: 'Nome do site', padrao: 'MotiScan' },
  { k: 'slogan', l: 'Slogan', padrao: 'Scan de Shoujo' },
  { k: 'logo_url', l: 'Logo', t: 'imagem' },
  { k: 'aviso_global', l: 'Aviso no topo do site', t: 'textarea' },
  { k: 'discord', l: 'Link do Discord' }, { k: 'instagram', l: 'Link do Instagram' },
  { k: 'apoio', l: 'Link de apoio (Pix, Ko-fi…)' },
  { k: 'manutencao', l: 'Site em manutenção', t: 'bool', padrao: false },
];
async function paginaConfig() {
  $('#pagina').innerHTML = `${cabecalho('Configuração', 'Configurações gerais do site.')}<div class="caixa" id="cfg"><p class="vazio">Carregando…</p></div>`;
  const { data: linhas } = await sb.from('configuracoes').select('*');
  const v = {}; (linhas || []).forEach((l) => (v[l.chave] = l.valor));
  $('#cfg').innerHTML = `<form id="form-cfg">${CONFIGS.map((c) => {
    const val = v[c.k] ?? (c.t === 'bool' ? String(c.padrao) : c.padrao ?? '');
    return campoHtml(c, c.t === 'bool' ? val === 'true' : val);
  }).join('')}<button class="btn btn-primario" id="salvar-cfg">Salvar configurações</button></form>`;
  $$('[data-img]').forEach((inp) => (inp.onchange = () => {
    const prev = inp.parentElement.querySelector('.prev');
    if (inp.files[0]) { prev.src = URL.createObjectURL(inp.files[0]); prev.hidden = false; }
  }));
  $('#form-cfg').onsubmit = async (e) => {
    e.preventDefault();
    const f = e.target; const btn = $('#salvar-cfg'); btn.disabled = true; btn.textContent = 'Salvando…';
    try {
      const linhasNovas = [];
      for (const c of CONFIGS) {
        let valor;
        if (c.t === 'bool') valor = String(f.elements[c.k].checked);
        else if (c.t === 'imagem') { const a = f.querySelector(`[data-img="${c.k}"]`).files[0]; valor = a ? await upload(a, 'site') : f.elements[c.k].value.trim(); }
        else valor = f.elements[c.k].value.trim();
        linhasNovas.push({ chave: c.k, valor });
      }
      if (!erro((await sb.from('configuracoes').upsert(linhasNovas)).error)) toast('Configurações salvas! 🌸');
    } catch (e2) { toast('Erro: ' + e2.message); }
    btn.disabled = false; btn.textContent = 'Salvar configurações';
  };
}

// ================= Ícones, sino e menu do usuário =================
let tIcones;
new MutationObserver(() => { clearTimeout(tIcones); tIcones = setTimeout(() => window.lucide && lucide.createIcons(), 30); })
  .observe(document.body, { childList: true, subtree: true });
async function atualizarSino() {
  const { count } = await sb.from('moderacao').select('*', { count: 'exact', head: true }).eq('status', 'pendente');
  const b = $('#badge'); b.textContent = count > 99 ? '99+' : count; b.classList.toggle('hidden', !count);
}
$('#sino').onclick = () => (location.hash = 'moderado');
$('#usuario').onclick = (e) => { e.stopPropagation(); $('#dropdown').classList.toggle('hidden'); };
document.addEventListener('click', () => $('#dropdown').classList.add('hidden'));
$('#fundo-menu').onclick = () => $('#sidebar').classList.remove('aberta');

// ================= Início =================
petalas();
sb.auth.onAuthStateChange((ev) => { if (ev === 'SIGNED_OUT') mostrarLogin(); });
checarSessao();
