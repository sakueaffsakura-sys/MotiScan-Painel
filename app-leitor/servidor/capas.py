"""
Servidor de capas da MotiScan (roda no GitHub Actions, de 30 em 30 minutos).

Para cada capítulo sem capa — ou com capa automática ainda não validada — olha até 24 páginas espalhadas,
acha os ROSTOS dos personagens com o OpenCV (classificador lbpcascade_animeface) e escolhe o melhor RETRATO
(close grande, nítido, com cor, sem balão), centralizado; sem rosto, a busca por pele + contornos (retrato.py). O resultado é salvo no banco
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

import retrato

FUNCAO = 'https://hrafsdtarqqtvcqnvukb.supabase.co/functions/v1/capas-servidor'
CASCATA = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'lbpcascade_animeface.xml')
LIMITE_MIN = float(os.environ.get('CAPAS_MINUTOS', '40'))
LOTE = int(os.environ.get('CAPAS_LOTE', '30'))
PARALELO = int(os.environ.get("CAPAS_PARALELO", "2"))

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


# ---------------- análise: ver retrato.py (mesmo algoritmo do painel e do app) ----------------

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
    img = cv2.imdecode(np.frombuffer(baixar(url), np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise ValueError('imagem inválida')
    return retrato.melhor_da_pagina(cascata, img, url)


def capitulo(c):
    """Olha até 24 páginas espalhadas pelo capítulo e fica com o melhor retrato (para cedo se achar um excelente)."""
    paginas = c['paginas']
    melhor, erros, bloqueios, vistas = None, [], 0, 0
    for i in retrato.ordem_paginas(len(paginas)):
        try:
            e = analisar(paginas[i]); vistas += 1
            if melhor is None or e['nota'] > melhor['nota']: melhor = e
        except Bloqueado:
            bloqueios += 1
            if melhor is None and bloqueios >= 2:  # CDN recusando este capítulo agora: não insiste
                break
        except Exception as ex:  # página que não abre: tenta a próxima
            erros.append(str(ex)[:80])
            if not melhor and len(erros) >= 6: break
        if melhor and melhor['rosto'] and vistas >= retrato.MIN_PAGINAS and melhor['nota'] >= retrato.EXCELENTE:
            break
    if melhor is None:
        if bloqueios:  # só bloqueio do CDN: fica na fila para a próxima rodada
            return None, ('bloqueado', c['id'])
        return None, {'id': c['id'], 'motivo': '; '.join(erros[:3]) or 'sem páginas'}
    item = {k: (float(v) if isinstance(v, (float, np.floating)) else v) for k, v in melhor.items()}
    item['rosto'] = bool(item['rosto']); item['id'] = c['id']; item['versao'] = retrato.VERSAO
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
