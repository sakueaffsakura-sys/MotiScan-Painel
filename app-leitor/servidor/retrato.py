"""
Escolha da capa do capítulo: o melhor RETRATO de personagem (versão 3.5).

O mesmo algoritmo existe em três lugares e precisa dar o mesmo resultado:
  - aqui (servidor, GitHub Actions + OpenCV);
  - js/rostos.js + js/app.js (painel, no navegador da equipe);
  - MiniaturaCapitulo.kt (app, capa provisória no Wi-Fi).

Como escolhe:
  1. olha muitas páginas espalhadas pelo capítulo (até 24), pulando a 1ª e as últimas (créditos e anúncios);
  2. acha os rostos de anime em cada página (lbpcascade_animeface);
  3. dá nota de "retrato" a cada rosto: rosto GRANDE (close) vale muito, detecção firme, nitidez/expressão,
     pele com cor (não flashback cinza), olhos marcados; recorte com muito branco (balão de fala, margem)
     ou muito preto perde ponto; rosto pequeno demais (ficaria borrado no zoom) e "rosto" sem pele (falso
     positivo, gato, objeto) perdem bastante; EXPRESSÃO FOFA (bochecha corada, olhos grandes e brilhantes) ganha;
  4. enquadra como retrato: rosto CENTRALIZADO no quadrado, com o cabelo e o queixo dentro.
Sem rosto em nenhuma página, usa o melhor quadrado por pele + contornos.

Novidades da 3.5 (testadas em 407 páginas de 22 capítulos, com cada detecção conferida a olho):
  - procura rostos também na página ESPELHADA e GIRADA ±18° (rosto de perfil, de 3/4 e cabeça inclinada,
    que o detector não via): +24% de rostos achados; capítulo que ficava sem rosto agora tem;
  - VERIFICADOR: um modelo pequeno (regressão logística) dá a chance de ser rosto de verdade, usando as medidas
    do rosto e quantas variações acharam o mesmo rosto. Corta balão de fala, nuca, cabelo, brilho e fundo
    que o detector confundia (mantém 98% dos rostos);
  - ENQUADRAMENTO INTELIGENTE: em vez de um quadrado fixo, testa 75 quadrados em volta do rosto e fica com
    o que tem menos balão, margem branca e borda de quadro (vão entre quadrinhos), sem cortar o rosto.
"""
import math

import cv2
import numpy as np

VERSAO = '3.5'        # versão do algoritmo (o banco refaz as capas automáticas de versões antigas)
LARG = 300            # largura de análise (igual ao app e ao painel)
MAX_PAGINAS = 24      # páginas olhadas por capítulo
MIN_PAGINAS = 12      # olha pelo menos isso antes de parar num retrato excelente
EXCELENTE = 20.5      # nota de um close nítido, de olhos abertos e limpo: dá para parar de procurar


def ordem_paginas(n, maximo=MAX_PAGINAS):
    """Páginas a olhar, em ordem que cobre o capítulo todo cedo (1/2, 1/4, 3/4, 1/8, ...)."""
    if n <= 3:
        return list(range(n))
    ini = 1 if n > 6 else 0
    fim = n - (3 if n > 12 else 2 if n > 6 else 1)  # exclusivo: pula créditos/anúncios do fim
    if fim <= ini:
        return [ini]
    vao = fim - ini
    ordem, vistos, k = [], set(), 1
    while len(ordem) < min(maximo, vao) and k < 4096:
        v, d, i = 0.0, 0.5, k
        while i:
            if i & 1:
                v += d
            d /= 2
            i >>= 1
        idx = ini + min(vao - 1, int(v * vao))
        if idx not in vistos:
            vistos.add(idx)
            ordem.append(idx)
        k += 1
    return ordem


def eh_pele(r, g, b):
    claro = (r > 200) & (g > 165) & (b > 130) & (r - b >= 18) & (r - b <= 95) & (r - g >= 6) & (r - g <= 60)
    medio = (r > 120) & (g > 70) & (b > 45) & (r - g >= 12) & (r - g <= 80) & (g >= b - 5) & (r - b >= 25) & (r - b <= 130)
    return (r >= 90) & (r > g) & (r > b) & (claro | medio)


