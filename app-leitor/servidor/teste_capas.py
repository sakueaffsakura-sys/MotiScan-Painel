"""Teste visual (só no branch teste-capas): compara a capa atual de cada capítulo com a do algoritmo novo."""
import json, os, sys, time
import cv2, numpy as np, requests
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import retrato

AQUI = os.path.dirname(os.path.abspath(__file__))
cascata = cv2.CascadeClassifier(os.path.join(AQUI, 'lbpcascade_animeface.xml'))
s = requests.Session()
s.headers.update({'User-Agent': 'Mozilla/5.0 (Linux; Android 14; SM-A075F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36',
                  'Accept': 'image/avif,image/webp,image/apng,image/*,*/*;q=0.8', 'Referer': 'https://mediocrescan.com/'})
cache = {}
def baixar(url):
    if url not in cache:
        if not url.startswith('https://cdn.mediocrescan.com/'):
            r = s.get(url, timeout=60); r.raise_for_status()
            cache[url] = cv2.imdecode(np.frombuffer(r.content, np.uint8), cv2.IMREAD_COLOR); return cache[url]
        r = s.get('https://hrafsdtarqqtvcqnvukb.supabase.co/functions/v1/teste-imagem', params={'url': url},
                  headers={'x-teste': '8b0234464152eadd5794bb50da115962', 'x-region': 'sa-east-1'}, timeout=60); r.raise_for_status()
        cache[url] = cv2.imdecode(np.frombuffer(r.content, np.uint8), cv2.IMREAD_COLOR)
    return cache[url]

def como_no_app(img, y, fx, fy, zoom, lado=220):
    h0, w0 = img.shape[:2]
    jan = min(w0, h0)
    topo = y * max(0, h0 - jan)
    z = min(max(zoom, 0.3), 1.0)
    x0 = fx * (1 - z) * jan; y0 = topo + fy * (1 - z) * jan; t = z * jan
    q = img[int(y0):int(y0 + t), int(x0):int(x0 + t)]
    return cv2.resize(q, (lado, lado), interpolation=cv2.INTER_AREA) if q.size else np.zeros((lado, lado, 3), np.uint8)

caps = json.load(open(os.path.join(AQUI, 'teste_capitulos.json')))
linhas = []
for c in caps:
    t0 = time.time(); pags = c['paginas']; melhor = None; vistas = 0; top = []
    for i in retrato.ordem_paginas(len(pags)):
        try:
            img = baixar(pags[i])
        except Exception as e:
            print('falhou', c['titulo'], i, e); continue
        vistas += 1
        rgb, cinza = retrato.preparar(img)
        h_, w_ = cinza.shape[:2]
        for r in retrato.rostos_da_pagina(cascata, rgb, cinza):
            m = retrato.metricas_rosto(rgb, r['x'], r['y'], r['lado'], r['vizinhos'])
            top.append((r['nota'], i, dict(url=pags[i], m=m, **retrato.enquadrar(w_, h_, r['x'], r['y'], r['lado']))))
        e = retrato.melhor_da_pagina(cascata, img, pags[i])
        if melhor is None or e['nota'] > melhor['nota']: melhor = e
        if melhor['rosto'] and vistas >= retrato.MIN_PAGINAS and melhor['nota'] >= retrato.EXCELENTE: break
    top.sort(key=lambda t: -t[0])
    if melhor is None:
        print('sem resultado', c['titulo']); continue
    print(f"{c['titulo'][:30]:30} cap {c['numero']}: {vistas} pág em {time.time()-t0:.0f}s, nota {melhor and round(melhor['nota'],2)}, rosto={melhor and melhor['rosto']}, top3={[ (round(n,1), i) for n, i, _ in top[:3]]}", flush=True)
    a = c.get('atual')
    img_a = como_no_app(baixar(a['url']), a['y'], a['fx'], a['fy'], a['zoom']) if a else np.zeros((220, 220, 3), np.uint8)
    for nota, i, e in top[:4]:
        print('   ', round(nota, 2), 'p', i, 'fofura', round(retrato.fofura(e['m']), 2), {k: (round(v, 3) if isinstance(v, float) else v) for k, v in e['m'].items() if k in ('rubor', 'brilho', 'olhos', 'pele', 'rel')}, flush=True)
    quadros = [img_a]
    for nota, i, e in top[:3]:
        q = como_no_app(baixar(e['url']), e['y'], e['fx'], e['fy'], e['zoom'])
        cv2.putText(q, f'{nota:.1f} p{i} f{retrato.fofura(e["m"]):.2f}', (6, 18), cv2.FONT_HERSHEY_SIMPLEX, 0.5, (0, 255, 255), 1)
        quadros.append(q)
    while len(quadros) < 4: quadros.append(np.zeros((220, 220, 3), np.uint8))
    faixa = np.full((236, 4 * 226 + 6, 3), 40, np.uint8)
    for k, q in enumerate(quadros): faixa[6:226, 6 + k * 226:226 + k * 226] = q
    cv2.putText(faixa, f"{c['titulo'][:30]} {c['numero']} (1o: atual no app)", (8, 234), cv2.FONT_HERSHEY_SIMPLEX, 0.35, (255, 255, 255), 1)
    linhas.append(faixa)
os.makedirs('saida', exist_ok=True)
for k in range(0, len(linhas), 6):
    cv2.imwrite(f'saida/comparacao{k // 6 + 1}.jpg', np.vstack(linhas[k:k + 6]), [cv2.IMWRITE_JPEG_QUALITY, 82])
print('pronto')
