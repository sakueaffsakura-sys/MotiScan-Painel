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
    const cand = []; let escala = Math.max(1, ladoMin / tam);
    for (;;) {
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
      escala = Math.fround(escala * 1.1);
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

  const Rostos = {
    carregarTexto(xml) { cascata = lerCascata(xml); return cascata.est.length > 0; },
    async carregar(url = 'assets/lbpcascade_animeface.xml') { if (cascata) return true; const r = await fetch(url); return Rostos.carregarTexto(await r.text()); },
    detectar, notaRosto,
    /**
     * Escolhe a capa a partir de uma página (canvas/imagem já desenhada em largura ~300):
     * devolve { y, fx, fy, zoom, nota, rosto } igual ao app, ou null se não houver rosto.
     */
    capaDoRosto(cinza, w, h) {
      if (h <= w) return null;
      const rostos = detectar(cinza, w, h, { ladoMin: Math.max(24, Math.round(w * 0.15)) });
      if (!rostos.length) return null;
      const r = rostos.reduce((a, b) => (notaRosto(cinza, w, b) > notaRosto(cinza, w, a) ? b : a));
      const cx = r.x + r.lado / 2; const cy = r.y + r.lado * 0.55;
      const topo = Math.min(Math.max(cy - w / 2, 0), h - w);
      const lado = Math.min(Math.max(r.lado * 1.9, w * 0.3), w);
      return { rosto: r, todos: rostos, y: topo / Math.max(1, h - w), fx: Math.min(Math.max(cx / w, 0), 1), fy: Math.min(Math.max((cy - topo) / w, 0), 1),
        zoom: Math.min(Math.max(lado / w, 0.3), 1), nota: 10 + notaRosto(cinza, w, r) + (r.lado / w) * 4 };
    },
  };
  raiz.Rostos = Rostos;
  if (typeof module !== 'undefined') module.exports = Rostos;
})(typeof window !== 'undefined' ? window : globalThis);