def lum(r, g, b):
    return 0.299 * r + 0.587 * g + 0.114 * b


def nota_px(rgb, topo, lado):
    """Sem rosto: nota do quadrado (pele ~32%, traços e cores junto da pele, contraste; fundo liso perde)."""
    h, w = rgb.shape[:2]
    s = max(1, w // 40)
    ys = np.arange(topo, topo + lado - s, s)
    ys = ys[ys + s < h]
    xs = np.arange(0, w - s, s)
    if len(ys) == 0 or len(xs) == 0:
        return -1e9
    P = rgb[np.ix_(ys, xs)].astype(np.int32)
    D = rgb[np.ix_(ys, xs + s)].astype(np.int32)
    B = rgb[np.ix_(ys + s, xs)].astype(np.int32)
    r, g, b = P[..., 0], P[..., 1], P[..., 2]
    l = lum(r, g, b); ld = lum(D[..., 0], D[..., 1], D[..., 2]); lb = lum(B[..., 0], B[..., 1], B[..., 2])
    n = l.size
    bordas = (np.abs(l - ld) + np.abs(l - lb)).sum()
    cor = (np.abs(r - g) + np.abs((r + g) / 2.0 - b)).sum()
    media = l.mean(); desvio = np.sqrt(max(0.0, (l * l).mean() - media * media))
    pele = eh_pele(r, g, b)
    viz = eh_pele(D[..., 0], D[..., 1], D[..., 2]) | eh_pele(B[..., 0], B[..., 1], B[..., 2])
    tracos = (~pele & (l < 75) & viz).sum() / n
    sat = P.max(axis=2) - P.min(axis=2)
    olhos = (~pele & (sat > 70) & (l >= 40) & (l <= 210) & viz).sum() / n
    fb = (l > 232).sum() / n; fp = (l < 22).sum() / n; fpele = pele.sum() / n
    rosto = np.exp(-((fpele - 0.32) / 0.17) ** 2)
    nota = 2.2 * rosto + min(tracos, 0.12) * 22.0 + min(olhos, 0.08) * 18.0
    nota += desvio / 70.0 + (bordas / n) / 30.0 + (cor / n) / 120.0
    if fpele < 0.06: nota -= 1.2
    nota -= max(0.0, fpele - 0.6) * 5.0
    nota -= max(0.0, fb - 0.4) * 3.2
    nota -= max(0.0, fp - 0.45) * 3.2
    if desvio < 14: nota -= 1.5
    return float(nota)


def _grade(rgb, x0, y0, x1, y1, s):
    """Pontos de amostra (passo s) dentro do retângulo, com vizinho da direita e de baixo dentro da página."""
    h, w = rgb.shape[:2]
    ys = np.arange(int(y0), int(y1), s); ys = ys[(ys >= 0) & (ys + s < h)]
    xs = np.arange(int(x0), int(x1), s); xs = xs[(xs >= 0) & (xs + s < w)]
    return ys, xs


def recorte(w, h, x, y, lado):
    """Quadrado do retrato: rosto centralizado, cabelo e queixo dentro. Devolve (lado_c, rx0, ry0, cx, cy)."""
    lado_c = min(max(lado * 1.9, w * 0.3), w)
    cx = x + lado / 2.0
    cy = y + lado * 0.45  # um pouco acima do centro da caixa: o cabelo cabe no quadro
    rx0 = min(max(cx - lado_c / 2.0, 0.0), w - lado_c)
    ry0 = min(max(cy - lado_c / 2.0, 0.0), max(0.0, h - lado_c))
    return lado_c, rx0, ry0, cx, cy


def metricas_rosto(rgb, x, y, lado, viz, quadro=None):
    """Medidas do rosto e do recorte (na largura LARG) usadas na nota de retrato.
    quadro = (lado_c, rx0, ry0) do enquadramento escolhido; sem ele, o quadrado padrão."""
    h, w = rgb.shape[:2]
    s = max(1, lado // 24)
    ys, xs = _grade(rgb, x, y, x + lado, y + lado, s)
    if len(ys) == 0 or len(xs) == 0:
        return None
    P = rgb[np.ix_(ys, xs)].astype(np.int32)
    D = rgb[np.ix_(ys, xs + s)].astype(np.int32)
    B = rgb[np.ix_(ys + s, xs)].astype(np.int32)
    r, g, b = P[..., 0], P[..., 1], P[..., 2]
    l = lum(r, g, b)
    detalhe = float((np.abs(l - lum(D[..., 0], D[..., 1], D[..., 2])) + np.abs(l - lum(B[..., 0], B[..., 1], B[..., 2]))).mean())
    pele_m = eh_pele(r, g, b)
    pele = float(pele_m.mean())
    # faixa dos olhos: de 25% a 62% da altura da caixa, sem as bordas laterais
    fy = (ys >= y + lado * 0.25) & (ys < y + lado * 0.62)
    fx = (xs >= x + lado * 0.12) & (xs < x + lado * 0.88)
    faixa = fy[:, None] & fx[None, :]
    sat = P.max(axis=2) - P.min(axis=2)
    marca = ~pele_m & ((l < 80) | (sat > 90))
    olhos = float((marca & faixa).sum() / max(1, faixa.sum()))
    # EXPRESSÃO FOFA
    #  rubor: rosa/vermelho forte nas bochechas (60%–88% da altura, laterais do rosto)
    by = (ys >= y + lado * 0.55) & (ys < y + lado * 0.88)
    bx = ((xs >= x + lado * 0.08) & (xs < x + lado * 0.42)) | ((xs >= x + lado * 0.58) & (xs < x + lado * 0.92))
    bochecha = by[:, None] & bx[None, :]
    rosa = (r >= 150) & (r - g >= 45) & (r - b >= 25) & (l >= 110) & (l <= 235)
    rubor = float((rosa & bochecha).sum() / max(1, bochecha.sum()))
    #  brilho nos olhos: ponto bem claro grudado em ponto escuro dentro da faixa dos olhos (olho grande e brilhante)
    ld = lum(D[..., 0], D[..., 1], D[..., 2]); lb = lum(B[..., 0], B[..., 1], B[..., 2])
    claro_escuro = ((l > 225) & ((ld < 90) | (lb < 90))) | ((l < 90) & ((ld > 225) | (lb > 225)))
    brilho = float((claro_escuro & faixa).sum() / max(1, faixa.sum()))
    # recorte final: branco em volta do rosto (balão de fala, margem), tela preta e cena escura atrapalham
    lado_c, rx0, ry0 = quadro if quadro is not None else recorte(w, h, x, y, lado)[:3]
    sc = max(1, int(lado_c) // 30)
    ys2, xs2 = _grade(rgb, rx0, ry0, rx0 + lado_c, ry0 + lado_c, sc)
    branco = preto = 0.0; media = 128.0
    if len(ys2) and len(xs2):
        Q = rgb[np.ix_(ys2, xs2)].astype(np.int32)
        lq = lum(Q[..., 0], Q[..., 1], Q[..., 2])
        fora = ~(((ys2 >= y) & (ys2 < y + lado))[:, None] & ((xs2 >= x) & (xs2 < x + lado))[None, :])
        branco = float((lq > 235)[fora].mean()) if fora.any() else 0.0
        preto = float((lq < 18).mean()); media = float(lq.mean())
    return dict(rel=lado / w, viz=viz, detalhe=detalhe, pele=pele, olhos=olhos, rubor=rubor, brilho=brilho, branco=branco, preto=preto,
                media=media)


def fofura(m):
    """0 a 1: bochechas coradas + olhos grandes e brilhantes (expressão fofa)."""
    return 0.6 * min(1.0, m['rubor'] / 0.12) + 0.4 * min(1.0, m['brilho'] / 0.12)


def nota_retrato(m):
    """Nota de retrato a partir das medidas."""
    n_tam = min(m['rel'], 0.6) / 0.6
    n_conf = min(1.0, math.log(1 + m['viz']) / math.log(16))
    n_det = min(1.0, m['detalhe'] / 60.0)
    n_pele = math.exp(-((m['pele'] - 0.45) / 0.3) ** 2)  # pele com cor natural (não cena tingida de azul/cinza)
    o = m['olhos']  # olhos abertos e marcados valem mais que fechados; escuro demais na faixa é fundo, não olho
    n_olhos = min(1.0, o / 0.3) if o <= 0.5 else max(0.0, 1.0 - (o - 0.5) * 3.0)
    nota = 10.0 + 4.0 * n_tam + 1.5 * n_conf + 1.0 * n_det + 1.8 * n_pele + 1.5 * n_olhos + 1.5 * fofura(m)
    nota -= 3.0 * max(0.0, m['branco'] - 0.35) + 4.0 * max(0.0, m['preto'] - 0.3)  # margem branca / tela preta
    if m['media'] < 55:
        nota -= (55 - m['media']) / 20.0  # cena escura: o rosto quase não aparece no quadradinho
    if m['rel'] < 0.18:
        nota -= 1.5
    if m['viz'] <= 5:
        nota -= 0.8  # detecção fraca
    if m['pele'] < 0.12 and m['viz'] < 8:
        nota -= 3.5  # "rosto" quase sem pele e com detecção fraca: quase sempre engano (vulto, objeto, olho em close)
    return float(nota)


def avaliar_rosto(rgb, x, y, lado, viz):
    """Nota de retrato de um rosto achado (rgb na largura LARG)."""
    m = metricas_rosto(rgb, x, y, lado, viz)
    return -1e9 if m is None else nota_retrato(m)


def enquadrar(w, h, x, y, lado):
    """Converte o rosto no formato que o app e o painel desenham (janela quadrada + zoom em volta da origem)."""
    lado_c, _, _, cx, cy = recorte(w, h, x, y, lado)
    zoom = min(max(lado_c / w, 0.3), 1.0)
    topo = min(max(cy - w / 2.0, 0.0), max(0.0, h - w))
    # o app amplia em volta da "origem" (fx, fy): escolhida para o rosto ficar no CENTRO do quadrado
    if zoom >= 0.999:
        ox = oy = 0.5
    else:
        ox = min(max((cx / w - zoom / 2) / (1 - zoom), 0.0), 1.0)
        oy = min(max(((cy - topo) / w - zoom / 2) / (1 - zoom), 0.0), 1.0)
    return dict(y=topo / max(1.0, h - w), fx=ox, fy=oy, zoom=zoom)

# ---------------- 3.5: mais rostos (espelho e giro), verificador e enquadramento inteligente ----------------
COS18, SEN18 = 0.9510565162951535, 0.3090169943749474   # cos/sen de 18° (fixos: a mesma conta nos 3 lugares)
# verificador (regressão logística treinada nos 311 candidatos conferidos a olho)
PESOS = dict(olhos=1.6023, detalhe=4.8958, branco=1.5441, media=-3.1813, rubor=2.9408, brilho=-13.0552, viz=3.9519,
             rel=4.341, cor_centro=2.0474, testa=-2.7213, acordo=3.0669, normal=0.364)
PESO_B = -9.4458
CHANCE_MIN = 0.2         # abaixo disso não é rosto (balão, nuca, cabelo, brilho...)
DESL = (-0.3, -0.15, 0.0, 0.15, 0.3)


def girar(cinza, sen):
    """Gira a página em volta do centro (vizinho mais próximo: dá o mesmo resultado no app, no painel e aqui)."""
    h, w = cinza.shape
    cx, cy = w / 2.0, h / 2.0
    ys, xs = np.mgrid[0:h, 0:w].astype(np.float64)
    dx, dy = xs + 0.5 - cx, ys + 0.5 - cy
    sx = np.clip(np.floor(COS18 * dx - sen * dy + cx).astype(np.int64), 0, w - 1)
    sy = np.clip(np.floor(sen * dx + COS18 * dy + cy).astype(np.int64), 0, h - 1)
    return np.ascontiguousarray(cinza[sy, sx])


def _detectar(cascata, cinza):
    w = cinza.shape[1]
    caixas, viz = cascata.detectMultiScale2(cv2.equalizeHist(cinza), scaleFactor=1.1, minNeighbors=3,
                                            minSize=(max(24, int(w * 0.15)),) * 2)
    return [(int(x), int(y), int(l), int(v)) for (x, y, l, _), v in zip(caixas, np.ravel(viz) if len(caixas) else [])]


def arred(v):
    return int(math.floor(v + 0.5))


def candidatos(cascata, cinza):
    """Rostos na página normal, espelhada e girada ±18°; o mesmo rosto achado em várias vira um só (caixa média)."""
    h, w = cinza.shape
    lista = [(0, x, y, l, v) for x, y, l, v in _detectar(cascata, cinza)]
    lista += [(1, w - x - l, y, l, v) for x, y, l, v in _detectar(cascata, np.ascontiguousarray(cinza[:, ::-1]))]
    for k, sen in ((2, -SEN18), (3, SEN18)):
        for x, y, l, v in _detectar(cascata, girar(cinza, sen)):
            dx, dy = x + l / 2.0 - w / 2.0, y + l / 2.0 - h / 2.0
            px, py = COS18 * dx - sen * dy + w / 2.0, sen * dx + COS18 * dy + h / 2.0
            lista.append((k, arred(px - l / 2.0), arred(py - l / 2.0), l, v))
    lista.sort()
    grupos = []
    for c in lista:
        for g in grupos:
            g0 = g[0]; m = max(c[3], g0[3])
            if abs(c[1] + c[3] / 2.0 - g0[1] - g0[3] / 2.0) < 0.35 * m and abs(c[2] + c[3] / 2.0 - g0[2] - g0[3] / 2.0) < 0.35 * m \
                    and 0.67 < c[3] / g0[3] < 1.5:
                g.append(c); break
        else:
            grupos.append([c])
    res = []
    for g in grupos:
        W = float(sum(c[4] for c in g))
        res.append(dict(x=arred(sum(c[1] * c[4] for c in g) / W), y=arred(sum(c[2] * c[4] for c in g) / W),
                        lado=arred(sum(c[3] * c[4] for c in g) / W), vizinhos=max(c[4] for c in g),
                        acordo=min(len(g), 4) / 4.0, normal=1.0 if any(c[0] == 0 for c in g) else 0.0))
    return res


def grade24(rgb, x, y, lado):
    """Rosto reduzido a 24x24 (média de blocos inteiros, pela imagem integral). None se for pequeno demais."""
    h, w = rgb.shape[:2]
    x0, y0, x1, y1 = max(0, x), max(0, y), min(w, x + lado), min(h, y + lado)
    if x1 - x0 < 24 or y1 - y0 < 24:
        return None
    sub = rgb[y0:y1, x0:x1].astype(np.float64)
    H, W = sub.shape[:2]
    ii = np.zeros((H + 1, W + 1, 3)); ii[1:, 1:] = sub.cumsum(0).cumsum(1)
    rs = [(i * H) // 24 for i in range(25)]; cs = [(j * W) // 24 for j in range(25)]
    out = np.zeros((24, 24, 3))
    for i in range(24):
        a, b = rs[i], rs[i + 1]
        for j in range(24):
            c, d = cs[j], cs[j + 1]
            out[i, j] = (ii[b, d] - ii[a, d] - ii[b, c] + ii[a, c]) / ((b - a) * (d - c))
    return out


def chance_rosto(m, q, cand, w):
    """0 a 1: chance de ser rosto de verdade (verificador)."""
    r, g, b = q[..., 0], q[..., 1], q[..., 2]
    l = 0.299 * r + 0.587 * g + 0.114 * b
    sat = q.max(axis=2) - q.min(axis=2)
    cor = 0; n = 0
    for i in range(6, 20):
        for j in range(5, 19):
            n += 1
            if sat[i, j] >= 18 and l[i, j] > 60:
                cor += 1
    s1 = s2 = 0.0
    for i in range(0, 6):
        for j in range(3, 21):
            s1 += l[i, j]
    for i in range(6, 15):
        for j in range(3, 21):
            s2 += l[i, j]
    f = dict(olhos=m['olhos'], detalhe=m['detalhe'] / 60.0, branco=m['branco'], media=m['media'] / 255.0, rubor=m['rubor'],
             brilho=m['brilho'], viz=math.log(1 + m['viz']) / math.log(16), rel=cand['lado'] / w, cor_centro=cor / n,
             testa=(s1 / 108.0 - s2 / 162.0) / 255.0, acordo=cand['acordo'], normal=cand['normal'])
    z = PESO_B
    for k in ('olhos', 'detalhe', 'branco', 'media', 'rubor', 'brilho', 'viz', 'rel', 'cor_centro', 'testa', 'acordo', 'normal'):
        z += PESOS[k] * f[k]
    return 1.0 / (1.0 + math.exp(-z))


def sujeira(rgb, x0, y0, S, x, y, lado):
    """Quanto o quadrado tem de coisa que não é o retrato. Devolve (branco, lisas, corte):
    branco = branco liso fora do rosto (balão, margem); lisas = linhas/colunas quase todas lisas;
    corte = 1 se o quadrado atravessa um vão entre quadrinhos (faixa lisa com desenho dos dois lados)."""
    h, w = rgb.shape[:2]
    s = S / 30.0
    ys = [min(max(int(y0 + (k + 0.5) * s), 0), h - 1) for k in range(30)]
    xs = [min(max(int(x0 + (k + 0.5) * s), 0), w - 1) for k in range(30)]
    P = rgb[np.ix_(ys, xs)].astype(np.int32)
    r, g, b = P[..., 0], P[..., 1], P[..., 2]
    l = 0.299 * r + 0.587 * g + 0.114 * b
    sat = P.max(axis=2) - P.min(axis=2)
    claro = (l > 238) & (sat < 14)
    liso = claro | (l < 16)
    dentro = ((np.array(ys) >= y) & (np.array(ys) < y + lado))[:, None] & ((np.array(xs) >= x) & (np.array(xs) < x + lado))[None, :]
    fora = int((~dentro).sum())
    branco = float((claro & ~dentro).sum()) / fora if fora else 0.0
    lin = liso.sum(axis=1) > 27; col = liso.sum(axis=0) > 27
    corte = 0
    for v in (lin, col):
        idx = [k for k in range(30) if v[k]]
        cheias = [k for k in range(30) if not v[k]]
        if idx and cheias and any(min(cheias) < k < max(cheias) for k in idx):
            corte = 1
    return branco, (int(lin.sum()) + int(col.sum())) / 60.0, corte


def melhor_quadro(rgb, x, y, lado):
    """O quadrado do retrato com menos balão/margem/borda de quadro, sem cortar o rosto.
    Devolve (S, x0, y0, branco, lisas, corte)."""
    h, w = rgb.shape[:2]
    cx, cy = x + lado / 2.0, y + lado * 0.45
    melhor = None
    for k in (1.4, 1.65, 1.9, 2.2):
        S = min(max(lado * k, w * 0.3), w)
        for dy in DESL:
            for dx in DESL:
                x0 = min(max(cx + dx * lado - S / 2.0, 0.0), w - S)
                y0 = min(max(cy + dy * lado - S / 2.0, 0.0), max(0.0, h - S))
                fol = 0.04 * S
                if x < x0 + fol - 0.1 * lado or x + lado > x0 + S - fol + 0.1 * lado \
                        or y < y0 + fol - 0.15 * lado or y + lado > y0 + S - fol + 0.1 * lado:
                    continue
                br, li, corte = sujeira(rgb, x0, y0, S, x, y, lado)
                ax, ay = (x0 + S / 2.0 - cx) / lado, (y0 + S / 2.0 - cy) / lado
                n = -4.0 * br - 6.0 * li - 2.5 * corte - 0.8 * math.sqrt(ax * ax + ay * ay) - 0.6 * abs(k - 1.9)
                if melhor is None or n > melhor[0]:
                    melhor = (n, S, x0, y0, br, li, corte)
    if melhor is None:
        S, x0, y0, _, _ = recorte(w, h, x, y, lado)
        return (S, x0, y0) + sujeira(rgb, x0, y0, S, x, y, lado)
    return melhor[1:]


def enquadrar_quadro(w, h, S, x0, y0):
    """Quadrado escolhido → formato que o app e o painel desenham (janela quadrada + zoom em volta da origem)."""
    cx, cy = x0 + S / 2.0, y0 + S / 2.0
    zoom = min(max(S / w, 0.3), 1.0)
    topo = min(max(cy - w / 2.0, 0.0), max(0.0, h - w))
    if zoom >= 0.999:
        ox = oy = 0.5
    else:
        ox = min(max((cx / w - zoom / 2) / (1 - zoom), 0.0), 1.0)
        oy = min(max(((cy - topo) / w - zoom / 2) / (1 - zoom), 0.0), 1.0)
    return dict(y=topo / max(1.0, h - w), fx=ox, fy=oy, zoom=zoom)


def preparar(img_bgr):
    """Redimensiona para a largura de análise e limita páginas gigantes. Devolve (rgb, cinza)."""
    h0, w0 = img_bgr.shape[:2]
    h = max(1, round(h0 * LARG / w0))
    img = cv2.resize(img_bgr, (LARG, h), interpolation=cv2.INTER_AREA)[:LARG * 22]
    return cv2.cvtColor(img, cv2.COLOR_BGR2RGB), cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)


def rostos_da_pagina(cascata, rgb, cinza):
    """Todos os rostos da página com nota de retrato e o quadrado escolhido, do melhor para o pior."""
    h, w = cinza.shape[:2]
    if h <= w:
        return []
    achados = []
    for c in candidatos(cascata, cinza):
        x, y, lado, v = c['x'], c['y'], c['lado'], c['vizinhos']
        m = metricas_rosto(rgb, x, y, lado, v)
        q = grade24(rgb, x, y, lado)
        if m is None or q is None:
            continue
        p = chance_rosto(m, q, c, w)
        if p < CHANCE_MIN:
            continue
        S, x0, y0, branco, lisas, corte = melhor_quadro(rgb, x, y, lado)
        m2 = metricas_rosto(rgb, x, y, lado, v, (S, x0, y0))
        # capa limpa: quadrado sem balão/margem e sem atravessar o vão entre quadrinhos vale mais
        nota = nota_retrato(m2) + 4.0 * (p - 0.5) - 4.0 * max(0.0, branco - 0.15) - 6.0 * lisas - 2.5 * corte
        # rosto que sai da página (achado na página girada, encostado na borda) fica cortado na capa
        fx_ = (min(w, x + lado) - max(0, x)) / float(lado); fy_ = (min(h, y + lado) - max(0, y)) / float(lado)
        nota -= 6.0 * (1.0 - max(0.0, fx_) * max(0.0, fy_))
        achados.append(dict(x=x, y=y, lado=lado, vizinhos=v, chance=p, nota=nota, fofura=fofura(m2), quadro=(S, x0, y0)))
    return sorted(achados, key=lambda a: -a['nota'])


def melhor_da_pagina(cascata, img_bgr, url):
    """Melhor capa de uma página: o melhor retrato, ou o melhor quadrado sem rosto."""
    rgb, cinza = preparar(img_bgr)
    h, w = cinza.shape[:2]
    rostos = rostos_da_pagina(cascata, rgb, cinza)
    if rostos:
        r = rostos[0]
        return dict(url=url, rosto=True, nota=r['nota'], fofura=r['fofura'], **enquadrar_quadro(w, h, *r['quadro']))
    if h <= w:
        return dict(url=url, y=0.5, fx=0.5, fy=0.5, zoom=1.0, rosto=False, fofura=0.0, nota=nota_px(rgb, 0, h))
    melhor, melhor_topo = -1e9, 0
    passo = max(1, w // 4)
    for topo in range(0, h - w + 1, passo):
        n = nota_px(rgb, topo, w)
        if n > melhor:
            melhor, melhor_topo = n, topo
    return dict(url=url, y=melhor_topo / max(1, h - w), fx=0.5, fy=0.5, zoom=1.0, rosto=False, fofura=0.0, nota=melhor)
