// MotiScan — app de leitura
(async () => {
'use strict';
const inicioAbertura = Date.now();
const fecharAbertura = () => setTimeout(() => { const a = document.getElementById('abertura'); if (!a) return; a.classList.add('saindo'); setTimeout(() => a.remove(), 500); }, Math.max(0, 1200 - (Date.now() - inicioAbertura)));
setTimeout(fecharAbertura, 8000); // garantia: nunca fica presa na abertura

// ---------- bibliotecas (locais no APK; na web, pela CDN) ----------
const carregar = (url) => new Promise((ok, falha) => { const s = document.createElement('script'); s.src = url; s.onload = ok; s.onerror = falha; document.head.appendChild(s); });
if (!window.supabase) await carregar('https://cdn.jsdelivr.net/npm/@supabase/supabase-js@2.45.4/dist/umd/supabase.min.js').catch(() => {});
if (!window.lucide) carregar('https://cdn.jsdelivr.net/npm/lucide@0.460.0/dist/umd/lucide.min.js').then(desenharIcones).catch(() => {});

const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const ler = (k, padrao = null) => { try { const v = localStorage.getItem(k); return v === null ? padrao : JSON.parse(v); } catch (_) { return padrao; } };
const guardar = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch (_) {} };
const num = (n) => Number(n).toLocaleString('pt-BR', { maximumFractionDigits: 2 });
const atras = (d) => {
  if (!d) return '';
  const m = Math.floor((Date.now() - new Date(d)) / 60000);
  if (m < 60) return `há ${Math.max(1, m)} min`;
  if (m < 1440) return `há ${Math.floor(m / 60)} h`;
  const dias = Math.floor(m / 1440);
  if (dias < 30) return `há ${dias} dia${dias > 1 ? 's' : ''}`;
  return new Date(d).toLocaleDateString('pt-BR');
};
const recente = (d, dias = 3) => d && Date.now() - new Date(d) < dias * 864e5;
let tIc;
function desenharIcones() { clearTimeout(tIc); tIc = setTimeout(() => { if (window.lucide && document.querySelector('i[data-lucide]')) lucide.createIcons(); }, 10); }
new MutationObserver(desenharIcones).observe(document.body, { childList: true, subtree: true });
function aviso(msg) { const a = $('#aviso'); a.textContent = msg; a.classList.add('ver'); clearTimeout(a._t); a._t = setTimeout(() => a.classList.remove('ver'), 2600); }
const img = (url, alt = '') => `<img src="${esc(url || 'img/moti.webp')}" alt="${esc(alt)}" loading="lazy" decoding="async" referrerpolicy="no-referrer" onerror="this.onerror=null;this.src='img/moti.webp'"/>`;

if (!window.supabase) {
  fecharAbertura();
  document.body.innerHTML = '<div style="padding:40px;text-align:center"><b>Sem conexão</b><p style="color:#9d8e99;margin-top:8px">Conecte-se à internet e abra o app de novo.</p></div>';
  return;
}
const sb = supabase.createClient(window.MOTI.SUPABASE_URL, window.MOTI.SUPABASE_KEY, { auth: { persistSession: true, autoRefreshToken: true, storageKey: 'moti-leitor' } });

const TIPOS = [['manhwa', 'Manhwa'], ['manga', 'Mangá'], ['manhua', 'Manhua']];
const NOME_TIPO = { manhwa: 'Manhwa', manga: 'Mangá', manhua: 'Manhua', webtoon: 'Webtoon', novel: 'Novel' };
const CAMPOS = 'id, titulo, titulo_original, capa_url, banner_url, tipo, status, classificacao, categoria_ids, descricao, autor, artista, visualizacoes, ultimo_cap_em, ultimo_cap_num, destaque, nota, capitulos(count)';
const POR_PAG = 24;

const estado = { usuario: null, perfil: null, categorias: [], leituras: new Map(), favoritos: new Map(), tipo: ler('moti_tipo', 'manhwa'), config: {} };
const nomeCat = (id) => estado.categorias.find((c) => c.id === id)?.nome || '';
const totalCaps = (o) => o.capitulos?.[0]?.count ?? 0;
const naoLidos = (o) => { const l = estado.leituras.get(o.id); return l ? Math.max(0, totalCaps(o) - (l.lidos?.length || 0)) : 0; };

// ---------- dados do leitor ----------
async function carregarBiblioteca() {
  estado.leituras.clear(); estado.favoritos.clear();
  if (!estado.usuario) return;
  const [{ data: lei }, { data: fav }] = await Promise.all([
    sb.from('leituras').select('obra_id, capitulo_id, numero, progresso, lidos, atualizado_em'),
    sb.from('favoritos').select('obra_id, alertas, created_at'),
  ]);
  (lei || []).forEach((l) => estado.leituras.set(l.obra_id, l));
  (fav || []).forEach((f) => estado.favoritos.set(f.obra_id, f));
  atualizarSinoMinhas();
}
async function carregarBase() {
  const [{ data: cats }, { data: cfg }] = await Promise.all([
    sb.from('categorias').select('id, nome').order('nome'),
    sb.from('configuracoes').select('chave, valor'),
  ]);
  estado.categorias = cats || [];
  (cfg || []).forEach((c) => (estado.config[c.chave] = c.valor));
}
function exigirLogin(msg = 'Entre na sua conta para usar isso.') {
  if (estado.usuario) return true;
  abrirLogin('entrar', msg); return false;
}

// ---------- folha (janela de baixo / centro) ----------
function abrirFolha(html, { centro = false, classe = '' } = {}) {
  const f = $('#folha'); f.classList.toggle('centro', centro);
  $('#folha-caixa').className = 'folha-caixa ' + classe;
  $('#folha-caixa').innerHTML = html; f.classList.remove('hidden');
  return $('#folha-caixa');
}
function fecharFolha() { $('#folha').classList.add('hidden'); }
$('#folha').addEventListener('click', (e) => { if (e.target.id === 'folha') fecharFolha(); });

// ---------- login / cadastro ----------
function abrirLogin(modo = 'entrar', msg = '') {
  const criar = modo === 'criar', esqueci = modo === 'esqueci';
  const c = abrirFolha(`
    <h2>${criar ? 'Criar conta' : esqueci ? 'Recuperar senha' : 'Entrar'}</h2>
    <p class="sub">${esc(msg) || (criar ? 'Salve suas obras e continue de onde parou.' : esqueci ? 'Enviaremos um link para o seu e-mail.' : 'Bem-vindo(a) de volta!')}</p>
    <form id="f-login">
      ${criar ? '<div class="campo"><i data-lucide="user"></i><input id="l-nome" placeholder="Nome" autocomplete="nickname"/></div>' : ''}
      <div class="campo"><i data-lucide="mail"></i><input id="l-email" type="email" placeholder="E-mail" autocomplete="username" required/></div>
      ${esqueci ? '' : `<div class="campo"><i data-lucide="lock"></i><input id="l-senha" type="password" placeholder="Senha" minlength="6" required autocomplete="${criar ? 'new-password' : 'current-password'}"/>
        <button type="button" id="l-olho" aria-label="Mostrar senha"><i data-lucide="eye-off"></i></button></div>`}
      <p class="erro-txt" id="l-erro"></p>
      <button class="btn" id="l-ok">${criar ? 'Criar conta' : esqueci ? 'Enviar link' : 'Entrar'}</button>
    </form>
    <p style="text-align:center;margin-top:16px">${criar ? 'Já tem conta? <a href="#" class="link-rosa" data-m="entrar">Entrar</a>'
      : esqueci ? '<a href="#" class="link-rosa" data-m="entrar">Voltar para entrar</a>'
      : '<a href="#" class="link-rosa" data-m="esqueci">Esqueceu a senha?</a> · <a href="#" class="link-rosa" data-m="criar">Criar conta</a>'}</p>`);
  $$('[data-m]', c).forEach((a) => (a.onclick = (e) => { e.preventDefault(); abrirLogin(a.dataset.m); }));
  $('#l-olho', c)?.addEventListener('click', () => { const i = $('#l-senha'); i.type = i.type === 'password' ? 'text' : 'password'; });
  $('#f-login', c).onsubmit = async (e) => {
    e.preventDefault();
    const email = $('#l-email').value.trim(), senha = $('#l-senha')?.value || '';
    const er = $('#l-erro'), bt = $('#l-ok'); er.classList.remove('ok'); bt.disabled = true;
    try {
      if (esqueci) {
        const { error } = await sb.auth.resetPasswordForEmail(email);
        if (error) throw error;
        er.textContent = 'Link enviado! Confira seu e-mail.'; er.classList.add('ok');
      } else if (criar) {
        const { data: d, error } = await sb.auth.signUp({ email, password: senha, options: { data: { nome: $('#l-nome').value.trim() } } });
        if (error) throw error;
        if (!d.session) { er.textContent = 'Conta criada! Confirme pelo link enviado ao seu e-mail e depois entre.'; er.classList.add('ok'); }
        else await aposEntrar();
      } else {
        const { error } = await sb.auth.signInWithPassword({ email, password: senha });
        if (error) throw error;
        await aposEntrar();
      }
    } catch (e2) {
      er.textContent = /invalid login/i.test(e2.message) ? 'E-mail ou senha incorretos.' : /registered/i.test(e2.message) ? 'Este e-mail já tem conta.' : /confirm/i.test(e2.message) ? 'Confirme seu e-mail antes de entrar.' : 'Erro: ' + e2.message;
    }
    bt.disabled = false;
  };
}
async function aposEntrar() {
  const { data: { session } } = await sb.auth.getSession();
  estado.usuario = session?.user || null;
  if (estado.usuario) {
    const { data: p } = await sb.from('perfis').select('nome, cargo').eq('id', estado.usuario.id).maybeSingle();
    estado.perfil = p;
  }
  await carregarBiblioteca();
  fecharFolha(); mostrarApp();
  aviso(`Olá, ${estado.perfil?.nome || 'leitor(a)'}! 🌸`);
  cacheVistas.clear(); navegar();
}

// ---------- entrada ----------
async function mostrarEntrada() {
  $('#tela-entrada').classList.remove('hidden');
  const { data: capas } = await sb.from('obras').select('capa_url').not('capa_url', 'is', null).order('visualizacoes', { ascending: false }).limit(15);
  $('#mural').innerHTML = (capas || []).map((c) => `<div style="background-image:url('${esc(c.capa_url)}')"></div>`).join('') || Array(12).fill('<div></div>').join('');
}
$$('[data-auth]').forEach((b) => (b.onclick = () => abrirLogin(b.dataset.auth)));
$('#explorar').onclick = () => { guardar('moti_explorou', true); mostrarApp(); navegar(); };

function mostrarApp() {
  $('#tela-entrada').classList.add('hidden');
  $('#tela-app').classList.remove('hidden');
  setTimeout(popupsIniciais, 900);
}

// ---------- popups ao abrir ----------
async function popupsIniciais() {
  if (!ler('moti_sino_perguntado')) {
    guardar('moti_sino_perguntado', true);
    const c = abrirFolha(`<div class="modal-sino"><div class="bolha"><i data-lucide="bell-ring"></i></div>
      <h2>Ativar notificações</h2><p>Fique por dentro dos capítulos novos das obras que você salvou.</p>
      <button class="btn" id="sino-sim">Sim, quero novidades</button><button class="talvez" id="sino-nao">Talvez depois</button></div>`, { centro: true });
    $('#sino-sim', c).onclick = () => { guardar('moti_alertas', true); try { window.Android?.pedirNotificacoes?.(); } catch (_) {} fecharFolha(); aviso('Alertas ativados 🔔'); };
    $('#sino-nao', c).onclick = () => { guardar('moti_alertas', false); fecharFolha(); };
    return;
  }
  const { data: pops } = await sb.from('anuncios').select('id, titulo, link, imagem_url').eq('posicao', 'popup').order('created_at', { ascending: false }).limit(1);
  const p = pops?.[0]; const hoje = new Date().toDateString();
  if (!p || ler('moti_popup_' + p.id) === hoje) return;
  guardar('moti_popup_' + p.id, hoje);
  const c = abrirFolha(`${img(p.imagem_url)}<div class="promo-txt"><h3>${esc(p.titulo)}</h3></div>
    ${p.link ? '<button class="btn" id="pop-ler">LER AGORA</button>' : ''}`, { centro: true, classe: 'promo' });
  const fechar = document.createElement('button'); fechar.className = 'fechar-promo'; fechar.textContent = 'Fechar';
  c.after(fechar); fechar.onclick = () => { fechar.remove(); fecharFolha(); };
  $('#folha').addEventListener('click', () => fechar.remove(), { once: true });
  $('#pop-ler', c)?.addEventListener('click', () => { fechar.remove(); fecharFolha(); abrirLink(p.link); });
}
function abrirLink(link) {
  if (!link) return;
  if (link.startsWith('#')) location.hash = link.slice(1);
  else window.open(link, '_blank');
}

// ---------- navegação ----------
const cacheVistas = new Map(); // telas principais guardadas para voltar instantâneo
const ROTAS = { inicio: telaInicio, busca: telaBusca, destaques: telaDestaques, minhas: telaMinhas, perfil: telaPerfil, obra: telaObra, ler: telaLeitor, lista: telaLista, genero: telaGenero };
const COM_CACHE = ['inicio', 'destaques'];
let rotaAtual = '';
async function navegar() {
  const [rota = 'inicio', p1, p2] = (location.hash.slice(1) || 'inicio').split('/');
  const chave = location.hash || '#inicio';
  const vista = $('#vista');
  // guarda a tela que está saindo
  if (COM_CACHE.includes(rotaAtual.split('/')[0]) && vista.firstElementChild) cacheVistas.set(rotaAtual, { no: vista.firstElementChild, y: scrollY });
  rotaAtual = chave.slice(1) || 'inicio';
  $$('#barra a').forEach((a) => a.classList.toggle('ativo', a.dataset.aba === rota));
  $('#barra').classList.toggle('hidden', ['obra', 'ler'].includes(rota));
  document.body.classList.toggle('modo-leitor', rota === 'ler');
  const salvo = cacheVistas.get(rotaAtual);
  if (salvo && COM_CACHE.includes(rota)) { vista.replaceChildren(salvo.no); requestAnimationFrame(() => scrollTo(0, salvo.y)); return; }
  vista.innerHTML = '';
  scrollTo(0, 0);
  const tela = document.createElement('div'); vista.appendChild(tela);
  try { await (ROTAS[rota] || telaInicio)(tela, p1, p2); }
  catch (e) { tela.innerHTML = `<div class="vazio"><i data-lucide="wifi-off"></i><b>Não foi possível carregar</b><p>${esc(e.message)}</p><br><button class="btn" onclick="location.reload()">Tentar de novo</button></div>`; }
}
window.addEventListener('hashchange', navegar);
// botão voltar do Android: devolve false quando o app deve fechar
window.voltarApp = () => {
  if (!$('#folha').classList.contains('hidden')) { fecharFolha(); return true; }
  if ((location.hash || '#inicio') === '#inicio') return false;
  history.length > 1 ? history.back() : (location.hash = 'inicio');
  return true;
};

// ---------- peças reutilizáveis ----------
function cartaoCapa(o) {
  const nl = naoLidos(o);
  const novo = recente(o.ultimo_cap_em);
  const sub = nl ? `<small>+${nl} não lidos</small>` : estado.favoritos.has(o.id) ? '<small>Na sua lista</small>'
    : `<small class="cinza">${esc(nomeCat(o.categoria_ids?.[0]) || NOME_TIPO[o.tipo] || '')}</small>`;
  return `<a class="capa" href="#obra/${o.id}"><div class="capa-img">${img(o.capa_url, o.titulo)}
      <div class="tag-topo">${novo ? '<span class="n">N</span>' : ''}${o.classificacao === '18' ? '<span>18</span>' : ''}</div>
      ${o.status === 'completo' ? '<div class="faixa">Completo</div>' : ''}
      ${o.visualizacoes > 1000 ? '<div class="canto"><i data-lucide="flame"></i></div>' : ''}</div>
    <b>${esc(o.titulo)}</b>${sub}</a>`;
}
function faixaPromo(a, i) {
  return `<a class="faixa-promo ${i % 2 ? 'roxa' : ''}" ${a.link ? `data-link="${esc(a.link)}"` : ''}>
    <div><h4>${esc(a.titulo)}</h4>${a.sub ? `<p>${esc(a.sub)}</p>` : ''}</div>${a.imagem_url ? img(a.imagem_url) : '<img src="img/moti.webp" alt=""/>'}</a>`;
}
function ligarLinks(raiz) { $$('[data-link]', raiz).forEach((a) => (a.onclick = (e) => { e.preventDefault(); abrirLink(a.dataset.link); })); }
async function faixasPromo() {
  const { data: an } = await sb.from('anuncios').select('id, titulo, link, imagem_url, posicao').in('posicao', ['topo', 'lateral', 'leitor']).order('created_at', { ascending: false }).limit(6);
  const lista = (an || []).map((a) => ({ ...a }));
  if (estado.config.discord) lista.push({ titulo: 'Entre no Discord', sub: 'Converse com a equipe e outros leitores', link: estado.config.discord });
  if (!lista.length) lista.push({ titulo: 'Novos capítulos', sub: 'Veja o que saiu hoje na MotiScan', link: '#lista/novos' });
  return lista;
}
function vitrine(obras) {
  if (!obras.length) return '';
  return `<div class="vitrine"><div class="contador"><b class="vt-n">1</b> / ${obras.length}</div><div class="vitrine-trilho">
    ${obras.map((o) => `<a class="vitrine-item" href="#obra/${o.id}">${img(o.banner_url || o.capa_url, o.titulo)}
      <div class="vitrine-txt"><h2>${esc(o.titulo)}</h2><p>${esc((o.descricao || '').split('\n')[0])}</p>
      ${o.destaque ? '<span class="selo rosa">DESTAQUE</span>' : ''}${recente(o.ultimo_cap_em) ? '<span class="selo">NOVO CAP</span>' : ''}</div></a>`).join('')}</div></div>`;
}
function ligarVitrine(raiz) {
  const tr = $('.vitrine-trilho', raiz); if (!tr) return;
  const n = $('.vt-n', raiz); const total = tr.children.length;
  tr.addEventListener('scroll', () => { n.textContent = Math.round(tr.scrollLeft / tr.clientWidth) + 1; }, { passive: true });
  let pausa = 0; tr.addEventListener('touchstart', () => (pausa = Date.now()), { passive: true });
  const t = setInterval(() => {
    if (!document.body.contains(tr)) return clearInterval(t);
    if (document.hidden || Date.now() - pausa < 6000 || !tr.offsetParent) return;
    const i = (Math.round(tr.scrollLeft / tr.clientWidth) + 1) % total;
    tr.scrollTo({ left: i * tr.clientWidth, behavior: 'smooth' });
  }, 5000);
}
// grade com rolagem infinita
function gradeInfinita(raiz, consulta, { promo = [] } = {}) {
  const g = document.createElement('div'); g.className = 'grade'; raiz.appendChild(g);
  const sent = document.createElement('div'); sent.className = 'carregando-mais'; g.after(sent);
  let pag = 0, acabou = false, ocupado = false, contador = 0;
  async function mais() {
    if (acabou || ocupado) return; ocupado = true; sent.textContent = 'Carregando…';
    const { data: obras, error } = await consulta().range(pag * POR_PAG, pag * POR_PAG + POR_PAG - 1);
    ocupado = false;
    if (error) { sent.textContent = 'Erro ao carregar.'; return; }
    let html = '';
    obras.forEach((o) => {
      html += cartaoCapa(o); contador++;
      if (contador === 3 && promo.length) html += faixaPromo(promo[0], 0);
      if (contador === 15 && promo.length > 1) html += faixaPromo(promo[1], 1);
    });
    g.insertAdjacentHTML('beforeend', html); ligarLinks(g);
    pag++;
    if (obras.length < POR_PAG) { acabou = true; sent.textContent = contador ? '' : 'Nenhuma obra por aqui ainda 🌸'; }
    else sent.textContent = '';
  }
  const io = new IntersectionObserver((e) => { if (e[0].isIntersecting) mais(); }, { rootMargin: '600px' });
  io.observe(sent);
  return { recarregar: () => { g.innerHTML = ''; pag = 0; acabou = false; contador = 0; mais(); } };
}
const consultaObras = () => sb.from('obras').select(CAMPOS);

// ================= INÍCIO =================
async function telaInicio(t) {
  const tipo = estado.tipo;
  t.innerHTML = `<header class="topo">
      <div class="tipos">${TIPOS.map(([k, n]) => `<button data-tipo="${k}" class="${k === tipo ? 'ativo' : ''}">${n.toUpperCase()}</button>`).join('')}
        <span class="marca"><img src="img/moti-piscando.webp" alt="MotiScan"/></span></div>
      <div class="filtros-topo">
        <button data-ir="generos"><i data-lucide="compass"></i> Gêneros</button><span class="sep"></span>
        <button data-ir="lista/novos">Novos <span class="novo-n">N</span></button>
        <button data-ir="lista/completos">Completos</button>
        <button data-ir="lista/alta">Em alta</button>
      </div></header>
    <div id="vit"><div class="vitrine esqueleto"></div></div>
    <div class="atalhos">
      <a class="atalho" href="#minhas/lendo"><span class="circ" style="background:#ff4fae22;color:#ff7fc6"><i data-lucide="book-open"></i>${estado.leituras.size ? '<i class="ponto"></i>' : ''}</span>Continuar lendo</a>
      <a class="atalho" href="#minhas"><span class="circ" style="color:#b48cff"><i data-lucide="heart"></i></span>Minha lista</a>
      <a class="atalho" href="#lista/novos"><span class="circ" style="color:#4ee08b;font-weight:900;font-size:2.2rem">N</span>Novos capítulos</a>
      <a class="atalho" href="#lista/alta"><span class="circ" style="color:#ffb547"><i data-lucide="trophy"></i></span>Em alta</a>
      <a class="atalho" href="#lista/completos"><span class="circ" style="color:#7fd4ff"><i data-lucide="circle-check-big"></i></span>Completos</a>
      <a class="atalho" href="#" id="aleatoria"><span class="circ" style="color:#ff7fa8"><i data-lucide="shuffle"></i></span>Obra surpresa</a>
    </div>`;
  $$('[data-tipo]', t).forEach((b) => (b.onclick = () => { estado.tipo = b.dataset.tipo; guardar('moti_tipo', estado.tipo); cacheVistas.delete('inicio'); vistaNova(); }));
  $$('[data-ir]', t).forEach((b) => (b.onclick = () => (location.hash = b.dataset.ir === 'generos' ? 'busca' : b.dataset.ir)));
  $('#aleatoria', t).onclick = async (e) => {
    e.preventDefault();
    const { count } = await sb.from('obras').select('id', { count: 'exact', head: true }).eq('tipo', tipo);
    if (!count) return aviso('Nenhuma obra ainda.');
    const { data } = await sb.from('obras').select('id').eq('tipo', tipo).range(Math.floor(Math.random() * count), Math.floor(Math.random() * count));
    if (data?.[0]) location.hash = 'obra/' + data[0].id;
  };
  const [{ data: dest }, promo] = await Promise.all([
    consultaObras().eq('tipo', tipo).order('destaque', { ascending: false }).order('visualizacoes', { ascending: false }).limit(10),
    faixasPromo(),
  ]);
  $('#vit', t).innerHTML = vitrine(dest || []); ligarVitrine(t);
  gradeInfinita(t, () => consultaObras().eq('tipo', tipo).order('ultimo_cap_em', { ascending: false, nullsFirst: false }).order('id', { ascending: false }), { promo });
}
function vistaNova() { const v = $('#vista'); v.innerHTML = ''; const t = document.createElement('div'); v.appendChild(t); telaInicio(t); }

// ================= LISTAS (novos, completos, em alta) e GÊNERO =================
async function telaLista(t, qual) {
  const cfg = { novos: ['Novos capítulos', (q) => q.order('ultimo_cap_em', { ascending: false, nullsFirst: false })],
    completos: ['Completos', (q) => q.eq('status', 'completo').order('visualizacoes', { ascending: false })],
    alta: ['Em alta', (q) => q.order('visualizacoes', { ascending: false })] }[qual] || ['Obras', (q) => q.order('id')];
  t.innerHTML = `<div class="titulo-tela" style="display:flex;align-items:center;gap:10px"><button onclick="history.back()" aria-label="Voltar"><i data-lucide="arrow-left"></i></button>${cfg[0]}
    <span style="margin-left:auto;font-size:.95rem;color:#9d8e99">${NOME_TIPO[estado.tipo]}</span></div>`;
  gradeInfinita(t, () => cfg[1](consultaObras().eq('tipo', estado.tipo)));
}
async function telaGenero(t, id) {
  const nome = nomeCat(Number(id)) || 'Gênero';
  t.innerHTML = `<div class="titulo-tela" style="display:flex;align-items:center;gap:10px"><button onclick="history.back()" aria-label="Voltar"><i data-lucide="arrow-left"></i></button>${esc(nome)}</div>`;
  gradeInfinita(t, () => consultaObras().contains('categoria_ids', [Number(id)]).order('visualizacoes', { ascending: false }));
}

// ================= BUSCA =================
async function telaBusca(t) {
  t.innerHTML = `<label class="busca-campo"><i data-lucide="search"></i><input id="b-txt" type="search" placeholder="Buscar por título ou palavra-chave" enterkeyhint="search"/></label>
    <div id="b-res"></div>
    <div id="b-ini">
      <div class="secao"><h3>Categorias</h3><div class="chips">${estado.categorias.map((c) => `<a class="chip" href="#genero/${c.id}">${esc(c.nome)}</a>`).join('') || '<small style="color:#9d8e99">Sem categorias ainda</small>'}</div></div>
      <div class="secao"><h3>Em alta nas buscas</h3><div class="lista-rank" id="b-rank"></div></div>
    </div>`;
  const { data: top } = await sb.from('obras').select('id, titulo, capa_url, tipo, categoria_ids').order('visualizacoes', { ascending: false }).limit(10);
  $('#b-rank', t).innerHTML = (top || []).map((o, i) => `<a href="#obra/${o.id}">${img(o.capa_url, o.titulo)}<span class="pos">${i + 1}</span>
    <div><b>${esc(o.titulo)}</b><small>${NOME_TIPO[o.tipo] || ''}${nomeCat(o.categoria_ids?.[0]) ? ' · ' + esc(nomeCat(o.categoria_ids[0])) : ''}</small></div></a>`).join('');
  let tm;
  $('#b-txt', t).oninput = (e) => {
    clearTimeout(tm);
    const q = e.target.value.trim().replace(/[,()%]/g, ' ');
    $('#b-ini', t).classList.toggle('hidden', !!q);
    if (!q) return ($('#b-res', t).innerHTML = '');
    tm = setTimeout(async () => {
      const { data: r } = await sb.from('obras').select('id, titulo, titulo_original, capa_url, tipo, categoria_ids, ultimo_cap_num')
        .or(`titulo.ilike.%${q}%,titulo_original.ilike.%${q}%,autor.ilike.%${q}%`).order('visualizacoes', { ascending: false }).limit(30);
      $('#b-res', t).innerHTML = r?.length ? r.map((o) => `<a class="lista-obra" href="#obra/${o.id}">${img(o.capa_url, o.titulo)}
        <div class="info"><b>${esc(o.titulo)}</b><small>${NOME_TIPO[o.tipo] || ''}${o.ultimo_cap_num ? ' · Cap. ' + num(o.ultimo_cap_num) : ''}</small></div></a>`).join('')
        : `<div class="vazio"><i data-lucide="search-x"></i><b>Nada encontrado</b><p>Tente outro nome ou procure pelas categorias.</p></div>`;
    }, 350);
  };
}

// ================= DESTAQUES =================
async function telaDestaques(t) {
  t.innerHTML = `<div class="titulo-tela">Destaques</div><div class="faixas-promo" id="d-faixas"></div><div id="d-vit" style="margin-top:16px"></div>
    <div class="secao"><h3>Explore agora!</h3><div class="pilulas">
      <button class="pilula ativo" data-f="novos">Novos capítulos</button><button class="pilula" data-f="alta">Mais lidas</button><button class="pilula" data-f="completos">Completas</button>
    </div><div id="d-cartoes"></div></div>`;
  const [promo, { data: dest }] = await Promise.all([faixasPromo(), consultaObras().eq('destaque', true).order('visualizacoes', { ascending: false }).limit(10)]);
  $('#d-faixas', t).innerHTML = promo.map(faixaPromo).join(''); ligarLinks(t);
  let vit = dest || [];
  if (!vit.length) ({ data: vit } = await consultaObras().order('ultimo_cap_em', { ascending: false, nullsFirst: false }).limit(10));
  $('#d-vit', t).innerHTML = vitrine(vit || []); ligarVitrine(t);
  const cartoes = async (f) => {
    let q = consultaObras().limit(8);
    q = f === 'alta' ? q.order('visualizacoes', { ascending: false }) : f === 'completos' ? q.eq('status', 'completo').order('visualizacoes', { ascending: false }) : q.order('ultimo_cap_em', { ascending: false, nullsFirst: false });
    const { data: obras } = await q;
    $('#d-cartoes', t).innerHTML = (obras || []).map((o) => `<div class="cartao-grande">${img(o.banner_url || o.capa_url, o.titulo)}
      <div class="cg-txt"><div class="cg-tipo">${NOME_TIPO[o.tipo] || ''}</div><h4>${esc(o.titulo)}</h4><p>${esc(o.descricao || '')}</p>
      ${o.ultimo_cap_num ? `<span class="selo rosa">CAP. ${num(o.ultimo_cap_num)}</span>` : ''}${o.status === 'completo' ? '<span class="selo">COMPLETO</span>' : ''}
      <a class="btn" href="#obra/${o.id}">VER MAIS <i data-lucide="chevron-right"></i></a></div></div>`).join('') || '<p style="color:#9d8e99;padding:20px 0">Nada por aqui ainda.</p>';
  };
  $$('[data-f]', t).forEach((b) => (b.onclick = () => { $$('[data-f]', t).forEach((x) => x.classList.toggle('ativo', x === b)); cartoes(b.dataset.f); }));
  cartoes('novos');
}

// ================= MINHAS OBRAS =================
async function telaMinhas(t, abaIni = 'salvas') {
  let aba = abaIni, filtro = '', ordem = 'atualizadas', editar = false;
  t.innerHTML = `<div class="titulo-tela">Minhas Obras</div>
    <div class="abas">${[['salvas', 'Salvas'], ['alertas', 'Alertas'], ['lendo', 'Lendo agora']].map(([k, n]) => `<button data-aba="${k}" class="${k === aba ? 'ativo' : ''}">${n}</button>`).join('')}</div>
    <div id="m-corpo"></div>`;
  $$('[data-aba]', t).forEach((b) => (b.onclick = () => { aba = b.dataset.aba; editar = false; $$('[data-aba]', t).forEach((x) => x.classList.toggle('ativo', x === b)); desenhar(); }));
  async function desenhar() {
    const corpo = $('#m-corpo', t);
    if (!estado.usuario) {
      corpo.innerHTML = `<div class="vazio"><i data-lucide="${aba === 'alertas' ? 'bell' : 'circle-plus'}"></i><b>Entre para montar sua lista</b>
        <p>Salve obras, receba alertas e continue de onde parou.</p><br><button class="btn" id="m-entrar">Entrar</button></div>`;
      $('#m-entrar', corpo).onclick = () => abrirLogin('entrar'); return;
    }
    const subFiltros = `<div class="sub-filtros">${[['', 'Todos'], ...TIPOS].map(([k, n], i) => `${i ? '<span class="sep"></span>' : ''}<button data-tf="${k}" class="${k === filtro ? 'ativo' : ''}">${n}</button>`).join('')}
      ${aba === 'lendo' ? `<button class="direita" id="m-edit">${editar ? 'Pronto' : 'Editar'}</button>` : `<button class="direita" id="m-ord">${{ atualizadas: 'Atualizadas', adicionadas: 'Adicionadas', az: 'A–Z' }[ordem]} <i data-lucide="chevron-down"></i></button>`}</div>`;
    let ids = aba === 'lendo' ? [...estado.leituras.keys()] : [...estado.favoritos.entries()].filter(([, f]) => aba === 'salvas' || f.alertas).map(([id]) => id);
    if (!ids.length) {
      const v = { salvas: ['circle-plus', 'Nenhuma obra salva', 'Salve uma obra tocando no + na página dela.'],
        alertas: ['bell', 'Nenhum alerta de obra', 'Toque no sino na página da obra para receber avisos de capítulos novos.'],
        lendo: ['book-open-check', 'Nada sendo lido', 'As obras que você começar a ler aparecem aqui.'] }[aba];
      corpo.innerHTML = subFiltros + `<div class="vazio"><i data-lucide="${v[0]}"></i><b>${v[1]}</b><p>${v[2]}</p></div>`; ligarSub(); return;
    }
    corpo.innerHTML = subFiltros + '<p class="carregando-mais">Carregando…</p>'; ligarSub();
    let q = consultaObras().in('id', ids);
    if (filtro) q = q.eq('tipo', filtro);
    let { data: obras } = await q;
    obras = obras || [];
    if (aba === 'lendo') obras.sort((a, b) => new Date(estado.leituras.get(b.id).atualizado_em) - new Date(estado.leituras.get(a.id).atualizado_em));
    else if (ordem === 'az') obras.sort((a, b) => a.titulo.localeCompare(b.titulo));
    else if (ordem === 'adicionadas') obras.sort((a, b) => new Date(estado.favoritos.get(b.id).created_at) - new Date(estado.favoritos.get(a.id).created_at));
    else obras.sort((a, b) => new Date(b.ultimo_cap_em || 0) - new Date(a.ultimo_cap_em || 0));
    let inspirado = '';
    if (aba === 'salvas' && !filtro) {
      const cats = [...new Set(obras.flatMap((o) => o.categoria_ids || []))].slice(0, 5);
      if (cats.length) {
        const { data: sug } = await sb.from('obras').select('id, titulo, capa_url').overlaps('categoria_ids', cats).not('id', 'in', `(${ids.join(',')})`).order('visualizacoes', { ascending: false }).limit(6);
        if (sug?.length) inspirado = `<div class="secao" style="display:flex;justify-content:space-between"><h3>Inspirado na sua lista</h3></div>
          <div class="inspirado">${sug.map((s) => `<a href="#obra/${s.id}">${img(s.capa_url, s.titulo)}<div><b>${esc(s.titulo)}</b><small>Parecida com ${esc(obras[0]?.titulo || '')}</small></div></a>`).join('')}</div>`;
      }
    }
    const linhas = obras.map((o) => {
      const l = estado.leituras.get(o.id);
      if (aba === 'lendo') {
        const p = o.ultimo_cap_num ? Math.min(100, Math.round((Number(l.numero) / Number(o.ultimo_cap_num)) * 100)) : 0;
        const tem = o.ultimo_cap_num && Number(o.ultimo_cap_num) > Number(l.numero);
        return `<div class="lista-obra"><a href="#obra/${o.id}">${img(o.capa_url, o.titulo)}</a>
          <a class="info" href="#obra/${o.id}"><b>${esc(o.titulo)}</b><small>${NOME_TIPO[o.tipo] || ''}</small><br><small class="${tem ? 'rosa' : ''}">${tem ? 'Novo disponível · ' : ''}${atras(l.atualizado_em)}</small></a>
          ${editar ? `<button class="remover" data-rem="${o.id}" aria-label="Remover"><i data-lucide="trash-2"></i></button>`
            : `<a class="prog" href="${l.capitulo_id ? '#ler/' + l.capitulo_id : '#obra/' + o.id}" style="--p:${p}%"><span>Capítulo ${num(l.numero)} <i data-lucide="chevron-right"></i></span><i></i></a>`}</div>`;
      }
      const nl = naoLidos(o);
      return `<a class="lista-obra" href="#obra/${o.id}">${img(o.capa_url, o.titulo)}<div class="info"><b>${esc(o.titulo)}</b><small>${NOME_TIPO[o.tipo] || ''}</small><br>
        <small class="rosa">${nl ? `+${nl} não lidos` : aba === 'alertas' && recente(o.ultimo_cap_em, 7) ? `Cap. ${num(o.ultimo_cap_num)} saiu ${atras(o.ultimo_cap_em)}` : ''}</small></div></a>`;
    }).join('');
    corpo.innerHTML = subFiltros + inspirado + (linhas || '<div class="vazio"><i data-lucide="filter-x"></i><b>Nada com esse filtro</b></div>');
    ligarSub();
    $$('[data-rem]', corpo).forEach((b) => (b.onclick = async () => {
      await sb.from('leituras').delete().eq('obra_id', b.dataset.rem);
      estado.leituras.delete(Number(b.dataset.rem)); desenhar();
    }));
  }
  function ligarSub() {
    $$('[data-tf]', t).forEach((b) => (b.onclick = () => { filtro = b.dataset.tf; desenhar(); }));
    $('#m-edit', t)?.addEventListener('click', () => { editar = !editar; desenhar(); });
    $('#m-ord', t)?.addEventListener('click', () => { ordem = { atualizadas: 'adicionadas', adicionadas: 'az', az: 'atualizadas' }[ordem]; desenhar(); });
  }
  if (estado.usuario) { await carregarBiblioteca(); guardar('moti_visto_alertas', Date.now()); atualizarSinoMinhas(); }
  desenhar();
}
// ponto rosa na aba Minhas Obras quando há capítulo novo em obra com alerta
async function atualizarSinoMinhas() {
  const a = $('#barra a[data-aba="minhas"]'); if (!a) return;
  a.querySelector('.ponto-barra')?.remove();
  const ids = [...estado.favoritos.entries()].filter(([, f]) => f.alertas).map(([id]) => id);
  if (!ids.length || !ler('moti_alertas', true)) return;
  const desde = new Date(ler('moti_visto_alertas', Date.now() - 864e5)).toISOString();
  const { count } = await sb.from('obras').select('id', { count: 'exact', head: true }).in('id', ids).gt('ultimo_cap_em', desde);
  if (count) { a.style.position = 'relative'; a.insertAdjacentHTML('beforeend', '<i class="ponto-barra" style="position:absolute;top:8px;right:30%;width:8px;height:8px;border-radius:50%;background:#ff3d6e"></i>'); }
}

// ================= OBRA =================
async function telaObra(t, id) {
  id = Number(id);
  const [{ data: o, error }, { data: caps }] = await Promise.all([
    sb.from('obras').select(CAMPOS).eq('id', id).maybeSingle(),
    sb.from('capitulos').select('id, numero, titulo, created_at').eq('obra_id', id).order('numero', { ascending: false }),
  ]);
  if (error || !o) { t.innerHTML = '<div class="vazio"><i data-lucide="book-x"></i><b>Obra não encontrada</b><br><a class="btn" href="#inicio">Voltar ao início</a></div>'; return; }
  const vistas = ler('moti_vistas_sessao', {}); if (!vistas[id]) { vistas[id] = 1; guardar('moti_vistas_sessao', vistas); sb.rpc('contar_visualizacao', { obra: id }); }
  let ordemDesc = true;
  const l = estado.leituras.get(id);
  const lidos = new Set((l?.lidos || []).map(Number));
  const primeiro = caps?.length ? caps[caps.length - 1] : null;
  const continuar = l?.capitulo_id && caps?.some((c) => c.id === l.capitulo_id) ? caps.find((c) => c.id === l.capitulo_id) : null;
  const fav = () => estado.favoritos.get(id);
  t.innerHTML = `<button class="voltar-flut" onclick="history.length>1?history.back():location.hash='inicio'" aria-label="Voltar"><i data-lucide="arrow-left"></i></button>
    <div class="acoes-flut"><button id="o-denuncia" aria-label="Denunciar"><i data-lucide="flag"></i></button></div>
    <div class="obra-topo">${img(o.banner_url || o.capa_url, o.titulo)}</div>
    <div class="obra-cab">
      <div class="tipo">${NOME_TIPO[o.tipo] || ''}${o.classificacao && o.classificacao !== 'livre' ? ' · +' + esc(o.classificacao) : ''}</div>
      <h1>${esc(o.titulo)}</h1>
      <div class="meta"><span><i data-lucide="eye"></i>${Intl.NumberFormat('pt-BR', { notation: 'compact' }).format(o.visualizacoes || 0)}</span>
        <span><i data-lucide="layers"></i>${caps?.length || 0} capítulos</span>
        <span>${{ completo: 'Completo', hiato: 'Em hiato', em_andamento: 'Em andamento' }[o.status] || ''}</span>
        ${o.nota ? `<span><i data-lucide="star"></i>${(o.nota / 10).toFixed(1)}</span>` : ''}</div>
      ${o.autor ? `<div class="meta" style="margin-top:4px">${esc(o.autor)}${o.artista && o.artista !== o.autor ? ' · ' + esc(o.artista) : ''}</div>` : ''}
      <div class="botoes-obra">
        <a class="btn" href="${continuar ? '#ler/' + continuar.id : primeiro ? '#ler/' + primeiro.id : '#'}">${continuar ? `Continuar · Cap. ${num(continuar.numero)}` : primeiro ? 'Ler do começo' : 'Sem capítulos ainda'}</a>
        <button class="quad ${fav() ? 'on' : ''}" id="o-fav" aria-label="Salvar"><i data-lucide="${fav() ? 'check' : 'plus'}"></i></button>
        <button class="quad ${fav()?.alertas ? 'on' : ''}" id="o-sino" aria-label="Alertas"><i data-lucide="${fav()?.alertas ? 'bell-ring' : 'bell'}"></i></button>
      </div>
      <div class="chips" style="margin-top:6px">${(o.categoria_ids || []).map((c) => nomeCat(c) && `<a class="chip" href="#genero/${c}">${esc(nomeCat(c))}</a>`).join('')}</div>
      <p class="sinopse curta" id="o-sin">${esc(o.descricao || 'Sem sinopse.')}</p>
      ${(o.descricao || '').length > 160 ? '<button class="ler-mais" id="o-mais">Ler mais</button>' : ''}
    </div>
    <div class="caps-cab"><b>Capítulos</b><button id="o-ordem"><i data-lucide="arrow-down-up"></i> <span>Mais recentes</span></button></div>
    <div id="o-caps"></div>`;
  const desenharCaps = () => {
    const lista = ordemDesc ? caps || [] : [...(caps || [])].reverse();
    $('#o-caps', t).innerHTML = lista.length ? lista.map((c) => `<a class="cap-linha ${lidos.has(Number(c.numero)) ? 'lido' : ''} ${continuar?.id === c.id ? 'atual' : ''}" href="#ler/${c.id}">
      ${img(o.capa_url)}<div class="t"><b>Capítulo ${num(c.numero)}${c.titulo ? ' — ' + esc(c.titulo) : ''}</b><small>${atras(c.created_at)}${continuar?.id === c.id ? ' · lendo' : ''}</small></div>
      ${recente(c.created_at) ? '<span class="novo">NOVO</span>' : ''}</a>`).join('')
      : '<div class="vazio" style="padding:50px"><i data-lucide="hourglass"></i><b>Capítulos em breve</b></div>';
  };
  desenharCaps();
  $('#o-ordem', t).onclick = (e) => { ordemDesc = !ordemDesc; e.currentTarget.querySelector('span').textContent = ordemDesc ? 'Mais recentes' : 'Primeiro'; desenharCaps(); };
  $('#o-mais', t)?.addEventListener('click', (e) => { $('#o-sin', t).classList.toggle('curta'); e.target.textContent = $('#o-sin', t).classList.contains('curta') ? 'Ler mais' : 'Mostrar menos'; });
  const atualizarBotoes = () => {
    $('#o-fav', t).className = 'quad ' + (fav() ? 'on' : ''); $('#o-fav', t).innerHTML = `<i data-lucide="${fav() ? 'check' : 'plus'}"></i>`;
    $('#o-sino', t).className = 'quad ' + (fav()?.alertas ? 'on' : ''); $('#o-sino', t).innerHTML = `<i data-lucide="${fav()?.alertas ? 'bell-ring' : 'bell'}"></i>`;
  };
  $('#o-fav', t).onclick = async () => {
    if (!exigirLogin('Entre para salvar obras na sua lista.')) return;
    if (fav()) { await sb.from('favoritos').delete().eq('obra_id', id); estado.favoritos.delete(id); aviso('Removida da sua lista'); }
    else { const { data: f, error: e } = await sb.from('favoritos').insert({ obra_id: id }).select().single(); if (e) return aviso('Erro: ' + e.message); estado.favoritos.set(id, f); aviso('Salva na sua lista 💗'); }
    atualizarBotoes();
  };
  $('#o-sino', t).onclick = async () => {
    if (!exigirLogin('Entre para receber alertas de capítulos novos.')) return;
    if (!fav()) { const { data: f } = await sb.from('favoritos').insert({ obra_id: id, alertas: true }).select().single(); estado.favoritos.set(id, f); }
    else { const novo = !fav().alertas; await sb.from('favoritos').update({ alertas: novo }).eq('obra_id', id); fav().alertas = novo; }
    aviso(fav()?.alertas ? 'Alertas ativados 🔔' : 'Alertas desativados'); atualizarBotoes();
  };
  $('#o-denuncia', t).onclick = () => denunciar(id, null, o.titulo);
}
function denunciar(obraId, capId, titulo) {
  if (!exigirLogin('Entre para enviar uma denúncia.')) return;
  const c = abrirFolha(`<h2>Denunciar</h2><p class="sub">${esc(titulo)}${capId ? ' · este capítulo' : ''}</p>
    <div class="chips" id="d-mot">${['Páginas faltando', 'Imagens quebradas', 'Ordem errada', 'Capítulo errado', 'Conteúdo impróprio', 'Outro'].map((m) => `<button class="chip" data-m="${m}">${m}</button>`).join('')}</div>
    <div class="campo" style="margin-top:14px;height:auto;padding:10px 14px"><input id="d-txt" placeholder="Detalhes (opcional)"/></div>
    <button class="btn" id="d-ok">Enviar denúncia</button>`);
  let motivo = '';
  $$('[data-m]', c).forEach((b) => (b.onclick = () => { motivo = b.dataset.m; $$('[data-m]', c).forEach((x) => x.classList.toggle('ativo', x === b)); }));
  $('#d-ok', c).onclick = async () => {
    if (!motivo) return aviso('Escolha um motivo.');
    const { error } = await sb.rpc('denunciar', { obra: obraId, capitulo: capId, motivo: [motivo, $('#d-txt').value.trim()].filter(Boolean).join(' — ') });
    fecharFolha(); aviso(error ? 'Erro: ' + error.message : 'Denúncia enviada. Obrigado! 🌸');
  };
}

// ================= LEITOR =================
async function telaLeitor(t, capId) {
  capId = Number(capId);
  const { data: cap } = await sb.from('capitulos').select('id, numero, titulo, paginas, obra_id').eq('id', capId).maybeSingle();
  if (!cap) { t.innerHTML = '<div class="vazio"><i data-lucide="file-x"></i><b>Capítulo indisponível</b><br><a class="btn" href="#inicio">Início</a></div>'; return; }
  const [{ data: obra }, { data: todos }] = await Promise.all([
    sb.from('obras').select('id, titulo').eq('id', cap.obra_id).maybeSingle(),
    sb.from('capitulos').select('id, numero').eq('obra_id', cap.obra_id).order('numero'),
  ]);
  const i = (todos || []).findIndex((c) => c.id === capId);
  const ant = i > 0 ? todos[i - 1] : null, prox = i >= 0 && i < todos.length - 1 ? todos[i + 1] : null;
  t.className = 'leitor';
  t.innerHTML = `<div class="leitor-prog" id="r-prog"></div>
    <div class="leitor-barra-t"><button onclick="location.hash='obra/${cap.obra_id}'" aria-label="Voltar"><i data-lucide="arrow-left"></i></button>
      <div class="tt"><b>${esc(obra?.titulo || '')}</b><small>Capítulo ${num(cap.numero)}${cap.titulo ? ' — ' + esc(cap.titulo) : ''}</small></div>
      <button id="r-den" aria-label="Denunciar"><i data-lucide="flag"></i></button></div>
    <div class="leitor-paginas" id="r-pags">${cap.paginas.map((p, n) => `<img src="${esc(p)}" alt="Página ${n + 1}" ${n > 2 ? 'loading="lazy"' : ''} decoding="async" referrerpolicy="no-referrer" onload="this.dataset.ok=1"/>`).join('')}</div>
    <div class="fim-cap"><img src="img/moti.webp" alt=""/><b>Fim do capítulo ${num(cap.numero)}</b>
      ${prox ? `<a class="btn" href="#ler/${prox.id}">Próximo: Capítulo ${num(prox.numero)}</a>` : '<p style="color:#9d8e99;margin-bottom:14px">Você está em dia! Ative os alertas para saber do próximo.</p><a class="btn cinza" href="#obra/' + cap.obra_id + '">Voltar à obra</a>'}</div>
    <div class="leitor-barra-b">
      <button ${ant ? `onclick="location.hash='ler/${ant.id}'"` : 'disabled'}><i data-lucide="chevron-left"></i> Anterior</button>
      <button onclick="location.hash='obra/${cap.obra_id}'" aria-label="Lista de capítulos"><i data-lucide="list"></i></button>
      <button ${prox ? `onclick="location.hash='ler/${prox.id}'"` : 'disabled'}>Próximo <i data-lucide="chevron-right"></i></button></div>`;
  $('#r-den', t).onclick = () => denunciar(cap.obra_id, cap.id, obra?.titulo || '');
  // toque no meio esconde/mostra as barras; rolando para baixo esconde
  $('#r-pags', t).onclick = () => t.classList.toggle('limpo');
  let ultY = 0, marcado = false;
  const aoRolar = () => {
    if (!document.body.contains(t)) return removeEventListener('scroll', aoRolar);
    const max = document.documentElement.scrollHeight - innerHeight;
    const p = max > 0 ? scrollY / max : 1;
    $('#r-prog', t).style.width = (p * 100).toFixed(1) + '%';
    if (scrollY > ultY + 12 && scrollY > 120) t.classList.add('limpo'); else if (scrollY < ultY - 30) t.classList.remove('limpo');
    ultY = scrollY;
    if (!marcado && p > 0.92) { marcado = true; salvarLeitura(cap, 1, true); }
  };
  addEventListener('scroll', aoRolar, { passive: true });
  salvarLeitura(cap, 0, false);
}
async function salvarLeitura(cap, progresso, terminou) {
  if (!estado.usuario) return;
  const atual = estado.leituras.get(cap.obra_id);
  const lidos = new Set((atual?.lidos || []).map(Number));
  if (terminou) lidos.add(Number(cap.numero));
  const linha = { obra_id: cap.obra_id, capitulo_id: cap.id, numero: cap.numero, progresso, lidos: [...lidos], atualizado_em: new Date().toISOString() };
  estado.leituras.set(cap.obra_id, { ...atual, ...linha });
  await sb.from('leituras').upsert(linha, { onConflict: 'user_id,obra_id' });
}

// ================= PERFIL =================
async function telaPerfil(t) {
  const u = estado.usuario, nome = estado.perfil?.nome || u?.email?.split('@')[0];
  const alertas = ler('moti_alertas', true);
  const redes = [['discord', 'Discord', 'message-circle'], ['instagram', 'Instagram', 'instagram'], ['apoio', 'Apoie a MotiScan', 'heart-handshake']].filter(([k]) => estado.config[k]);
  t.innerHTML = `<div class="titulo-tela">Perfil</div>
    <div class="perfil-cab"><div class="av">${u ? esc(nome[0].toUpperCase()) : '<i data-lucide="user"></i>'}</div>
      <div>${u ? `<b>${esc(nome)}</b><small>${esc(u.email)}</small>` : '<b>Visitante</b><small>Entre para salvar suas leituras</small>'}</div></div>
    ${u ? '' : '<div style="padding:0 16px 16px;display:grid;gap:10px"><button class="btn" id="p-entrar">Entrar</button><button class="btn contorno" id="p-criar">Criar conta</button></div>'}
    <div class="menu-lista">
      <a href="#minhas/lendo"><i data-lucide="book-open"></i> Continuar lendo <span class="dir">${estado.leituras.size} <i data-lucide="chevron-right"></i></span></a>
      <a href="#minhas"><i data-lucide="heart"></i> Minha lista <span class="dir">${estado.favoritos.size} <i data-lucide="chevron-right"></i></span></a>
      <button id="p-alertas"><i data-lucide="bell"></i> Alertas de capítulos <span class="dir"><span class="chave ${alertas ? 'on' : ''}"></span></span></button>
      ${redes.map(([k, n, ic]) => `<a href="${esc(estado.config[k])}" target="_blank" rel="noopener"><i data-lucide="${ic}"></i> ${n} <span class="dir"><i data-lucide="external-link"></i></span></a>`).join('')}
      <button id="p-cache"><i data-lucide="brush-cleaning"></i> Limpar dados do app</button>
      ${u ? '<button id="p-sair"><i data-lucide="log-out"></i> Sair da conta</button>' : ''}
    </div>
    <p class="versao">MotiScan · versão ${window.MOTI.VERSAO}</p>`;
  $('#p-entrar', t)?.addEventListener('click', () => abrirLogin('entrar'));
  $('#p-criar', t)?.addEventListener('click', () => abrirLogin('criar'));
  $('#p-alertas', t).onclick = (e) => { const v = !ler('moti_alertas', true); guardar('moti_alertas', v); $('.chave', e.currentTarget).classList.toggle('on', v); if (v) try { window.Android?.pedirNotificacoes?.(); } catch (_) {} };
  $('#p-cache', t).onclick = () => { ['moti_tipo', 'moti_vistas_sessao', 'moti_sino_perguntado'].forEach((k) => localStorage.removeItem(k)); cacheVistas.clear(); aviso('Pronto! Dados temporários limpos.'); };
  $('#p-sair', t)?.addEventListener('click', async () => {
    await sb.auth.signOut(); estado.usuario = null; estado.perfil = null; estado.leituras.clear(); estado.favoritos.clear();
    cacheVistas.clear(); aviso('Você saiu da conta'); location.hash = 'inicio'; navegar();
  });
}

// ================= INÍCIO DO APP =================
sb.auth.onAuthStateChange((ev, s) => { if (ev === 'SIGNED_OUT') estado.usuario = null; else if (s?.user) estado.usuario = s.user; });
const [{ data: { session } }] = await Promise.all([sb.auth.getSession(), carregarBase().catch(() => {})]);
estado.usuario = session?.user || null;
if (estado.usuario) {
  const { data: p } = await sb.from('perfis').select('nome, cargo').eq('id', estado.usuario.id).maybeSingle();
  estado.perfil = p; carregarBiblioteca();
}
if (estado.usuario || ler('moti_explorou')) { mostrarApp(); await navegar(); }
else await mostrarEntrada();
fecharAbertura();
document.addEventListener('visibilitychange', () => { if (!document.hidden && estado.usuario) atualizarSinoMinhas(); });
})();
