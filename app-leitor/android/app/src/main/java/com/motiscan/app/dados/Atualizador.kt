package com.motiscan.app.dados

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Atualização por dentro do app: baixa o APK novo (com barra de progresso) e abre o instalador do Android,
 * sem precisar sair para o navegador. Na 1ª vez o Android pede para liberar "Instalar apps desconhecidos" para a MotiScan.
 */
object Atualizador {
    sealed interface Fase {
        data object Parado : Fase
        data class Baixando(val feito: Long, val total: Long) : Fase { val fracao: Float get() = if (total > 0) (feito.toFloat() / total).coerceIn(0f, 1f) else 0f }
        data object PedindoPermissao : Fase
        data object Pronto : Fase
        data class Erro(val msg: String) : Fase
    }

    var fase by mutableStateOf<Fase>(Fase.Parado)
    private var arquivo: File? = null

    private fun pasta(ctx: Context) = File(ctx.cacheDir, "atualizacao").apply { mkdirs() }

    /** Baixa o APK (ou reaproveita o já baixado da mesma versão) e chama o instalador. */
    suspend fun atualizar(ctx: Context, link: String, versao: Long) {
        if (fase is Fase.Baixando) return
        try {
            val destino = File(pasta(ctx), "MotiScan-$versao.apk")
            if (!destino.exists() || destino.length() < 1_000_000) {
                pasta(ctx).listFiles()?.forEach { it.delete() }
                baixar(link, destino)
            }
            arquivo = destino
            instalar(ctx)
        } catch (e: Exception) {
            fase = Fase.Erro(msgErro(e).ifBlank { "Não consegui baixar a atualização. Verifique a internet." })
        }
    }

    private suspend fun baixar(link: String, destino: File) = withContext(Dispatchers.IO) {
        fase = Fase.Baixando(0, 0)
        val temp = File(destino.parentFile, destino.name + ".parte")
        Api.http.newCall(Request.Builder().url(link).build()).execute().use { r ->
            if (!r.isSuccessful) throw ErroApi(r.code, "Erro ${r.code} ao baixar a atualização")
            val corpo = r.body ?: throw ErroApi(0, "Download vazio")
            val total = corpo.contentLength()
            var feito = 0L
            var ultimo = 0L
            corpo.byteStream().use { entrada ->
                temp.outputStream().use { saida ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = entrada.read(buf)
                        if (n < 0) break
                        saida.write(buf, 0, n)
                        feito += n
                        if (feito - ultimo > 256 * 1024) { ultimo = feito; fase = Fase.Baixando(feito, total) }
                    }
                }
            }
            fase = Fase.Baixando(feito, if (total > 0) total else feito)
        }
        if (!temp.renameTo(destino)) { temp.copyTo(destino, overwrite = true); temp.delete() }
    }

    /** Abre o instalador. Se o Android ainda não deixa a MotiScan instalar apps, leva para a tela da permissão. */
    fun instalar(ctx: Context) {
        val apk = arquivo ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ctx.packageManager.canRequestPackageInstalls()) {
            fase = Fase.PedindoPermissao
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.arquivos", apk)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
            .onSuccess { fase = Fase.Pronto }
            .onFailure { fase = Fase.Erro("Não consegui abrir o instalador do Android.") }
    }

    /** Ao voltar para o app (ex.: depois de liberar a permissão), continua de onde parou. */
    fun aoVoltar(ctx: Context) {
        if (fase == Fase.PedindoPermissao && arquivo != null) instalar(ctx)
    }

    val baixado: Boolean get() = arquivo?.exists() == true
}
