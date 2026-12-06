package com.motiscan.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import com.motiscan.app.dados.Api
import com.motiscan.app.dados.Downloads
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Prefs

class MotiApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Relatorio.iniciar(this)
        Api.iniciar(this)
        Prefs.iniciar(this)
        // app fechado à força da última vez: limpa o cache antes de carregar qualquer imagem
        com.motiscan.app.dados.Limpeza.naAbertura(this)
        Downloads.iniciar(this)
        Estado.iniciar()
        Alertas.agendar(this)
        Relatorio.enviarPendente(this)
    }

    // carregador de imagens: guarda capas e páginas em cache no aparelho
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(Api.http)
        .crossfade(160)
        .respectCacheHeaders(false)
        // até 25% da memória para imagens já abertas: voltar a uma tela não baixa de novo
        .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.25).build() }
        // capas em JPEG sem transparência usam metade da memória
        .allowRgb565(true)
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("imagens")).maxSizeBytes(400L * 1024 * 1024).build() }
        .build()
}
