package com.motiscan.app

import android.content.Context
import android.os.Build
import com.motiscan.app.dados.Api
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Se o app fechar sozinho, guarda o erro e envia ao banco (tabela erros_app) na próxima abertura,
 * para a equipe saber exatamente o que aconteceu.
 */
object Relatorio {
    private const val ARQ = "moti_erros"

    fun iniciar(ctx: Context) {
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        val app = ctx.applicationContext
        Thread.setDefaultUncaughtExceptionHandler { linha, erro ->
            runCatching {
                val texto = (erro.stackTraceToString() + "\nlinha: " + linha.name).take(15000)
                app.getSharedPreferences(ARQ, Context.MODE_PRIVATE).edit().putString("pendente", texto).commit()
            }
            anterior?.uncaughtException(linha, erro)
        }
    }

    fun enviarPendente(ctx: Context) {
        val prefs = ctx.getSharedPreferences(ARQ, Context.MODE_PRIVATE)
        val texto = prefs.getString("pendente", null) ?: return
        val versao = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val corpo = buildJsonObject {
                    put("versao", versao); put("aparelho", "${Build.MANUFACTURER} ${Build.MODEL}")
                    put("android", Build.VERSION.SDK_INT); put("erro", texto)
                }.toString()
                Api.pedir("POST", "/rest/v1/erros_app", corpo = corpo, comLogin = false)
                prefs.edit().remove("pendente").apply()
            }
        }
    }
}
