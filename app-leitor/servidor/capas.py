"""
Servidor de capas da MotiScan (roda no GitHub Actions, de 30 em 30 minutos).

Para cada capítulo sem capa — ou com capa feita pelo app e ainda não validada — baixa as mesmas páginas
que o app olha, acha os ROSTOS dos personagens com o OpenCV (classificador lbpcascade_animeface) e escolhe
o mais expressivo; sem rosto, usa a mesma busca por pele + contornos do app. O resultado é salvo no banco
como capa "do servidor" (validada). Capas escolhidas pela equipe no painel nunca são trocadas.

Sem senha: o banco só aceita o token OIDC que o GitHub assina para este workflow.
"""
import concurrent.futures as cf
import os
import sys
import time

import cv2
import numpy as np
import requests

FUNCAO = 'https://hrafsdtarqqtvcqnvukb.supabase.co/functions/v1/capas-servidor'
CASCATA = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'lbpcascade_animeface.xml')
LARG = 300            # mesma largura de análise do app
LIMITE_MIN = float(os.environ.get('CAPAS_MINUTOS', '40'))
LOTE = int(os.environ.get('CAPAS_LOTE', '120'))
PARALELO = int(os.environ.get('CAPAS_PARALELO', '3'))

sessao = requests.Session()
# o CDN das páginas (Cloudflare) recusa robôs: pedimos como um navegador comum, devagar
sessao.headers.update({
    'User-Agent': 'Mozilla/5.0 (Linux; Android 14; SM-A075F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36',
    'Accept': 'image/avif,image/webp,image/apng,image/*,*/*;q=0.8',
    'Accept-Language': 'pt-BR,pt;q=0.9',
    'Referer': 'https://mediocrescan.com/',
})


class Bloqueado(Exception):
    """O CDN recusou (403/429): não é defeito do capítulo, é só para tentar de novo mais tarde."""
cascata = cv2.CascadeClassifier(CASCATA)
if cascata.empty():
    sys.exit('não consegui abrir o classificador de rostos')


def token():
    url = os.environ['ACTIONS_ID_TOKEN_REQUEST_URL'] + '&audience=motiscan-capas'
    r = requests.get(url, headers={'Authorization': 'bearer ' + os.environ['ACTIONS_ID_TOKEN_REQUEST_TOKEN']}, timeout=30)
    r.raise_for_status()
    return r.json()['value']


def api(corpo):
    for tentativa in range(3):
        try:
            r = requests.post(FUNCAO, json=corpo, headers={'Authorization': 'Bearer ' + token()}, timeout=180)
            if r.status_code >= 500 and tentativa < 2:
                time.sleep(3 * (tentativa + 1)); continue
            r.raise_for_status()
            return r.json()
        except requests.RequestException:
            if tentativa == 2: raise
            time.sleep(3 * (tentativa + 1))


# ---------------- análise (igual ao app) ----------------

def eh_pele(r, g, b):
    claro = (r > 200) & (g > 165) & (b > 130) & (r - b >= 18) & (r - b <= 95) & (r - g >= 6) & (r - g <= 60)
    medio = (r > 120) & (g > 70) & (b > 45) & (r - g >= 12) & (r - g <= 80) & (g >= b - 5) & (r - b >= 25) & (r - b <= 130)
    return (r >= 90) & (r > g) & (r > b) & (claro | medio)


def lum(r, g, b):
    return 0.299 * r + 0.587 * g + 0.114 * b


def nota_px(rgb, topo, lado):
    """Mesma nota do app: rosto enquadrado (pele ~32%), traços e cores junto da pele, contraste; fundo liso perde."""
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


