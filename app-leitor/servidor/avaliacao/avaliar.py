"""
Compara as capas de capítulo do algoritmo antigo (v3.4) com o novo (retrato.py) numa amostra de capítulos e
monta folhas com as duas capas lado a lado (antiga | nova). Só lê páginas do CDN; não grava nada no banco.
Uso: python avaliar.py amostra.json saida/
"""
import json
import os
import sys
import time

import cv2
import numpy as np
import requests

AQUI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(AQUI))
sys.path.insert(0, AQUI)
import retrato  # noqa: E402
import retrato_v34  # noqa: E402

sessao = requests.Session()
sessao.headers.update({
    'User-Agent': 'Mozilla/5.0 (Linux; Android 14; SM-A075F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36',
    'Accept': 'image/avif,image/webp,image/apng,image/*,*/*;q=0.8', 'Referer': 'https://mediocrescan.com/',
})
cascata = cv2.CascadeClassifier(os.path.join(os.path.dirname(AQUI), 'lbpcascade_animeface.xml'))
cache = {}


erros = {}


def imagem(url):
    if url not in cache:
        for t in range(4):
            r = sessao.get(url, timeout=40)
            if r.status_code in (403, 429, 503):
                erros[r.status_code] = erros.get(r.status_code, 0) + 1
                time.sleep(2 + 3 * t)
                continue
            r.raise_for_status()
            break
        else:
            raise RuntimeError(f'bloqueado {r.status_code}')
        cache[url] = cv2.imdecode(np.frombuffer(r.content, np.uint8), cv2.IMREAD_COLOR)
        time.sleep(0.3)
    return cache[url]


def capa(mod, paginas):
    melhor, vistas = None, 0
    for i in mod.ordem_paginas(len(paginas)):
        try:
            img = imagem(paginas[i])
        except Exception as ex:
            erros[str(ex)[:60]] = erros.get(str(ex)[:60], 0) + 1
            continue
        if img is None:
            continue
        e = mod.melhor_da_pagina(cascata, img, paginas[i]); vistas += 1
        if melhor is None or e['nota'] > melhor['nota']:
            melhor = e
        if melhor and melhor['rosto'] and vistas >= mod.MIN_PAGINAS and melhor['nota'] >= mod.EXCELENTE:
            break
    return melhor


def desenhar(c, lado=240):
    """Desenha a capa como o app: janela quadrada da largura da página, zoom em volta da origem (fx, fy)."""
    if not c:
        return np.full((lado, lado, 3), 40, np.uint8)
    img = imagem(c['url'])
    h0, w0 = img.shape[:2]
    w = 600; h = round(h0 * w / w0)
    pg = cv2.resize(img, (w, h), interpolation=cv2.INTER_AREA)
    topo = c['y'] * max(0, h - w)
    z = c['zoom']
    x0 = c['fx'] * (1 - z) * w; y0 = topo + c['fy'] * (1 - z) * w
    s = z * w
    q = pg[int(max(0, y0)):int(min(h, y0 + s)), int(max(0, x0)):int(min(w, x0 + s))]
    if q.size == 0:
        return np.full((lado, lado, 3), 40, np.uint8)
    return cv2.resize(q, (lado, lado), interpolation=cv2.INTER_AREA)


def main():
    caps = json.load(open(sys.argv[1]))
    saida = sys.argv[2]
    os.makedirs(saida, exist_ok=True)
    linhas, rel = [], []
    for n, c in enumerate(caps):
        t = time.time()
        a = capa(retrato_v34, c['paginas']); b = capa(retrato, c['paginas'])
        ia, ib = desenhar(a), desenhar(b)
        faixa = np.full((240, 8, 3), 255, np.uint8)
        linha = np.hstack([ia, faixa, ib])
        cab = np.full((34, linha.shape[1], 3), 20, np.uint8)
        txt = f"{n}: {c['obra'][:26]} #{c['numero']}"
        cv2.putText(cab, txt, (6, 14), cv2.FONT_HERSHEY_SIMPLEX, 0.42, (255, 255, 255), 1, cv2.LINE_AA)
        sub = f"v3.4 {a['nota']:.1f} p{c['paginas'].index(a['url']) if a else '-'} | v3.5 {b['nota']:.1f} p{c['paginas'].index(b['url']) if b else '-'}" if a and b else 'sem capa'
        cv2.putText(cab, sub, (6, 29), cv2.FONT_HERSHEY_SIMPLEX, 0.4, (180, 220, 255), 1, cv2.LINE_AA)
        linhas.append(np.vstack([cab, linha]))
        rel.append(dict(n=n, obra=c['obra'], numero=c['numero'], antiga=a, nova=b, seg=round(time.time() - t, 1)))
        print(n, c['obra'][:30], sub, f"{rel[-1]['seg']} s", erros, flush=True)
    # folhas de 6 capítulos (3 linhas x 2 colunas)
    for f in range(0, len(linhas), 6):
        grupo = linhas[f:f + 6]
        while len(grupo) % 2:
            grupo.append(np.zeros_like(linhas[0]))
        cols = [np.vstack(grupo[i::2]) for i in range(2)]
        folha = np.hstack([cols[0], np.full((cols[0].shape[0], 16, 3), 0, np.uint8), cols[1]])
        cv2.imwrite(os.path.join(saida, f'folha-{f // 6 + 1}.jpg'), folha, [cv2.IMWRITE_JPEG_QUALITY, 82])
    json.dump(rel, open(os.path.join(saida, 'resultado.json'), 'w'), ensure_ascii=False, indent=1, default=float)


if __name__ == '__main__':
    main()
