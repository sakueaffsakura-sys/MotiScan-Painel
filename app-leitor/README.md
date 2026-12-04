# App de leitura MotiScan (Android)

- `www/` — a interface do app (HTML/CSS/JS). Também funciona no navegador.
- `android/` — projeto Android que mostra a interface num WebView.
- O GitHub monta o APK sozinho a cada mudança em `app-leitor/` (aba **Actions** → "APK do app de leitura").

**Baixar o APK:** https://github.com/sakueaffsakura-sys/MotiScan-Painel/releases/download/app-leitor/MotiScan.apk

## Assinatura
O APK é assinado com `android/moti-assinatura.jks` para que as atualizações instalem por cima da versão anterior.
Como o repositório é público, o mais seguro é mover a chave para os segredos do GitHub
(Settings → Secrets and variables → Actions):
- `MOTI_KEYSTORE_B64` — o arquivo `.jks` em base64
- `MOTI_KEYSTORE_SENHA` — a senha da chave

Com os segredos criados, o arquivo `.jks` pode ser apagado do repositório.