def nota_rosto(cinza, x, y, lado, vizinhos):
    s = max(1, lado // 24)
    bloco = cinza[y:y + lado, x:x + lado].astype(np.int32)
    a = bloco[:-s:s, :-s:s]; d = bloco[:-s:s, s::s][:, :a.shape[1]]; b = bloco[s::s, :-s:s][:a.shape[0]]
    m = min(a.shape[0], d.shape[0], b.shape[0]); k = min(a.shape[1], d.shape[1], b.shape[1])
    if m == 0 or k == 0: return vizinhos * 0.05
    a, d, b = a[:m, :k], d[:m, :k], b[:m, :k]
    return float((np.abs(a - d) + np.abs(a - b)).mean() / 40.0 + vizinhos * 0.05)


def baixar(url):
    # bloqueio do CDN: tenta só mais 1 vez, rápido (esperar muito deixava a rodada inteira lenta)
    for tentativa in range(2):
        r = sessao.get(url, timeout=40)
        if r.status_code in (403, 429, 503):
            if tentativa == 0: time.sleep(1.0)
            continue
        r.raise_for_status()
        return r.content
    raise Bloqueado(f'{r.status_code} bloqueado pelo CDN')


def analisar(url):
    conteudo = baixar(url)
    img = cv2.imdecode(np.frombuffer(conteudo, np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise ValueError('imagem inválida')
    h0, w0 = img.shape[:2]
    h = max(1, round(h0 * LARG / w0))
    img = cv2.resize(img, (LARG, h), interpolation=cv2.INTER_AREA)[:LARG * 22]
    h, w = img.shape[:2]
    rgb = cv2.cvtColor(img, cv2.COLOR_BGR2RGB)
    cinza = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    if h > w:
        rostos, _, pesos = cascata.detectMultiScale3(cv2.equalizeHist(cinza), scaleFactor=1.1, minNeighbors=3,
                                                     minSize=(max(24, int(w * 0.15)),) * 2, outputRejectLevels=True)
        if len(rostos):
            # vizinhos ~ força da detecção: usa o peso do último estágio como desempate
            cand = [(nota_rosto(cinza, int(x), int(y), int(lado), 3 + float(p)), int(x), int(y), int(lado))
                    for (x, y, lado, _), p in zip(rostos, np.ravel(pesos))]
            nr, x, y, lado = max(cand)
            cx = x + lado / 2; cy = y + lado * 0.55
            topo = min(max(cy - w / 2, 0), h - w)
            lado_c = min(max(lado * 1.9, w * 0.3), w)
            return dict(url=url, y=topo / max(1, h - w), fx=min(max(cx / w, 0), 1), fy=min(max((cy - topo) / w, 0), 1),
                        zoom=min(max(lado_c / w, 0.3), 1), rosto=True, nota=10.0 + nr + lado / w * 4)
    if h <= w:
        return dict(url=url, y=0.5, fx=0.5, fy=0.5, zoom=1.0, rosto=False, nota=nota_px(rgb, 0, h))
    melhor_topo, melhor = 0, -1e9
    passo = max(1, w // 4)
    for topo in range(0, h - w + 1, passo):
        n = nota_px(rgb, topo, w)
        if n > melhor: melhor, melhor_topo = n, topo
    return dict(url=url, y=melhor_topo / max(1, h - w), fx=0.5, fy=0.5, zoom=1.0, rosto=False, nota=melhor)


def capitulo(c):
    melhor, erros, bloqueios = None, [], 0
    for url in c['paginas']:
        try:
            e = analisar(url)
            if melhor is None or e['nota'] > melhor['nota']: melhor = e
        except Bloqueado:
            bloqueios += 1
            if melhor is None and bloqueios >= 2:  # CDN recusando este capítulo agora: não insiste
                break
        except Exception as ex:  # página que não abre: tenta a próxima
            erros.append(str(ex)[:80])
    if melhor is None:
        if bloqueios:  # só bloqueio do CDN: fica na fila para a próxima rodada
            return None, ('bloqueado', c['id'])
        return None, {'id': c['id'], 'motivo': '; '.join(erros) or 'sem páginas'}
    melhor.pop('nota')
    item = {k: (float(v) if isinstance(v, (float, np.floating)) else v) for k, v in melhor.items()}
    item['rosto'] = bool(item['rosto']); item['id'] = c['id']
    return item, None


def main():
    inicio = time.time(); total = rostos = falhas = 0
    while time.time() - inicio < LIMITE_MIN * 60:
        caps = api({'acao': 'pendentes', 'qtd': LOTE}).get('capitulos', [])
        if not caps:
            break
        itens, erros, adiados = [], [], []
        with cf.ThreadPoolExecutor(PARALELO) as pool:
            for item, erro in pool.map(capitulo, caps):
                if item: itens.append(item)
                if isinstance(erro, tuple): adiados.append(erro[1])
                elif erro: erros.append(erro)
        bloqueados = len(adiados)
        r = api({'acao': 'salvar', 'itens': itens, 'falhas': erros, 'adiados': adiados})
        total += len(itens); rostos += sum(1 for i in itens if i['rosto']); falhas += len(erros)
        print(f'lote: {len(itens)} capas ({sum(1 for i in itens if i["rosto"])} com rosto), {len(erros)} falha(s), {bloqueados} bloqueado(s) -> {r}', flush=True)
        if bloqueados > len(caps) * 0.6:
            print('o CDN está bloqueando agora; paro e tento na próxima rodada', flush=True)
            break
        if len(caps) < LOTE:
            break
    print(f'fim: {total} capa(s), {rostos} com rosto, {falhas} falha(s) em {round((time.time() - inicio) / 60, 1)} min')


if __name__ == '__main__':
    main()
