"""
Escolha da capa do capítulo: o melhor RETRATO de personagem (versão 3.4).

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
"""
import math

import cv2
import numpy as np

VERSAO = '3.4'        # versão do algoritmo (o banco refaz as capas automáticas de versões antigas)
LARG = 300            # largura de análise (igual ao app e ao painel)
MAX_PAGINAS = 24      # páginas olhadas por capítulo
MIN_PAGINAS = 12      # olha pelo menos isso antes de parar num retrato excelente
EXCELENTE = 17.5      # nota de um close nítido, de olhos abertos e limpo: dá para parar de procurar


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


def metricas_rosto(rgb, x, y, lado, viz):
    """Medidas do rosto e do recorte (na largura LARG) usadas na nota de retrato."""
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
    lado_c, rx0, ry0, _, _ = recorte(w, h, x, y, lado)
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


def preparar(img_bgr):
    """Redimensiona para a largura de análise e limita páginas gigantes. Devolve (rgb, cinza)."""
    h0, w0 = img_bgr.shape[:2]
    h = max(1, round(h0 * LARG / w0))
    img = cv2.resize(img_bgr, (LARG, h), interpolation=cv2.INTER_AREA)[:LARG * 22]
    return cv2.cvtColor(img, cv2.COLOR_BGR2RGB), cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)


def rostos_da_pagina(cascata, rgb, cinza):
    """Todos os rostos da página com nota de retrato, do melhor para o pior."""
    h, w = cinza.shape[:2]
    if h <= w:
        return []
    caixas, vizinhos = cascata.detectMultiScale2(cv2.equalizeHist(cinza), scaleFactor=1.1, minNeighbors=3,
                                                 minSize=(max(24, int(w * 0.15)),) * 2)
    achados = []
    for (x, y, lado, _), v in zip(caixas, np.ravel(vizinhos)):
        x, y, lado, v = int(x), int(y), int(lado), int(v)
        m = metricas_rosto(rgb, x, y, lado, v)
        if m is None:
            continue
        achados.append(dict(x=x, y=y, lado=lado, vizinhos=v, nota=nota_retrato(m), fofura=fofura(m)))
    return sorted(achados, key=lambda a: -a['nota'])


def melhor_da_pagina(cascata, img_bgr, url):
    """Melhor capa de uma página: o melhor retrato, ou o melhor quadrado sem rosto."""
    rgb, cinza = preparar(img_bgr)
    h, w = cinza.shape[:2]
    rostos = rostos_da_pagina(cascata, rgb, cinza)
    if rostos:
        r = rostos[0]
        return dict(url=url, rosto=True, nota=r['nota'], fofura=r['fofura'], **enquadrar(w, h, r['x'], r['y'], r['lado']))
    if h <= w:
        return dict(url=url, y=0.5, fx=0.5, fy=0.5, zoom=1.0, rosto=False, fofura=0.0, nota=nota_px(rgb, 0, h))
    melhor, melhor_topo = -1e9, 0
    passo = max(1, w // 4)
    for topo in range(0, h - w + 1, passo):
        n = nota_px(rgb, topo, w)
        if n > melhor:
            melhor, melhor_topo = n, topo
    return dict(url=url, y=melhor_topo / max(1, h - w), fx=0.5, fy=0.5, zoom=1.0, rosto=False, fofura=0.0, nota=melhor)
