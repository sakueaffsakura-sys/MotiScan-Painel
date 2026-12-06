// Detector de rostos de anime/mangá/manhwa no navegador (mesma lógica do app, conferida contra o OpenCV).
// Classificador: lbpcascade_animeface (MIT, nagadomi). Funciona em escala de cinza com imagem integral.
(function (raiz) {
  'use strict';
  let cascata = null;

  function lerCascata(xml) {
    const est = []; const feats = []; let tam = 24; let atual = null; let limiar = 0; let nos = null;
    const re = /<(width|stageThreshold|internalNodes|leafValues|rect)>([\s\S]*?)<\/\1>/g;
    let m;
    while ((m = re.exec(xml))) {
      const t = m[2].trim();
      if (m[1] === 'width') tam = parseInt(t, 10);
      else if (m[1] === 'stageThreshold') { if (atual) est.push({ limiar, fracos: atual }); limiar = Math.fround(parseFloat(t) - 1e-5) /* OpenCV tira 1e-5 do limiar */; atual = []; }
      else if (m[1] === 'internalNodes') nos = t.split(/\s+/).map((x) => parseInt(x, 10));
      else if (m[1] === 'leafValues') { const f = t.split(/\s+/).map(parseFloat); atual.push({ feat: nos[2], sub: Int32Array.from(nos.slice(3, 11)), l0: Math.fround(f[0]), l1: Math.fround(f[1]) }); }
      else if (m[1] === 'rect') feats.push(t.split(/\s+/).map((x) => parseInt(x, 10)));
    }
    if (atual) est.push({ limiar, fracos: atual });
    return { est, feats, tam };
  }

  function equalizar(g) {
    const hist = new Int32Array(256); for (let i = 0; i < g.length; i++) hist[g[i]]++;
    let primeiro = 0; while (primeiro < 255 && !hist[primeiro]) primeiro++;
    const base = hist[primeiro]; const total = g.length; const lut = new Uint8Array(256); let ac = 0;
    for (let i = 0; i < 256; i++) { ac += hist[i]; lut[i] = Math.max(0, Math.min(255, Math.round(((ac - base) / Math.max(1, total - base)) * 255))); }
    for (let i = 0; i < g.length; i++) g[i] = lut[g[i]];
  }

  function reduzir(g, w, h, nw, nh) {
    const out = new Uint8Array(nw * nh); const sx = w / nw; const sy = h / nh;
    for (let y = 0; y < nh; y++) {
      const fy = Math.min(Math.max((y + 0.5) * sy - 0.5, 0), h - 1); const y0 = fy | 0; const y1 = Math.min(y0 + 1, h - 1); const dy = fy - y0;
      for (let x = 0; x < nw; x++) {
        const fx = Math.min(Math.max((x + 0.5) * sx - 0.5, 0), w - 1); const x0 = fx | 0; const x1 = Math.min(x0 + 1, w - 1); const dx = fx - x0;
        const a = g[y0 * w + x0], b = g[y0 * w + x1], c = g[y1 * w + x0], d = g[y1 * w + x1];
        out[y * nw + x] = Math.round((a * (1 - dx) + b * dx) * (1 - dy) + (c * (1 - dx) + d * dx) * dy);
      }
    }
    return out;
  }

  function passa(ii, iw, x, y) {
    const { est, feats } = cascata;
    for (let e = 0; e < est.length; e++) {
      let s = 0; const fr = est[e].fracos;
      for (let k = 0; k < fr.length; k++) {
        const f = fr[k]; const r = feats[f.feat]; const bx = x + r[0], by = y + r[1], fw = r[2], fh = r[3];
        const blk = (i, j) => { const a = bx + i * fw, b = by + j * fh; return ii[(b + fh) * iw + a + fw] - ii[b * iw + a + fw] - ii[(b + fh) * iw + a] + ii[b * iw + a]; };
        const c = blk(1, 1);
        const cod = (blk(0, 0) >= c ? 128 : 0) | (blk(1, 0) >= c ? 64 : 0) | (blk(2, 0) >= c ? 32 : 0) | (blk(2, 1) >= c ? 16 : 0) |
          (blk(2, 2) >= c ? 8 : 0) | (blk(1, 2) >= c ? 4 : 0) | (blk(0, 2) >= c ? 2 : 0) | (blk(0, 1) >= c ? 1 : 0);
        s += (f.sub[cod >> 5] >>> (cod & 31)) & 1 ? f.l0 : f.l1; // soma em double de folhas float (igual ao OpenCV)
      }
      if (s < est[e].limiar) return e; // estágio em que falhou
    }
    return -1; // passou em todos
  }

  function agrupar(c, vizMin) {
    const n = c.length; if (!n) return [];
    const pai = Array.from({ length: n }, (_, i) => i);
    const r = (i) => { while (pai[i] !== i) { pai[i] = pai[pai[i]]; i = pai[i]; } return i; };
    for (let i = 0; i < n; i++) for (let j = i + 1; j < n; j++) {
      const a = c[i], b = c[j]; const d = 0.2 * Math.min(a[2], b[2]);
      if (Math.abs(a[0] - b[0]) <= d && Math.abs(a[1] - b[1]) <= d && Math.abs(a[0] + a[2] - b[0] - b[2]) <= d && Math.abs(a[1] + a[2] - b[1] - b[2]) <= d) pai[r(i)] = r(j);
    }
    const grupos = {}; c.forEach((x, i) => (grupos[r(i)] = grupos[r(i)] || []).push(x));
    const rostos = Object.values(grupos).filter((g) => g.length > vizMin).map((g) => ({
      x: Math.round(g.reduce((s, v) => s + v[0], 0) / g.length), y: Math.round(g.reduce((s, v) => s + v[1], 0) / g.length),
      lado: Math.round(g.reduce((s, v) => s + v[2], 0) / g.length), vizinhos: g.length,
    }));
    return rostos.filter((q) => !rostos.some((o) => o !== q && o.vizinhos >= q.vizinhos && o.lado > q.lado &&
      q.x >= o.x - o.lado / 5 && q.y >= o.y - o.lado / 5 && q.x + q.lado <= o.x + o.lado * 1.2 && q.y + q.lado <= o.y + o.lado * 1.2));
  }

  /** cinza: Uint8Array (0–255), w×h. Devolve [{x,y,lado,vizinhos}] na escala da imagem. */
  function detectar(cinza, w, h, opcoes = {}) {
    if (!cascata) throw new Error('Detector não carregado');
    const ladoMin = opcoes.ladoMin || 24; const vizMin = opcoes.vizinhos ?? 3; const tam = cascata.tam;
    const g = Uint8Array.from(cinza); if (opcoes.equalizar !== false) equalizar(g);
    // escalas iguais às do OpenCV: 1; 1,1; 1,21… (em double, guardadas em float), pulando as janelas menores que ladoMin
    const cand = []; let fator = 1;
    for (;; fator *= 1.1) {
      const escala = Math.fround(fator);
      if (Math.round(tam * fator) < ladoMin) continue;
      const sw = Math.round(w / escala), sh = Math.round(h / escala);
      if (sw < tam || sh < tam) break;
      const im = escala === 1 ? g : reduzir(g, w, h, sw, sh);
      const iw = sw + 1; const ii = new Int32Array(iw * (sh + 1));
      for (let y = 0; y < sh; y++) { let s = 0; for (let x = 0; x < sw; x++) { s += im[y * sw + x]; ii[(y + 1) * iw + x + 1] = ii[y * iw + x + 1] + s; } }
      const passo = escala > 2 ? 1 : 2;
      for (let y = 0; y <= sh - tam; y += passo) for (let x = 0; x <= sw - tam; x += passo) {
        const r = passa(ii, iw, x, y);
        if (r < 0) cand.push([Math.round(x * escala), Math.round(y * escala), Math.round(tam * escala)]);
        else if (r === 0) x += passo; // caiu logo no 1º teste: pula a vizinha (igual ao OpenCV, bem mais rápido)
      }
    }
    return opcoes.bruto ? cand : agrupar(cand, vizMin);
  }

  /** Quanto o rosto "diz": traços fortes (olhos, boca) — usado para escolher o mais expressivo. */
  function notaRosto(cinza, w, r) {
    const s = Math.max(1, Math.round(r.lado / 24)); let soma = 0, n = 0;
    for (let y = r.y; y < r.y + r.lado - s && (y + s) * w < cinza.length; y += s)
      for (let x = r.x; x < r.x + r.lado - s && x + s < w; x += s) { const l = cinza[y * w + x]; soma += Math.abs(l - cinza[y * w + x + s]) + Math.abs(l - cinza[(y + s) * w + x]); n++; }
    return (n ? soma / n / 40 : 0) + r.vizinhos * 0.05;
  }

  // ---------- Capa = melhor RETRATO do capítulo (versão 3.5; igual ao servidor retrato.py e ao app) ----------
  const VERSAO = '3.5', MAX_PAGINAS = 24, MIN_PAGINAS = 12, EXCELENTE = 20.5;
  const lum = (r, g, b) => 0.299 * r + 0.587 * g + 0.114 * b;
  function ehPele(r, g, b) {
    const claro = r > 200 && g > 165 && b > 130 && r - b >= 18 && r - b <= 95 && r - g >= 6 && r - g <= 60;
    const medio = r > 120 && g > 70 && b > 45 && r - g >= 12 && r - g <= 80 && g >= b - 5 && r - b >= 25 && r - b <= 130;
    return r >= 90 && r > g && r > b && (claro || medio);
  }
  /** Páginas a olhar, em ordem que cobre o capítulo todo cedo (1/2, 1/4, 3/4, 1/8…); pula a 1ª e as últimas (créditos/anúncios). */
  function ordemPaginas(n, maximo = MAX_PAGINAS) {
    if (n <= 3) return Array.from({ length: n }, (_, i) => i);
    const ini = n > 6 ? 1 : 0; const fim = n - (n > 12 ? 3 : n > 6 ? 2 : 1);
    if (fim <= ini) return [ini];
    const vao = fim - ini; const ordem = []; const vistos = new Set();
    for (let k = 1; ordem.length < Math.min(maximo, vao) && k < 4096; k++) {
      let v = 0, d = 0.5, i = k;
      while (i) { if (i & 1) v += d; d /= 2; i >>= 1; }
      const idx = ini + Math.min(vao - 1, Math.floor(v * vao));
      if (!vistos.has(idx)) { vistos.add(idx); ordem.push(idx); }
    }
    return ordem;
  }
  /** Sem rosto: nota do quadrado (pele ~32%, traços e cor junto da pele, contraste; fundo liso perde). px = RGBA. */
  function notaPx(px, w, h, topo, lado) {
    const s = Math.max(1, Math.floor(w / 40)); const lu = (i) => lum(px[i], px[i + 1], px[i + 2]);
    let n = 0, bordas = 0, cor = 0, soma = 0, soma2 = 0, tracos = 0, olhos = 0, fb = 0, fp = 0, fpele = 0;
    for (let y = topo; y < topo + lado - s && y + s < h; y += s) {
      for (let x = 0; x < w - s; x += s) {
        const i = (y * w + x) * 4, d = i + s * 4, b = i + s * w * 4;
        const r = px[i], g = px[i + 1], bl = px[i + 2], l = lu(i);
        n++; bordas += Math.abs(l - lu(d)) + Math.abs(l - lu(b)); cor += Math.abs(r - g) + Math.abs((r + g) / 2 - bl);
        soma += l; soma2 += l * l;
        if (ehPele(r, g, bl)) fpele++;
        else if (ehPele(px[d], px[d + 1], px[d + 2]) || ehPele(px[b], px[b + 1], px[b + 2])) {
          if (l < 75) tracos++;
          if (Math.max(r, g, bl) - Math.min(r, g, bl) > 70 && l >= 40 && l <= 210) olhos++;
        }
        if (l > 232) fb++; if (l < 22) fp++;
      }
    }
    if (!n) return -1e9;
    tracos /= n; olhos /= n; fb /= n; fp /= n; fpele /= n;
    const media = soma / n, desvio = Math.sqrt(Math.max(0, soma2 / n - media * media));
    let nota = 2.2 * Math.exp(-(((fpele - 0.32) / 0.17) ** 2)) + Math.min(tracos, 0.12) * 22 + Math.min(olhos, 0.08) * 18;
    nota += desvio / 70 + bordas / n / 30 + cor / n / 120;
    if (fpele < 0.06) nota -= 1.2;
    nota -= Math.max(0, fpele - 0.6) * 5 + Math.max(0, fb - 0.4) * 3.2 + Math.max(0, fp - 0.45) * 3.2;
    if (desvio < 14) nota -= 1.5;
    return nota;
  }
  // pontos de amostra (passo s) dentro do retângulo, com vizinho da direita e de baixo dentro da página
  function grade(w, h, x0, y0, x1, y1, s) {
    const ys = [], xs = [];
    for (let y = Math.trunc(y0); y < Math.trunc(y1); y += s) if (y >= 0 && y + s < h) ys.push(y);
    for (let x = Math.trunc(x0); x < Math.trunc(x1); x += s) if (x >= 0 && x + s < w) xs.push(x);
    return [ys, xs];
  }
  /** Quadrado do retrato: rosto centralizado, cabelo e queixo dentro (ou o quadrado escolhido pelo enquadramento inteligente). */
  function recorte(w, h, r) {
    if (r.quadro) return { ...r.quadro, cx: r.quadro.rx0 + r.quadro.lado / 2, cy: r.quadro.ry0 + r.quadro.lado / 2 };
    const lado = Math.min(Math.max(r.lado * 1.9, w * 0.3), w);
    const cx = r.x + r.lado / 2, cy = r.y + r.lado * 0.45;
    const rx0 = Math.min(Math.max(cx - lado / 2, 0), w - lado);
    const ry0 = Math.min(Math.max(cy - lado / 2, 0), Math.max(0, h - lado));
    return { lado, rx0, ry0, cx, cy };
  }
  /** Medidas do rosto e do recorte (largura de análise), iguais às do servidor (retrato.py). px = RGBA. */
  function medirRosto(px, w, h, r, quadro) {
    const s = Math.max(1, Math.floor(r.lado / 24));
    const [ys, xs] = grade(w, h, r.x, r.y, r.x + r.lado, r.y + r.lado, s);
    if (!ys.length || !xs.length) return null;
    let n = 0, det = 0, pele = 0, faixaN = 0, marca = 0, bochN = 0, rosa = 0, brilhoN = 0;
    const L = r.lado;
    const fy0 = r.y + L * 0.25, fy1 = r.y + L * 0.62, fx0 = r.x + L * 0.12, fx1 = r.x + L * 0.88;
    const by0 = r.y + L * 0.55, by1 = r.y + L * 0.88;
    for (const y of ys) for (const x of xs) {
      const i = (y * w + x) * 4, d = i + s * 4, b = i + s * w * 4;
      const R = px[i], G = px[i + 1], B = px[i + 2], l = lum(R, G, B);
      const ld = lum(px[d], px[d + 1], px[d + 2]), lb = lum(px[b], px[b + 1], px[b + 2]);
      det += Math.abs(l - ld) + Math.abs(l - lb); n++;
      const ehP = ehPele(R, G, B); if (ehP) pele++;
      if (y >= fy0 && y < fy1 && x >= fx0 && x < fx1) {
        faixaN++;
        if (!ehP && (l < 80 || Math.max(R, G, B) - Math.min(R, G, B) > 90)) marca++;
        // brilho nos olhos: ponto bem claro grudado em ponto escuro
        if ((l > 225 && (ld < 90 || lb < 90)) || (l < 90 && (ld > 225 || lb > 225))) brilhoN++;
      }
      // rubor: rosa/vermelho forte nas bochechas
      if (y >= by0 && y < by1 && ((x >= r.x + L * 0.08 && x < r.x + L * 0.42) || (x >= r.x + L * 0.58 && x < r.x + L * 0.92))) {
        bochN++;
        if (R >= 150 && R - G >= 45 && R - B >= 25 && l >= 110 && l <= 235) rosa++;
      }
    }
    // recorte final: branco em volta do rosto (balão, margem), tela preta e cena escura atrapalham
    const q = quadro || recorte(w, h, { x: r.x, y: r.y, lado: r.lado }); const sc = Math.max(1, Math.floor(Math.trunc(q.lado) / 30));
    const [ys2, xs2] = grade(w, h, q.rx0, q.ry0, q.rx0 + q.lado, q.ry0 + q.lado, sc);
    let branco = 0, fora = 0, preto = 0, m = 0, somaL = 0;
    for (const y of ys2) for (const x of xs2) {
      const i = (y * w + x) * 4; const l = lum(px[i], px[i + 1], px[i + 2]);
      if (!(y >= r.y && y < r.y + r.lado && x >= r.x && x < r.x + r.lado)) { fora++; if (l > 235) branco++; }
      if (l < 18) preto++; somaL += l; m++;
    }
    return {
      rel: r.lado / w, viz: r.vizinhos, detalhe: det / n, pele: pele / n, olhos: marca / Math.max(1, faixaN),
      rubor: rosa / Math.max(1, bochN), brilho: brilhoN / Math.max(1, faixaN),
      branco: fora ? branco / fora : 0, preto: m ? preto / m : 0, media: m ? somaL / m : 128,
    };
  }
  /** 0 a 1: bochechas coradas + olhos grandes e brilhantes (expressão fofa). */
  const fofura = (m) => 0.6 * Math.min(1, m.rubor / 0.12) + 0.4 * Math.min(1, m.brilho / 0.12);
  /** Nota de retrato: close grande, detecção firme, nitidez, pele com cor, olhos abertos, expressão fofa; margem/escuro/falso rosto perdem. */
  function notaRetrato(m) {
    const nOlhos = m.olhos <= 0.5 ? Math.min(1, m.olhos / 0.3) : Math.max(0, 1 - (m.olhos - 0.5) * 3);
    let nota = 10 + 4 * (Math.min(m.rel, 0.6) / 0.6) + 1.5 * Math.min(1, Math.log(1 + m.viz) / Math.log(16))
      + Math.min(1, m.detalhe / 60) + 1.8 * Math.exp(-(((m.pele - 0.45) / 0.3) ** 2)) + 1.5 * nOlhos + 1.5 * fofura(m);
    nota -= 3 * Math.max(0, m.branco - 0.35) + 4 * Math.max(0, m.preto - 0.3); // margem branca / tela preta
    if (m.media < 55) nota -= (55 - m.media) / 20;  // cena escura
    if (m.rel < 0.18) nota -= 1.5;                   // rosto pequeno: borra no zoom
    if (m.viz <= 5) nota -= 0.8;                     // detecção fraca
    if (m.pele < 0.12 && m.viz < 8) nota -= 3.5;     // vulto, objeto, olho em close
    return nota;
  }
  function avaliarRosto(px, w, h, r) { const m = medirRosto(px, w, h, r); return m ? notaRetrato(m) : -1e9; }
  /** Rosto → formato que o app/painel desenham (janela quadrada em y + zoom em volta da origem fx,fy, com o rosto no CENTRO). */
  function enquadrar(w, h, r) {
    if (r.quadro) return enquadrarQuadro(w, h, r.quadro.lado, r.quadro.rx0, r.quadro.ry0);
    const q = recorte(w, h, r);
    const zoom = Math.min(Math.max(q.lado / w, 0.3), 1);
    const topo = Math.min(Math.max(q.cy - w / 2, 0), Math.max(0, h - w));
    let fx = 0.5, fy = 0.5;
    if (zoom < 0.999) {
      fx = Math.min(Math.max((q.cx / w - zoom / 2) / (1 - zoom), 0), 1);
      fy = Math.min(Math.max(((q.cy - topo) / w - zoom / 2) / (1 - zoom), 0), 1);
    }
    return { y: topo / Math.max(1, h - w), fx, fy, zoom };
  }
  // ---------- 3.5: mais rostos (espelho e giro ±18°), verificador e enquadramento inteligente ----------
  const COS18 = 0.9510565162951535, SEN18 = 0.3090169943749474; // fixos: a mesma conta nos 3 lugares
  // verificador (regressão logística treinada em 311 candidatos conferidos a olho)
  const PESOS = { olhos: 1.6023, detalhe: 4.8958, branco: 1.5441, media: -3.1813, rubor: 2.9408, brilho: -13.0552, viz: 3.9519,
    rel: 4.341, cor_centro: 2.0474, testa: -2.7213, acordo: 3.0669, normal: 0.364 };
  const PESO_B = -9.4458, CHANCE_MIN = 0.2, DESL = [-0.3, -0.15, 0, 0.15, 0.3], TAMANHOS = [1.4, 1.65, 1.9, 2.2];
  const arred = (v) => Math.floor(v + 0.5);
  function espelhar(g, w, h) {
    const o = new Uint8Array(w * h);
    for (let y = 0; y < h; y++) { const b = y * w; for (let x = 0; x < w; x++) o[b + x] = g[b + w - 1 - x]; }
    return o;
  }
  /** Gira a página em volta do centro (vizinho mais próximo: mesmo resultado no app, no painel e no servidor). */
  function girar(g, w, h, sen) {
    const o = new Uint8Array(w * h); const cx = w / 2, cy = h / 2;
    for (let y = 0; y < h; y++) {
      const dy = y + 0.5 - cy;
      for (let x = 0; x < w; x++) {
        const dx = x + 0.5 - cx;
        const sx = Math.min(Math.max(Math.floor(COS18 * dx - sen * dy + cx), 0), w - 1);
        const sy = Math.min(Math.max(Math.floor(sen * dx + COS18 * dy + cy), 0), h - 1);
        o[y * w + x] = g[sy * w + sx];
      }
    }
    return o;
  }
  /** Rostos na página normal, espelhada e girada ±18°; o mesmo rosto achado em várias vira um só (caixa média). */
  function candidatos(cinza, w, h) {
    const op = { ladoMin: Math.max(24, Math.trunc(w * 0.15)) };
    const lista = [];
    for (const r of detectar(cinza, w, h, op)) lista.push([0, r.x, r.y, r.lado, r.vizinhos]);
    for (const r of detectar(espelhar(cinza, w, h), w, h, op)) lista.push([1, w - r.x - r.lado, r.y, r.lado, r.vizinhos]);
    for (const [k, sen] of [[2, -SEN18], [3, SEN18]]) {
      for (const r of detectar(girar(cinza, w, h, sen), w, h, op)) {
        const dx = r.x + r.lado / 2 - w / 2, dy = r.y + r.lado / 2 - h / 2;
        const px = COS18 * dx - sen * dy + w / 2, py = sen * dx + COS18 * dy + h / 2;
        lista.push([k, arred(px - r.lado / 2), arred(py - r.lado / 2), r.lado, r.vizinhos]);
      }
    }
    lista.sort((a, b) => { for (let i = 0; i < 5; i++) if (a[i] !== b[i]) return a[i] - b[i]; return 0; });
    const grupos = [];
    for (const c of lista) {
      let achou = false;
      for (const g of grupos) {
        const g0 = g[0]; const m = Math.max(c[3], g0[3]);
        if (Math.abs(c[1] + c[3] / 2 - g0[1] - g0[3] / 2) < 0.35 * m && Math.abs(c[2] + c[3] / 2 - g0[2] - g0[3] / 2) < 0.35 * m &&
          c[3] / g0[3] > 0.67 && c[3] / g0[3] < 1.5) { g.push(c); achou = true; break; }
      }
      if (!achou) grupos.push([c]);
    }
    return grupos.map((g) => {
      let W = 0, sx = 0, sy = 0, sl = 0, vm = 0, normal = 0;
      for (const c of g) { W += c[4]; sx += c[1] * c[4]; sy += c[2] * c[4]; sl += c[3] * c[4]; vm = Math.max(vm, c[4]); if (c[0] === 0) normal = 1; }
      return { x: arred(sx / W), y: arred(sy / W), lado: arred(sl / W), vizinhos: vm, acordo: Math.min(g.length, 4) / 4, normal };
    });
  }
  /** Rosto reduzido a 24×24 (média de blocos inteiros, pela imagem integral). null se for pequeno demais. px = RGBA. */
  function grade24(px, w, h, x, y, lado) {
    const x0 = Math.max(0, x), y0 = Math.max(0, y), x1 = Math.min(w, x + lado), y1 = Math.min(h, y + lado);
    if (x1 - x0 < 24 || y1 - y0 < 24) return null;
    const H = y1 - y0, W = x1 - x0, iw = W + 1;
    const ii = [new Float64Array(iw * (H + 1)), new Float64Array(iw * (H + 1)), new Float64Array(iw * (H + 1))];
    for (let c = 0; c < 3; c++) {
      const I = ii[c];
      for (let yy = 0; yy < H; yy++) {
        let lin = 0;
        for (let xx = 0; xx < W; xx++) { lin += px[((y0 + yy) * w + x0 + xx) * 4 + c]; I[(yy + 1) * iw + xx + 1] = I[yy * iw + xx + 1] + lin; }
      }
    }
    const out = new Float64Array(24 * 24 * 3);
    for (let i = 0; i < 24; i++) {
      const a = Math.floor(i * H / 24), b = Math.floor((i + 1) * H / 24);
      for (let j = 0; j < 24; j++) {
        const c0 = Math.floor(j * W / 24), d = Math.floor((j + 1) * W / 24); const area = (b - a) * (d - c0);
        for (let c = 0; c < 3; c++) { const I = ii[c]; out[(i * 24 + j) * 3 + c] = (I[b * iw + d] - I[a * iw + d] - I[b * iw + c0] + I[a * iw + c0]) / area; }
      }
    }
    return out;
  }
  /** 0 a 1: chance de ser rosto de verdade (verificador). */
  function chanceRosto(m, q, cand, w) {
    const L = (i, j) => { const k = (i * 24 + j) * 3; return 0.299 * q[k] + 0.587 * q[k + 1] + 0.114 * q[k + 2]; };
    const S = (i, j) => { const k = (i * 24 + j) * 3; return Math.max(q[k], q[k + 1], q[k + 2]) - Math.min(q[k], q[k + 1], q[k + 2]); };
    let cor = 0, n = 0, s1 = 0, s2 = 0;
    for (let i = 6; i < 20; i++) for (let j = 5; j < 19; j++) { n++; if (S(i, j) >= 18 && L(i, j) > 60) cor++; }
    for (let i = 0; i < 6; i++) for (let j = 3; j < 21; j++) s1 += L(i, j);
    for (let i = 6; i < 15; i++) for (let j = 3; j < 21; j++) s2 += L(i, j);
    const f = { olhos: m.olhos, detalhe: m.detalhe / 60, branco: m.branco, media: m.media / 255, rubor: m.rubor, brilho: m.brilho,
      viz: Math.log(1 + m.viz) / Math.log(16), rel: cand.lado / w, cor_centro: cor / n, testa: (s1 / 108 - s2 / 162) / 255,
      acordo: cand.acordo, normal: cand.normal };
    let z = PESO_B;
    for (const k of ['olhos', 'detalhe', 'branco', 'media', 'rubor', 'brilho', 'viz', 'rel', 'cor_centro', 'testa', 'acordo', 'normal']) z += PESOS[k] * f[k];
    return 1 / (1 + Math.exp(-z));
  }
  /** O que no quadrado não é o retrato: branco liso fora do rosto (balão, margem), linhas/colunas lisas, e se atravessa o vão entre quadrinhos. */
  function sujeira(px, w, h, x0, y0, S, x, y, lado) {
    const s = S / 30; const ys = [], xs = [];
    for (let k = 0; k < 30; k++) { ys.push(Math.min(Math.max(Math.trunc(y0 + (k + 0.5) * s), 0), h - 1)); xs.push(Math.min(Math.max(Math.trunc(x0 + (k + 0.5) * s), 0), w - 1)); }
    let branco = 0, fora = 0; const lin = new Int32Array(30), col = new Int32Array(30);
    for (let a = 0; a < 30; a++) for (let b = 0; b < 30; b++) {
      const i = (ys[a] * w + xs[b]) * 4; const r = px[i], g = px[i + 1], bl = px[i + 2];
      const l = 0.299 * r + 0.587 * g + 0.114 * bl; const sat = Math.max(r, g, bl) - Math.min(r, g, bl);
      const claro = l > 238 && sat < 14; const liso = claro || l < 16;
      const dentro = ys[a] >= y && ys[a] < y + lado && xs[b] >= x && xs[b] < x + lado;
      if (!dentro) { fora++; if (claro) branco++; }
      if (liso) { lin[a]++; col[b]++; }
    }
    let lisas = 0, corte = 0;
    for (const v of [lin, col]) {
      const idx = [], cheias = [];
      for (let k = 0; k < 30; k++) { if (v[k] > 27) { idx.push(k); lisas++; } else cheias.push(k); }
      if (idx.length && cheias.length) { const mn = Math.min(...cheias), mx = Math.max(...cheias); if (idx.some((k) => k > mn && k < mx)) corte = 1; }
    }
    return { branco: fora ? branco / fora : 0, lisas: lisas / 60, corte };
  }
  /** O quadrado do retrato com menos balão/margem/borda de quadro, sem cortar o rosto. */
  function melhorQuadro(px, w, h, x, y, lado) {
    const cx = x + lado / 2, cy = y + lado * 0.45; let melhor = null;
    for (const k of TAMANHOS) {
      const S = Math.min(Math.max(lado * k, w * 0.3), w);
      for (const dy of DESL) for (const dx of DESL) {
        const x0 = Math.min(Math.max(cx + dx * lado - S / 2, 0), w - S);
        const y0 = Math.min(Math.max(cy + dy * lado - S / 2, 0), Math.max(0, h - S));
        const fol = 0.04 * S;
        if (x < x0 + fol - 0.1 * lado || x + lado > x0 + S - fol + 0.1 * lado || y < y0 + fol - 0.15 * lado || y + lado > y0 + S - fol + 0.1 * lado) continue;
        const u = sujeira(px, w, h, x0, y0, S, x, y, lado);
        const ax = (x0 + S / 2 - cx) / lado, ay = (y0 + S / 2 - cy) / lado;
        const n = -4 * u.branco - 6 * u.lisas - 2.5 * u.corte - 0.8 * Math.sqrt(ax * ax + ay * ay) - 0.6 * Math.abs(k - 1.9);
        if (melhor === null || n > melhor.n) melhor = { n, S, x0, y0, ...u };
      }
    }
    if (!melhor) { const q = recorte(w, h, { x, y, lado }); return { S: q.lado, x0: q.rx0, y0: q.ry0, ...sujeira(px, w, h, q.rx0, q.ry0, q.lado, x, y, lado) }; }
    return melhor;
  }
  /** Quadrado escolhido → formato que o app e o painel desenham (janela quadrada + zoom em volta da origem). */
  function enquadrarQuadro(w, h, S, x0, y0) {
    const cx = x0 + S / 2, cy = y0 + S / 2;
    const zoom = Math.min(Math.max(S / w, 0.3), 1);
    const topo = Math.min(Math.max(cy - w / 2, 0), Math.max(0, h - w));
    let fx = 0.5, fy = 0.5;
    if (zoom < 0.999) {
      fx = Math.min(Math.max((cx / w - zoom / 2) / (1 - zoom), 0), 1);
      fy = Math.min(Math.max(((cy - topo) / w - zoom / 2) / (1 - zoom), 0), 1);
    }
    return { y: topo / Math.max(1, h - w), fx, fy, zoom };
  }
  /** Rostos da página com nota de retrato e o quadrado escolhido, do melhor para o pior. p = { cinza, rgba, w, h } */
  function rostosDaPagina(p) {
    if (p.h <= p.w) return [];
    const { w, h } = p; const achados = [];
    for (const c of candidatos(p.cinza, w, h)) {
      const m = medirRosto(p.rgba, w, h, c); const q = grade24(p.rgba, w, h, c.x, c.y, c.lado);
      if (!m || !q) continue;
      const chance = chanceRosto(m, q, c, w);
      if (chance < CHANCE_MIN) continue;
      const u = melhorQuadro(p.rgba, w, h, c.x, c.y, c.lado);
      const quadro = { lado: u.S, rx0: u.x0, ry0: u.y0 };
      const m2 = medirRosto(p.rgba, w, h, c, quadro);
      // capa limpa: sem balão/margem e sem atravessar o vão entre quadrinhos vale mais; rosto saindo da página perde
      let nota = notaRetrato(m2) + 4 * (chance - 0.5) - 4 * Math.max(0, u.branco - 0.15) - 6 * u.lisas - 2.5 * u.corte;
      const fx = (Math.min(w, c.x + c.lado) - Math.max(0, c.x)) / c.lado, fy = (Math.min(h, c.y + c.lado) - Math.max(0, c.y)) / c.lado;
      nota -= 6 * (1 - Math.max(0, fx) * Math.max(0, fy));
      achados.push({ x: c.x, y: c.y, lado: c.lado, vizinhos: c.vizinhos, chance, nota, fofura: fofura(m2), quadro });
    }
    return achados.sort((a, b) => b.nota - a.nota);
  }
  /** Melhor capa da página: o melhor retrato, ou (sem rosto) o melhor quadrado por pele + contornos. */
  function melhorDaPagina(p, url) {
    const rs = rostosDaPagina(p);
    if (rs.length) return { url, rosto: true, nota: rs[0].nota, fofura: rs[0].fofura, face: rs[0], ...enquadrarQuadro(p.w, p.h, rs[0].quadro.lado, rs[0].quadro.rx0, rs[0].quadro.ry0) };
    if (p.h <= p.w) return { url, y: 0.5, fx: 0.5, fy: 0.5, zoom: 1, rosto: false, fofura: 0, nota: notaPx(p.rgba, p.w, p.h, 0, p.h) };
    let mn = -1e9, mt = 0; const passo = Math.max(1, Math.floor(p.w / 4));
    for (let t = 0; t <= p.h - p.w; t += passo) { const v = notaPx(p.rgba, p.w, p.h, t, p.w); if (v > mn) { mn = v; mt = t; } }
    return { url, y: mt / Math.max(1, p.h - p.w), fx: 0.5, fy: 0.5, zoom: 1, rosto: false, fofura: 0, nota: mn };
  }

  /**
   * Miniatura pronta da capa (quadrado pequeno em WebP, ~8 KB): o mesmo recorte que o app mostra
   * (janela quadrada na altura y + zoom em volta da origem fx, fy), tirado da página em resolução cheia.
   * bmp = ImageBitmap da página inteira.
   */
  async function miniaturaBlob(bmp, m, lado = 160) {
    const W = bmp.width, H = bmp.height; const jan = Math.min(W, H);
    const z = Math.min(Math.max(Number(m.zoom) || 1, 0.3), 1);
    const topo = (Number(m.y) || 0) * Math.max(0, H - jan); const base = (W - jan) / 2;
    const x0 = base + (m.fx ?? 0.5) * (1 - z) * jan, y0 = topo + (m.fy ?? 0.5) * (1 - z) * jan, t = z * jan;
    const cv = new OffscreenCanvas(lado, lado); const cx = cv.getContext('2d');
    cx.imageSmoothingQuality = 'high';
    cx.drawImage(bmp, x0, y0, t, t, 0, 0, lado, lado);
    let b = await cv.convertToBlob({ type: 'image/webp', quality: 0.8 });
    if (b.type !== 'image/webp') b = await cv.convertToBlob({ type: 'image/jpeg', quality: 0.82 }); // navegador sem WebP
    return b;
  }

  const Rostos = {
    carregarTexto(xml) { cascata = lerCascata(xml); return cascata.est.length > 0; },
    async carregar(url = 'assets/lbpcascade_animeface.xml') { if (cascata) return true; const r = await fetch(url); return Rostos.carregarTexto(await r.text()); },
    detectar, notaRosto, ordemPaginas, notaPx, medirRosto, notaRetrato, fofura, avaliarRosto, enquadrar, recorte, rostosDaPagina, melhorDaPagina,
    candidatos, grade24, chanceRosto, sujeira, melhorQuadro, enquadrarQuadro, girar, espelhar, miniaturaBlob,
    VERSAO, MAX_PAGINAS, MIN_PAGINAS, EXCELENTE,
  };
  raiz.Rostos = Rostos;
  if (typeof module !== 'undefined') module.exports = Rostos;
})(typeof window !== 'undefined' ? window : globalThis);
