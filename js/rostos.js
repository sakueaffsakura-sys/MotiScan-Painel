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
  // 3.5 (06/12): recorte dentro do quadrinho do rosto (calhas), balão no rosto / texto / pedaço de outro quadrinho /
  // rosto cortado pela borda perdem ponto, rostos também na página espelhada, mais páginas. O servidor ainda procura
  // no dobro da resolução (aqui não, para não pesar no navegador).
  const VERSAO = '3.5', MAX_PAGINAS = 32, MIN_PAGINAS = 16, EXCELENTE = 17.5;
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
  /** Linha a linha: 1 onde a linha é lisa de ponta a ponta e branca ou preta (calha entre quadrinhos). px = RGBA. */
  function calhas(px, w, h) {
    const out = new Uint8Array(h);
    for (let y = 0; y < h; y++) {
      let s1 = 0, s2 = 0, n = 0;
      for (let x = 0; x < w; x += 2) { const i = (y * w + x) * 4; const l = lum(px[i], px[i + 1], px[i + 2]); s1 += l; s2 += l * l; n++; }
      // lisa e branca ou preta (fundo liso colorido é parte do quadrinho)
      const m = s1 / n; out[y] = Math.sqrt(Math.max(0, s2 / n - m * m)) < 6 && (m > 225 || m < 35) ? 1 : 0;
    }
    return out;
  }
  /** Topo e fim do quadrinho do rosto: 1ª faixa de 3+ linhas lisas acima e abaixo (ou a página). */
  function quadroDoRosto(lisas, r) {
    const h = lisas.length;
    const a = Math.trunc(Math.min(Math.max(r.y + r.lado * 0.3, 0), h - 1)), b = Math.trunc(Math.min(Math.max(r.y + r.lado * 0.7, 0), h - 1));
    let topo = 0, run = 0;
    for (let i = a; i >= 0; i--) { run = lisas[i] ? run + 1 : 0; if (run >= 3) { topo = i + run; break; } }
    let fim = h; run = 0;
    for (let i = b; i < h; i++) { run = lisas[i] ? run + 1 : 0; if (run >= 3) { fim = i - run + 1; break; } }
    return [topo, Math.max(fim, topo + 1)];
  }
  /** Quadrado do retrato: rosto centralizado, cabelo e queixo dentro e (3.5) sem sair do quadrinho r.quadro. */
  function recorte(w, h, r, quadro = r.quadro) {
    let lado = Math.min(Math.max(r.lado * 1.9, w * 0.3), w);
    const cx = r.x + r.lado / 2; let cy = r.y + r.lado * 0.45;
    if (quadro) {
      const [t, b] = quadro; const alto = b - t;
      if (alto < lado) lado = Math.max(alto, Math.min(r.lado * 1.25, w)); // quadrinho baixo: aproxima, sem cortar o rosto
      if (lado <= alto) cy = Math.min(Math.max(cy, t + lado / 2), b - lado / 2);
    }
    const rx0 = Math.min(Math.max(cx - lado / 2, 0), w - lado);
    let ry0 = Math.min(Math.max(cy - lado / 2, 0), Math.max(0, h - lado));
    if (lado >= r.lado) ry0 = Math.min(Math.max(ry0, r.y + r.lado - lado), r.y); // o rosto inteiro dentro
    ry0 = Math.min(Math.max(ry0, 0), Math.max(0, h - lado));
    return { lado, rx0, ry0, cx: rx0 + lado / 2, cy: ry0 + lado / 2 };
  }
  /** Medidas do rosto e do recorte (largura de análise), iguais às do servidor (retrato.py). px = RGBA. */
  function medirRosto(px, w, h, r, lisas) {
    if (!lisas) lisas = calhas(px, w, h);
    const s = Math.max(1, Math.floor(r.lado / 24));
    const [ys, xs] = grade(w, h, r.x, r.y, r.x + r.lado, r.y + r.lado, s);
    if (!ys.length || !xs.length) return null;
    let n = 0, det = 0, pele = 0, faixaN = 0, marca = 0, bochN = 0, rosa = 0, brilhoN = 0, neutro = 0;
    const L = r.lado;
    const fy0 = r.y + L * 0.25, fy1 = r.y + L * 0.62, fx0 = r.x + L * 0.12, fx1 = r.x + L * 0.88;
    const by0 = r.y + L * 0.55, by1 = r.y + L * 0.88;
    for (const y of ys) for (const x of xs) {
      const i = (y * w + x) * 4, d = i + s * 4, b = i + s * w * 4;
      const R = px[i], G = px[i + 1], B = px[i + 2], l = lum(R, G, B);
      const ld = lum(px[d], px[d + 1], px[d + 2]), lb = lum(px[b], px[b + 1], px[b + 2]);
      det += Math.abs(l - ld) + Math.abs(l - lb); n++;
      const ehP = ehPele(R, G, B); if (ehP) pele++;
      const naFaixa = y >= fy0 && y < fy1 && x >= fx0 && x < fx1;
      // 3.5: balão de fala por cima do rosto = branco NEUTRO (pele clara tem cor), fora da faixa dos olhos
      if (!naFaixa && Math.min(R, G, B) > 236 && Math.max(R, G, B) - Math.min(R, G, B) < 10) neutro++;
      if (naFaixa) {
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
    // recorte final: o melhor quadrado em volta do rosto (dentro do quadrinho, longe de balão, texto e margem)
    const quadro = quadroDoRosto(lisas, r);
    const q = escolherRecorte(px, w, h, lisas, r, quadro); const mr = q.mr;
    return {
      rel: r.lado / w, viz: r.vizinhos, detalhe: det / n, pele: pele / n, olhos: marca / Math.max(1, faixaN),
      rubor: rosa / Math.max(1, bochN), brilho: brilhoN / Math.max(1, faixaN),
      branco: mr.branco, preto: mr.preto, media: mr.media,
      balao: neutro / n, texto: mr.texto, calha: mr.calha, cortado: r.y <= 1 || r.y + r.lado >= h - 1, quadro,
      recorte: { lado: q.lado, rx0: q.rx0, ry0: q.ry0, cx: q.rx0 + q.lado / 2, cy: q.ry0 + q.lado / 2 },
    };
  }
  /** Do quadrado: branco em volta do rosto, tela preta, brilho médio, texto (traço escuro colado em branco puro, fora do rosto) e calha. */
  function medidasRecorte(px, w, h, lisas, r, lado, rx0, ry0) {
    const sc = Math.max(1, Math.floor(Math.trunc(lado) / 30));
    const [ys2, xs2] = grade(w, h, rx0, ry0, rx0 + lado, ry0 + lado, sc);
    let branco = 0, fora = 0, preto = 0, m = 0, somaL = 0;
    for (const y of ys2) for (const x of xs2) {
      const i = (y * w + x) * 4; const l = lum(px[i], px[i + 1], px[i + 2]);
      if (!(y >= r.y && y < r.y + r.lado && x >= r.x && x < r.x + r.lado)) { fora++; if (l > 235) branco++; }
      if (l < 18) preto++; somaL += l; m++;
    }
    let texto = 0;
    const [ys3, xs3] = grade(w, h, rx0, ry0, rx0 + lado, ry0 + lado, Math.max(1, Math.floor(Math.trunc(lado) / 90)));
    if (ys3.length > 2 && xs3.length > 2) {
      const nw = xs3.length, nh = ys3.length; const L = new Float32Array(nw * nh);
      ys3.forEach((y, a) => xs3.forEach((x, b) => { const i = (y * w + x) * 4; L[a * nw + b] = lum(px[i], px[i + 1], px[i + 2]); }));
      let t = 0;
      for (let a = 0; a < nh; a++) for (let b = 0; b < nw; b++) {
        if (!(L[a * nw + b] < 80)) continue;
        const y = ys3[a], x = xs3[b];
        if (y >= r.y && y < r.y + r.lado && x >= r.x && x < r.x + r.lado) continue;
        if ((b > 0 && L[a * nw + b - 1] > 238) || (b < nw - 1 && L[a * nw + b + 1] > 238) || (a > 0 && L[(a - 1) * nw + b] > 238) || (a < nh - 1 && L[(a + 1) * nw + b] > 238)) t++;
      }
      texto = t / (nw * nh);
    }
    let lisasN = 0; const yi0 = Math.trunc(Math.max(0, ry0)), yi1 = Math.trunc(Math.min(h, ry0 + lado));
    for (let y = yi0; y < yi1; y++) lisasN += lisas[y];
    return { branco: fora ? branco / fora : 0, preto: m ? preto / m : 0, media: m ? somaL / m : 128, texto, calha: yi1 > yi0 ? lisasN / (yi1 - yi0) : 0 };
  }
  // deslocamentos (fração do quadrado) e tamanhos testados para fugir de balão, texto e margem
  const DESLOCAS = [-0.2, -0.1, 0, 0.1, 0.2], TAMANHOS = [1, 0.85, 0.72];
  const sujeira = (mr) => 3 * Math.max(0, mr.branco - 0.2) + 30 * mr.texto + 4 * mr.calha;
  /** O melhor quadrado em volta do rosto (igual ao servidor): desloca até 20% e aproxima (85%, 72%), rosto inteiro dentro, sem sair do quadrinho. */
  function escolherRecorte(px, w, h, lisas, r, quadro) {
    const base = recorte(w, h, r, quadro).lado;
    const fx = r.x + r.lado / 2, fy = r.y + r.lado * 0.45;
    const [t, b] = quadro || [0, h];
    let melhor = null;
    for (const k of TAMANHOS) {
      const lc = base * k;
      if (k < 1 && (lc < Math.min(r.lado * 1.25, w) || lc < w * 0.3)) continue;
      for (const dy of DESLOCAS) for (const dx of DESLOCAS) {
        const cx = fx + dx * lc; let cy = fy + dy * lc;
        if (lc <= b - t) cy = Math.min(Math.max(cy, t + lc / 2), b - lc / 2);
        const rx0 = Math.min(Math.max(cx - lc / 2, 0), Math.max(0, w - lc));
        const ry0 = Math.min(Math.max(cy - lc / 2, 0), Math.max(0, h - lc));
        if (lc >= r.lado && (rx0 > r.x + 0.5 || rx0 + lc < r.x + r.lado - 0.5 || ry0 > r.y + 0.5 || ry0 + lc < r.y + r.lado - 0.5)) continue;
        const mr = medidasRecorte(px, w, h, lisas, r, lc, rx0, ry0);
        const custo = sujeira(mr) + 2 * Math.hypot(fx - (rx0 + lc / 2), fy - (ry0 + lc / 2)) / lc + 0.6 * (1 - k) + 3 * Math.max(0, 0.42 - lc / w); // pequeno demais borra
        if (!melhor || custo < melhor.custo - 1e-9) melhor = { custo, lado: lc, rx0, ry0, mr };
      }
    }
    if (!melhor) { const q = recorte(w, h, r, quadro); return { lado: q.lado, rx0: q.rx0, ry0: q.ry0, mr: medidasRecorte(px, w, h, lisas, r, q.lado, q.rx0, q.ry0) }; }
    return melhor;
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
    // 3.5: as melhores partes — sem balão no rosto, sem texto, sem pedaço de outro quadrinho, rosto inteiro
    nota -= 6 * Math.max(0, (m.balao || 0) - 0.08) + 30 * Math.max(0, (m.texto || 0) - 0.012) + 4 * Math.max(0, (m.calha || 0) - 0.06);
    if (m.cortado) nota -= 2;
    return nota;
  }
  function avaliarRosto(px, w, h, r) { const m = medirRosto(px, w, h, r); return m ? notaRetrato(m) : -1e9; }
  /** Rosto → formato que o app/painel desenham (janela quadrada em y + zoom em volta da origem fx,fy, com o rosto no CENTRO). */
  function enquadrar(w, h, r) {
    const q = r.recorte || recorte(w, h, r);
    const zoom = Math.min(Math.max(q.lado / w, 0.3), 1);
    const topo = Math.min(Math.max(q.cy - w / 2, 0), Math.max(0, h - w));
    let fx = 0.5, fy = 0.5;
    if (zoom < 0.999) {
      fx = Math.min(Math.max((q.cx / w - zoom / 2) / (1 - zoom), 0), 1);
      fy = Math.min(Math.max(((q.cy - topo) / w - zoom / 2) / (1 - zoom), 0), 1);
    }
    return { y: topo / Math.max(1, h - w), fx, fy, zoom };
  }
  /** Rostos na página e na página espelhada (rosto de lado); caixas repetidas viram uma (a com mais vizinhos). */
  function detectarDosLados(cinza, w, h, ladoMin) {
    const esp = new Uint8Array(cinza.length);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) esp[y * w + x] = cinza[y * w + w - 1 - x];
    const todas = detectar(cinza, w, h, { ladoMin }).concat(detectar(esp, w, h, { ladoMin }).map((r) => ({ ...r, x: w - r.x - r.lado })));
    const iou = (a, b) => {
      const ix = Math.max(0, Math.min(a.x + a.lado, b.x + b.lado) - Math.max(a.x, b.x)), iy = Math.max(0, Math.min(a.y + a.lado, b.y + b.lado) - Math.max(a.y, b.y));
      const i = ix * iy; return i ? i / (a.lado * a.lado + b.lado * b.lado - i) : 0;
    };
    const unicas = [];
    todas.sort((a, b) => b.vizinhos - a.vizinhos).forEach((c) => { if (unicas.every((u) => iou(c, u) < 0.35)) unicas.push(c); });
    return unicas;
  }
  /** Rostos da página com nota de retrato, do melhor para o pior. p = { cinza, rgba, w, h } */
  function rostosDaPagina(p) {
    if (p.h <= p.w) return [];
    const lisas = calhas(p.rgba, p.w, p.h);
    return detectarDosLados(p.cinza, p.w, p.h, Math.max(24, Math.trunc(p.w * 0.15)))
      .map((r) => { const m = medirRosto(p.rgba, p.w, p.h, r, lisas); return m && { ...r, quadro: m.quadro, recorte: m.recorte, nota: notaRetrato(m), fofura: fofura(m) }; })
      .filter(Boolean).sort((a, b) => b.nota - a.nota);
  }
  /** Melhor capa da página: o melhor retrato, ou (sem rosto) o melhor quadrado por pele + contornos. */
  function melhorDaPagina(p, url) {
    const rs = rostosDaPagina(p);
    if (rs.length) return { url, rosto: true, nota: rs[0].nota, fofura: rs[0].fofura, face: rs[0], ...enquadrar(p.w, p.h, rs[0]) };
    if (p.h <= p.w) return { url, y: 0.5, fx: 0.5, fy: 0.5, zoom: 1, rosto: false, fofura: 0, nota: notaPx(p.rgba, p.w, p.h, 0, p.h) };
    let mn = -1e9, mt = 0; const passo = Math.max(1, Math.floor(p.w / 4));
    for (let t = 0; t <= p.h - p.w; t += passo) { const v = notaPx(p.rgba, p.w, p.h, t, p.w); if (v > mn) { mn = v; mt = t; } }
    return { url, y: mt / Math.max(1, p.h - p.w), fx: 0.5, fy: 0.5, zoom: 1, rosto: false, fofura: 0, nota: mn };
  }

  const Rostos = {
    carregarTexto(xml) { cascata = lerCascata(xml); return cascata.est.length > 0; },
    async carregar(url = 'assets/lbpcascade_animeface.xml') { if (cascata) return true; const r = await fetch(url); return Rostos.carregarTexto(await r.text()); },
    detectar, detectarDosLados, calhas, quadroDoRosto, escolherRecorte, medidasRecorte, notaRosto, ordemPaginas, notaPx, medirRosto, notaRetrato, fofura, avaliarRosto, enquadrar, recorte, rostosDaPagina, melhorDaPagina,
    VERSAO, MAX_PAGINAS, MIN_PAGINAS, EXCELENTE,
  };
  raiz.Rostos = Rostos;
  if (typeof module !== 'undefined') module.exports = Rostos;
})(typeof window !== 'undefined' ? window : globalThis);
