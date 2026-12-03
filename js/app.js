// MotiScan — Painel Admin (Supabase)
const { SUPABASE_URL, SUPABASE_ANON_KEY } = window.MOTI_CONFIG;
const sb = supabase.createClient(SUPABASE_URL, SUPABASE_ANON_KEY);
const $ = (s) => document.querySelector(s);
const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

// ---------- Definição das seções (CRUD genérico) ----------
const SECOES = {
  obras: {
    nome: 'Obras', ic: '📖', tabela: 'obras', ordem: 'created_at',
    desc: 'Cadastre e edite as obras publicadas na scan.',
    colunas: ['capa_url', 'titulo', 'categoria_id', 'status'],
    campos: [
      { k: 'titulo', l: 'Título', req: true },
      { k: 'descricao', l: 'Sinopse', t: 'textarea' },
      { k: 'capa_url', l: 'URL da capa' },
      { k: 'categoria_id', l: 'Categoria', t: 'categoria' },
      { k: 'status', l: 'Status', t: 'select', op: ['em_andamento', 'completo', 'hiato'] },
    ],
  },
  usuarios: {
    nome: 'Usuários', ic: '👥', tabela: 'perfis', ordem: 'created_at', semCriar: true,
    desc: 'Usuários cadastrados. Novos usuários entram pelo Supabase Auth; aqui você define o cargo.',
    colunas: ['nome', 'email', 'cargo'],
    campos: [
      { k: 'nome', l: 'Nome' },
      { k: 'cargo', l: 'Cargo', t: 'select', op: ['leitor', 'moderador', 'admin'] },
    ],
  },
  categorias: {
    nome: 'Categorias', ic: '🏷️', tabela: 'categorias', ordem: 'nome',
    desc: 'Gêneros e categorias das obras.',
    colunas: ['nome'],
    campos: [{ k: 'nome', l: 'Nome', req: true }],
  },
  anuncios: {
    nome: 'Anúncios', ic: '📣', tabela: 'anuncios', ordem: 'created_at',
    desc: 'Banners e avisos exibidos no site.',
    colunas: ['titulo', 'link', 'ativo'],
    campos: [
      { k: 'titulo', l: 'Título', req: true },
      { k: 'link', l: 'Link' },
      { k: 'imagem_url', l: 'URL da imagem' },
      { k: 'ativo', l: 'Ativo', t: 'bool' },
    ],
  },
  ads: {
    nome: 'Ads Unity', ic: '🎮', tabela: 'ads_unity', ordem: 'created_at',
    desc: 'IDs de jogo e placements do Unity Ads.',
    colunas: ['game_id', 'placement_id', 'tipo', 'ativo'],
    campos: [
      { k: 'game_id', l: 'Game ID', req: true },
      { k: 'placement_id', l: 'Placement ID', req: true },
      { k: 'tipo', l: 'Tipo', t: 'select', op: ['banner', 'interstitial', 'rewarded'] },
      { k: 'ativo', l: 'Ativo', t: 'bool' },
    ],
  },
  moderado: {
    nome: 'Moderado', ic: '🛡️', tabela: 'moderacao', ordem: 'created_at',
    desc: 'Fila de moderação de comentários e denúncias.',
    colunas: ['tipo', 'conteudo', 'status'],
    campos: [
      { k: 'tipo', l: 'Tipo' },
      { k: 'conteudo', l: 'Conteúdo', t: 'textarea' },
      { k: 'status', l: 'Status', t: 'select', op: ['pendente', 'aprovado', 'removido'] },
    ],
  },
  config: {
    nome: 'Configuração', ic: '⚙️', tabela: 'configuracoes', ordem: 'chave', pk: 'chave',
    desc: 'Configurações gerais do site (nome, Discord, avisos…).',
    colunas: ['chave', 'valor'],
    campos: [
      { k: 'chave', l: 'Chave', req: true, fixoNaEdicao: true },
      { k: 'valor', l: 'Valor', t: 'textarea' },
    ],
  },
};
const MENU = [['painel', 'Painel', '🏠'], ...Object.entries(SECOES).map(([id, s]) => [id, s.nome, s.ic])];
let categorias = [];

// ---------- Utilidades ----------
function toast(msg) {
  const t = $('#toast'); t.textContent = msg; t.classList.add('ver');
  clearTimeout(t._t); t._t = setTimeout(() => t.classList.remove('ver'), 2600);
}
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

