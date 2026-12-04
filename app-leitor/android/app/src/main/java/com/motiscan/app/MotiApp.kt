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
        Downloads.iniciar(this)
        Estado.iniciar()
        Alertas.agendar(this)
        Relatorio.enviarPendente(this)
    }

    // carregador de imagens: guarda capas e páginas em cache no aparelho
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(Api.http)
        .crossfade(true)
        .respectCacheHeaders(false)
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("imagens")).maxSizeBytes(400L * 1024 * 1024).build() }
        .build()
}
