// Trabalhador da Central de Capas (v3.5): roda fora da tela, então o painel não trava enquanto calcula.
// Recebe um capítulo (lista de páginas), baixa as páginas, acha o melhor retrato e devolve o resultado.
// O algoritmo é o mesmo do servidor e do app (js/rostos.js).
const VER = new URL(self.location.href).searchParams.get('v') || '';
importScripts('rostos.js' + (VER ? '?v=' + VER : ''));

let carregado = null;
const LARGURA = 300;

async function baixar(url, auth) {
  try {
    const r = await fetch(url, { mode: 'cors', credentials: 'omit' });
    if (r.ok) return await r.blob();
    // página que não existe mais no site: não adianta tentar pelo proxy
    if (r.status === 404 || r.status === 410) throw Object.assign(new Error(`não consegui abrir a página (${r.status})`), { definitivo: true });
  } catch (e) {
    if (e.definitivo) throw e;
  }
  // sem CORS ou recusada: tenta pelo proxy da equipe (função imagem-proxy, só para quem está logado no painel)
  if (!auth?.token) throw new Error('não consegui abrir a página');
  const r = await fetch(`${auth.base}/functions/v1/imagem-proxy?url=${encodeURIComponent(url)}`,
    { headers: { Authorization: `Bearer ${auth.token}`, apikey: auth.chave } });
  if (!r.ok) throw new Error(`não consegui abrir a página (${r.status})`);
  return r.blob();
}

/** Bitmap da página → cinza + RGBA na largura de análise (igual ao app: páginas gigantes só até 22× a largura). */
function paraAnalise(bmp) {
  const w = LARGURA; const h0 = Math.max(1, Math.round(bmp.height * (w / bmp.width))); const h = Math.min(h0, w * 22);
  const cv = new OffscreenCanvas(w, h); const cx = cv.getContext('2d', { willReadFrequently: true });
  cx.drawImage(bmp, 0, 0, w, h0);
  const px = cx.getImageData(0, 0, w, h).data;
  const cinza = new Uint8Array(w * h);
  for (let i = 0, j = 0; i < cinza.length; i++, j += 4) cinza[i] = (px[j] * 299 + px[j + 1] * 587 + px[j + 2] * 114) / 1000;
  return { cinza, rgba: px, w, h };
}
async function pagina(url, auth) {
  const blob = await baixar(url, auth);
  const bmp = await createImageBitmap(blob);
  try { return { ...paraAnalise(bmp), blob }; } finally { bmp.close(); }
}

/** Ferramenta de rosto do painel: todos os rostos de UMA página, cada um com a miniatura nítida do recorte. */
async function rostosDaUrl({ url, auth, max = 6 }) {
  const bmp = await createImageBitmap(await baixar(url, auth));
  try {
    const p = paraAnalise(bmp);
    const itens = [];
    for (const r of Rostos.rostosDaPagina(p).slice(0, max)) {
      const e = Rostos.enquadrar(p.w, p.h, r);
      itens.push({ nota: r.nota, chance: r.chance, fofura: r.fofura, ...e, mini: await Rostos.miniaturaBlob(bmp, e, 144) });
    }
    return { url, itens };
  } finally { bmp.close(); }
}

/** Melhor retrato do capítulo: olha até 24 páginas espalhadas, baixando 2 à frente enquanto analisa. */
async function capitulo({ id, paginas, auth }) {
  const ordem = Rostos.ordemPaginas(paginas.length);
  const buscar = (k) => (k < ordem.length ? pagina(paginas[ordem[k]], auth).then((p) => ({ p }), (e) => ({ e })) : null);
  const fila = [buscar(0), buscar(1)];
  let melhor = null, vistas = 0, blobMelhor = null; const erros = [];
  for (let k = 0; k < ordem.length; k++) {
    const atual = await fila.shift(); fila.push(buscar(k + 2));
    if (atual.e) { erros.push(atual.e.message); if (!melhor && erros.length >= 6) break; continue; }
    vistas++;
    const c = Rostos.melhorDaPagina(atual.p, paginas[ordem[k]]); delete c.face;
    if (!melhor || c.nota > melhor.nota) { melhor = c; blobMelhor = atual.p.blob; }
    if (melhor.rosto && vistas >= Rostos.MIN_PAGINAS && melhor.nota >= Rostos.EXCELENTE) break;
  }
  // miniatura pronta (~8 KB) do recorte escolhido: o app mostra ela em vez de baixar a página inteira
  let mini = null;
  if (melhor && blobMelhor) {
    try { const bmp = await createImageBitmap(blobMelhor); try { mini = await Rostos.miniaturaBlob(bmp, melhor); } finally { bmp.close(); } } catch (_) { /* sem miniatura: o app usa a página */ }
  }
  return { id, melhor, erros, vistas, mini };
}

/** Uma página já baixada (a Central baixa na página principal e reparte a análise entre os trabalhadores). */
async function analisarBlob({ blob, url }) {
  const bmp = await createImageBitmap(blob);
  try { const c = Rostos.melhorDaPagina(paraAnalise(bmp), url); delete c.face; return { melhor: c }; } finally { bmp.close(); }
}
/** Miniatura (~6 KB) do recorte escolhido, de uma página já baixada. */
async function miniDoBlob({ blob, melhor }) {
  const bmp = await createImageBitmap(blob);
  try { return { mini: await Rostos.miniaturaBlob(bmp, melhor) }; } finally { bmp.close(); }
}

/** Só a miniatura de uma capa que já está escolhida (capas da equipe, por exemplo). */
async function soMiniatura({ id, capa, auth }) {
  const bmp = await createImageBitmap(await baixar(capa.url, auth));
  try { return { id, mini: await Rostos.miniaturaBlob(bmp, capa) }; } finally { bmp.close(); }
}

self.onmessage = async (e) => {
  try {
    carregado = carregado || Rostos.carregar('../assets/lbpcascade_animeface.xml' + (VER ? '?v=' + VER : ''));
    await carregado;
    const d = e.data;
    const r = d.tipo === 'analisar' ? analisarBlob(d) : d.tipo === 'mini' ? miniDoBlob(d) : d.tipo === 'rostos' ? rostosDaUrl(d) : d.capa ? soMiniatura(d) : capitulo(d);
    self.postMessage({ ok: true, job: d.job, ...(await r) });
  } catch (err) {
    self.postMessage({ ok: false, job: e.data?.job, id: e.data?.id, url: e.data?.url, erro: err?.message || String(err) });
  }
};
