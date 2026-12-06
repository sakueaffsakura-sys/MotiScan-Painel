"""Teste de precisão (só no branch teste-capas): baixa as páginas que o algoritmo olharia, em 600 px de largura,
e guarda CRIPTOGRAFADAS (só quem tem a chave privada abre)."""
import json, os, subprocess, sys, tarfile, io
import cv2, numpy as np, requests
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import retrato

AQUI = os.path.dirname(os.path.abspath(__file__))
s = requests.Session()
CH = os.environ['CHAVE_TESTE']
caps = json.load(open(os.path.join(AQUI, 'amostras_capitulos.json')))
os.makedirs('amostras', exist_ok=True)
chave = os.urandom(32).hex()
open('/tmp/k.txt', 'w').write(chave)
subprocess.run(['openssl', 'pkeyutl', '-encrypt', '-pubin', '-inkey', os.path.join(AQUI, 'amostras_pub.pem'),
                '-pkeyopt', 'rsa_padding_mode:oaep', '-in', '/tmp/k.txt', '-out', 'amostras/chave.bin'], check=True)
meta = []
for c in caps:
    buf = io.BytesIO(); tar = tarfile.open(fileobj=buf, mode='w')
    ok = 0
    for i in retrato.ordem_paginas(len(c['paginas']), 20):
        url = c['paginas'][i]
        try:
            r = s.get('https://hrafsdtarqqtvcqnvukb.supabase.co/functions/v1/teste-imagem', params={'url': url},
                      headers={'x-teste': CH, 'x-region': 'sa-east-1'}, timeout=60)
            r.raise_for_status()
            img = cv2.imdecode(np.frombuffer(r.content, np.uint8), cv2.IMREAD_COLOR)
            h0, w0 = img.shape[:2]
            h = max(1, round(h0 * 600 / w0))
            img = cv2.resize(img, (600, h), interpolation=cv2.INTER_AREA)[:600 * 22]
            ok_, jpg = cv2.imencode('.jpg', img, [cv2.IMWRITE_JPEG_QUALITY, 85])
            ti = tarfile.TarInfo(f"{c['id']}_{i:03d}.jpg"); ti.size = len(jpg); tar.addfile(ti, io.BytesIO(jpg.tobytes()))
            meta.append(dict(cap=c['id'], i=i, w0=w0, h0=h0, url=url)); ok += 1
        except Exception as e:
            print('falhou', c['id'], i, e, flush=True)
    tar.close()
    open('/tmp/t.tar', 'wb').write(buf.getvalue())
    subprocess.run(['openssl', 'enc', '-aes-256-cbc', '-pbkdf2', '-salt', '-pass', 'file:/tmp/k.txt', '-in', '/tmp/t.tar',
                    '-out', f"amostras/{c['id']}.enc"], check=True)
    print(c['id'], c['titulo'][:30], ok, 'páginas', len(buf.getvalue()) // 1024, 'KB', flush=True)
json.dump(meta, open('amostras/meta.json', 'w'))
print('pronto')
