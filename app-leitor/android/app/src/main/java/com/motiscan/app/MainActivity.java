package com.motiscan.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** App de leitura MotiScan: mostra a interface web (assets/www) num WebView. */
public class MainActivity extends Activity {
    private static final String ORIGEM = "https://appassets.androidplatform.net";
    private static final String INICIO = ORIGEM + "/assets/www/index.html";
    private WebView web;
    private File pastaOffline;
    private final ExecutorService fila = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle salvo) {
        super.onCreate(salvo);
        pastaOffline = new File(getFilesDir(), "offline");
        pastaOffline.mkdirs();

        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        setContentView(web);

        // /assets/ = interface do app; /offline/ = capítulos baixados (leitura sem internet)
        final WebViewAssetLoader carregador = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .addPathHandler("/offline/", new WebViewAssetLoader.InternalStoragePathHandler(this, pastaOffline))
                .build();

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setUserAgentString(s.getUserAgentString() + " MotiScanApp/" + versao());

        web.addJavascriptInterface(new Ponte(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                return carregador.shouldInterceptRequest(req.getUrl());
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                // depois de carregar, a janela troca o degradê da abertura pelo fundo escuro do app
                getWindow().setBackgroundDrawable(new ColorDrawable(Color.parseColor("#0B0509")));
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                Uri u = req.getUrl();
                if ("appassets.androidplatform.net".equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignorado) { }
                return true;
            }
        });

        if (salvo != null) web.restoreState(salvo);
        else web.loadUrl(INICIO);
    }

    private String versao() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "1"; }
    }

    @Override
    protected void onSaveInstanceState(Bundle estado) {
        super.onSaveInstanceState(estado);
        web.saveState(estado);
    }

    /** Botão voltar: a página decide; se ela disser "false", o app fecha. */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("(window.voltarApp ? window.voltarApp() : false)", resultado -> {
            if (!"true".equals(resultado)) MainActivity.super.onBackPressed();
        });
    }

    @Override protected void onPause() { super.onPause(); web.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }

    private void avisarPagina(String js) {
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }

    private static boolean chaveValida(String chave) {
        return chave != null && chave.matches("[a-z0-9_-]{1,80}");
    }

    private static void apagarTudo(File f) {
        File[] filhos = f.listFiles();
        if (filhos != null) for (File c : filhos) apagarTudo(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** Funções que a página chama: window.Android.* */
    private class Ponte {
        @JavascriptInterface
        public boolean disponivel() { return true; }

        @JavascriptInterface
        public void pedirNotificacoes() {
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7));
            }
        }

        @JavascriptInterface
        public void compartilhar(String texto) {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, texto);
            runOnUiThread(() -> startActivity(Intent.createChooser(i, "Compartilhar")));
        }

        /**
         * Baixa as páginas de um capítulo para a memória do app.
         * pedido = {"chave":"o12-c345","paginas":["https://...", ...]}
         * Avisa a página por window.aoBaixar(chave, feitas, total, arquivosJSON|null, erro|null).
         */
        @JavascriptInterface
        public void baixarCapitulo(String pedido) {
            fila.execute(() -> {
                String chave = "";
                try {
                    JSONObject p = new JSONObject(pedido);
                    chave = p.getString("chave");
                    if (!chaveValida(chave)) throw new Exception("chave inválida");
                    JSONArray paginas = p.getJSONArray("paginas");
                    File pasta = new File(pastaOffline, chave);
                    pasta.mkdirs();
                    JSONArray arquivos = new JSONArray();
                    int total = paginas.length();
                    for (int n = 0; n < total; n++) {
                        String url = paginas.getString(n);
                        String ext = url.replaceAll("[?#].*$", "").replaceAll("^.*\\.", "").toLowerCase();
                        if (!ext.matches("jpe?g|png|webp|gif|avif")) ext = "jpg";
                        String nome = String.format("%03d.%s", n + 1, ext);
                        File destino = new File(pasta, nome);
                        if (!destino.exists() || destino.length() == 0) baixar(url, destino);
                        arquivos.put(chave + "/" + nome);
                        avisarPagina("window.aoBaixar&&aoBaixar(" + JSONObject.quote(chave) + "," + (n + 1) + "," + total + ",null,null)");
                    }
                    avisarPagina("window.aoBaixar&&aoBaixar(" + JSONObject.quote(chave) + "," + total + "," + total + "," + arquivos + ",null)");
                } catch (Exception e) {
                    avisarPagina("window.aoBaixar&&aoBaixar(" + JSONObject.quote(chave) + ",0,0,null," + JSONObject.quote(String.valueOf(e.getMessage())) + ")");
                }
            });
        }

        @JavascriptInterface
        public void apagarDownload(String chave) {
            if (chaveValida(chave)) apagarTudo(new File(pastaOffline, chave));
        }

        /** Espaço usado pelos downloads, em bytes. */
        @JavascriptInterface
        public long espacoUsado() { return tamanho(pastaOffline); }
    }

    private static long tamanho(File f) {
        if (f.isFile()) return f.length();
        long t = 0;
        File[] filhos = f.listFiles();
        if (filhos != null) for (File c : filhos) t += tamanho(c);
        return t;
    }

    private static void baixar(String endereco, File destino) throws Exception {
        HttpURLConnection c = null;
        for (int tentativa = 0; tentativa < 3; tentativa++) {
            try {
                c = (HttpURLConnection) new URL(endereco).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MotiScanApp");
                if (c.getResponseCode() >= 400) throw new Exception("HTTP " + c.getResponseCode());
                File tmp = new File(destino.getPath() + ".parte");
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[32 * 1024];
                    int lidos;
                    while ((lidos = in.read(buf)) > 0) out.write(buf, 0, lidos);
                }
                if (!tmp.renameTo(destino)) throw new Exception("não salvou a página");
                return;
            } catch (Exception e) {
                if (tentativa == 2) throw e;
                Thread.sleep(800L * (tentativa + 1));
            } finally {
                if (c != null) c.disconnect();
            }
        }
    }
}