// ---------- Autenticação ----------
async function checarSessao() {
  const { data: { session } } = await sb.auth.getSession();
  if (!session) return mostrarLogin();
  const { data: perfil } = await sb.from('perfis').select('nome, cargo').eq('id', session.user.id).maybeSingle();
  if (!perfil || perfil.cargo !== 'admin') {
    await sb.auth.signOut();
    return mostrarLogin('Esta conta não tem permissão de administrador.');
  }
  $('#user-nome').textContent = perfil.nome || session.user.email;
  $('#avatar').textContent = (perfil.nome || session.user.email)[0].toUpperCase();
  $('#tela-login').classList.add('hidden');
  $('#tela-app').classList.remove('hidden');
  await carregarCategorias();
  navegar();
}
function mostrarLogin(erro = '') {
  $('#tela-app').classList.add('hidden');
  $('#tela-login').classList.remove('hidden');
  $('#login-erro').textContent = erro;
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

// ---------- Navegação ----------
function navegar() {
  const rota = location.hash.slice(1) || 'painel';
  $('#menu').innerHTML = MENU.map(([id, n, ic]) =>
    `<a href="#${id}" class="${id === rota ? 'ativo' : ''}"><span class="ic">${ic}</span>${n}</a>`).join('');
  $('#sidebar').classList.remove('aberta');
  rota === 'painel' || !SECOES[rota] ? paginaPainel() : paginaSecao(rota);
}
window.addEventListener('hashchange', () => { if (!$('#tela-app').classList.contains('hidden')) navegar(); });
$('#menu-btn').addEventListener('click', () => $('#sidebar').classList.toggle('aberta'));

async function carregarCategorias() {
  const { data } = await sb.from('categorias').select('id, nome').order('nome');
  categorias = data || [];
}

// ---------- Página inicial ----------
async function paginaPainel() {
  const cards = [
    ['obras', 'Obras', '📖', '#b26cf0'], ['perfis', 'Usuários', '👥', '#3fa9f5'],
    ['categorias', 'Categorias', '🏷️', '#ff9f43'], ['anuncios', 'Anúncios', '📣', '#ff5c8a'],
  ];
  $('#pagina').innerHTML = `
    <h1 class="titulo">Painel</h1>
    <p class="desc">Gerencie as obras, usuários, categorias, anúncios, Ads Unity, moderação e as configurações do site.</p>
    <div class="stats">${cards.map(([t, n, ic, cor]) => `
      <div class="stat"><div class="bola">${ic}</div>
        <div><div>${n}</div><div class="num" id="n-${t}">…</div>
        <div class="barra"><i style="background:${cor}"></i></div></div></div>`).join('')}
    </div>
    <div class="caixa"><h2>⚡ Ações Rápidas</h2><div class="acoes">
      <button class="acao" data-novo="obras"><span>📖</span>Nova Obra</button>
      <button class="acao" data-ir="usuarios"><span>👥</span>Usuários</button>
      <button class="acao" data-novo="categorias"><span>🏷️</span>Nova Categoria</button>
      <button class="acao" data-novo="anuncios"><span>📣</span>Novo Anúncio</button>
      <button class="acao" data-ir="config"><span>⚙️</span>Configurações</button>
      <button class="acao" data-ir="ads"><span>🎮</span>Ads Unity</button>
      <button class="acao" data-ir="moderado"><span>🛡️</span>Ver Moderado</button>
    </div></div>`;
  document.querySelectorAll('[data-ir]').forEach((b) => (b.onclick = () => (location.hash = b.dataset.ir)));
  document.querySelectorAll('[data-novo]').forEach((b) => (b.onclick = () => abrirForm(b.dataset.novo)));
  for (const [t] of cards) {
    const { count } = await sb.from(t).select('*', { count: 'exact', head: true });
    const el = $('#n-' + t); if (el) el.textContent = (count ?? 0).toLocaleString('pt-BR');
  }
}

// ---------- Páginas de seção ----------
function formatar(col, v) {
  if (col.endsWith('_url') && v) return `<img src="${esc(v)}" alt="" />`;
  if (col === 'categoria_id') return esc(categorias.find((c) => c.id === v)?.nome || '—');
  if (typeof v === 'boolean') return v ? '✅' : '⛔';
  if (['status', 'cargo', 'tipo'].includes(col)) return `<span class="tag">${esc(v)}</span>`;
  const s = String(v ?? '—'); return esc(s.length > 60 ? s.slice(0, 60) + '…' : s);
}

async function paginaSecao(id, busca = '') {
  const s = SECOES[id]; const pk = s.pk || 'id';
  $('#pagina').innerHTML = `
    <h1 class="titulo">${s.nome}</h1><p class="desc">${s.desc}</p>
    <div class="caixa">
      <div class="barra-topo">
        <input id="busca" placeholder="Buscar…" value="${esc(busca)}" />
        ${s.semCriar ? '' : '<button class="btn btn-primario" id="btn-novo">+ Adicionar</button>'}
      </div>
      <div class="tabela-wrap" id="tabela"><p class="vazio">Carregando…</p></div>
    </div>`;
  $('#btn-novo')?.addEventListener('click', () => abrirForm(id));
  let tm; $('#busca').addEventListener('input', (e) => { clearTimeout(tm); tm = setTimeout(() => paginaSecao(id, e.target.value), 400); });

  let q = sb.from(s.tabela).select('*').order(s.ordem, { ascending: s.ordem !== 'created_at' }).limit(200);
  const colTexto = s.colunas.find((c) => !c.endsWith('_id') && !c.endsWith('_url'));
  if (busca) q = q.ilike(colTexto, `%${busca}%`);
  const { data, error } = await q;
  if (error) return ($('#tabela').innerHTML = `<p class="vazio">Erro: ${esc(error.message)}</p>`);
  if (!data.length) return ($('#tabela').innerHTML = '<p class="vazio">Nada por aqui ainda 🌸</p>');

  $('#tabela').innerHTML = `<table><thead><tr>${s.colunas.map((c) => `<th>${c.replace('_id', '').replace('_url', '').replace('_', ' ')}</th>`).join('')}<th></th></tr></thead>
    <tbody>${data.map((r, i) => `<tr>${s.colunas.map((c) => `<td>${formatar(c, r[c])}</td>`).join('')}
      <td style="white-space:nowrap"><button class="btn" data-ed="${i}">Editar</button>
      <button class="btn btn-perigo" data-del="${i}">Excluir</button></td></tr>`).join('')}</tbody></table>`;
  document.querySelectorAll('[data-ed]').forEach((b) => (b.onclick = () => abrirForm(id, data[b.dataset.ed])));
  document.querySelectorAll('[data-del]').forEach((b) => (b.onclick = async () => {
    if (!confirm('Excluir este item?')) return;
    const { error } = await sb.from(s.tabela).delete().eq(pk, data[b.dataset.del][pk]);
    if (error) return toast('Erro: ' + error.message);
    toast('Excluído!'); if (id === 'categorias') await carregarCategorias(); paginaSecao(id, busca);
  }));
}

// ---------- Formulário (criar / editar) ----------
function campoHtml(c, v, editando) {
  const val = v ?? '';
  const dis = editando && c.fixoNaEdicao ? 'disabled' : '';
  if (c.t === 'bool') return `<label class="check"><input type="checkbox" name="${c.k}" ${v !== false ? 'checked' : ''}/> ${c.l}</label>`;
  if (c.t === 'textarea') return `<label>${c.l}<textarea name="${c.k}" rows="3">${esc(val)}</textarea></label>`;
  if (c.t === 'select') return `<label>${c.l}<select name="${c.k}">${c.op.map((o) => `<option ${o === val ? 'selected' : ''}>${o}</option>`).join('')}</select></label>`;
  if (c.t === 'categoria') return `<label>${c.l}<select name="${c.k}"><option value="">—</option>${categorias.map((o) => `<option value="${o.id}" ${o.id === v ? 'selected' : ''}>${esc(o.nome)}</option>`).join('')}</select></label>`;
  return `<label>${c.l}<input name="${c.k}" value="${esc(val)}" ${c.req ? 'required' : ''} ${dis}/></label>`;
}

function abrirForm(id, reg = null) {
  const s = SECOES[id]; const pk = s.pk || 'id';
  $('#modal-box').innerHTML = `<h3>${reg ? 'Editar' : 'Novo'} — ${s.nome}</h3>
    <form id="form-reg">${s.campos.map((c) => campoHtml(c, reg?.[c.k], !!reg)).join('')}
    <div class="modal-acoes"><button type="button" class="btn" id="cancelar">Cancelar</button>
    <button class="btn btn-primario">Salvar</button></div></form>`;
  $('#modal').classList.remove('hidden');
  $('#cancelar').onclick = fecharModal;
  $('#form-reg').onsubmit = async (e) => {
    e.preventDefault();
    const f = e.target; const dados = {};
    for (const c of s.campos) {
      if (reg && c.fixoNaEdicao) continue;
      const el = f.elements[c.k];
      if (c.t === 'bool') dados[c.k] = el.checked;
      else if (c.t === 'categoria') dados[c.k] = el.value ? Number(el.value) : null;
      else dados[c.k] = el.value.trim() || null;
    }
    const { error } = reg
      ? await sb.from(s.tabela).update(dados).eq(pk, reg[pk])
      : await sb.from(s.tabela).insert(dados);
    if (error) return toast('Erro: ' + error.message);
    fecharModal(); toast('Salvo! 🌸');
    if (id === 'categorias') await carregarCategorias();
    location.hash === '#' + id ? paginaSecao(id) : (location.hash = id);
  };
}
function fecharModal() { $('#modal').classList.add('hidden'); }
$('#modal').addEventListener('click', (e) => { if (e.target.id === 'modal') fecharModal(); });

// ---------- Início ----------
petalas();
sb.auth.onAuthStateChange((ev) => { if (ev === 'SIGNED_OUT') mostrarLogin(); });
checarSessao();
