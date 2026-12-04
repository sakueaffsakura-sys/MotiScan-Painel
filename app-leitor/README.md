# App MotiScan (Android nativo)

App de leitura da MotiScan escrito em **Kotlin + Jetpack Compose** (código Android puro, sem WebView/HTML).

- `android/` — projeto Android Studio (abra esta pasta no Android Studio).
  - `dados/` — conexão com o Supabase (login, obras, capítulos), estado do app, downloads offline.
  - `ui/` — telas: Entrada, Início, Busca, Destaques, Minhas Obras, Mais, Obra, Leitor.
  - `Alertas.kt` — aviso de capítulos novos em segundo plano (WorkManager).
- O GitHub monta o APK sozinho a cada mudança em `app-leitor/android/` (aba **Actions** → "APK do app de leitura").
- As fontes (Poppins e Dancing Script) são baixadas durante a montagem. Para abrir no Android Studio,
  rode antes o passo "Baixar as fontes" do arquivo `.github/workflows/apk-leitor.yml` (ou baixe as fontes para `app/src/main/res/font/`).
- `www/` — versão antiga para navegador (não vai dentro do APK).

**Baixar o APK:** https://github.com/sakueaffsakura-sys/MotiScan-Painel/releases/download/app-leitor/MotiScan.apk

## Assinatura
O APK é assinado com `android/moti-assinatura.jks` para que as atualizações instalem por cima da versão anterior.
Como o repositório é público, o mais seguro é mover a chave para os segredos do GitHub
(Settings → Secrets and variables → Actions): `MOTI_KEYSTORE_B64` (o .jks em base64) e `MOTI_KEYSTORE_SENHA`.
