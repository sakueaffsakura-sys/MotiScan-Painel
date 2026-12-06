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

    // carregador de imagens das CAPAS, miniaturas, fotos de perfil e mural: fica guardado no aparelho
    // (não é apagado ao fechar o app — por isso o fundo e as capas aparecem na hora)
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(Api.http)
        .crossfade(160)
        .respectCacheHeaders(false)
        // até 25% da memória para imagens já abertas: voltar a uma tela não baixa de novo
        .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.25).build() }
        // capas em JPEG sem transparência usam metade da memória
        .allowRgb565(true)
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("capas")).maxSizeBytes(220L * 1024 * 1024).build() }
        .build()
}

/** Carregador só das PÁGINAS dos capítulos (pesadas): é este cache que "Limpar cache ao fechar o app" apaga. */
object ImagensPaginas {
    @Volatile private var carregador: ImageLoader? = null
    fun de(ctx: android.content.Context): ImageLoader = carregador ?: synchronized(this) {
        carregador ?: ImageLoader.Builder(ctx.applicationContext)
            .okHttpClient(Api.http)
            .respectCacheHeaders(false)
            .memoryCache { coil.memory.MemoryCache.Builder(ctx.applicationContext).maxSizePercent(0.2).build() }
            .diskCache { DiskCache.Builder().directory(ctx.applicationContext.cacheDir.resolve("paginas")).maxSizeBytes(400L * 1024 * 1024).build() }
            .build().also { carregador = it }
    }
    fun seExistir(): ImageLoader? = carregador
}
