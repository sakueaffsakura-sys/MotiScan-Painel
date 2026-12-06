package com.motiscan.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.motiscan.app.dados.Api
import com.motiscan.app.dados.Favorito
import com.motiscan.app.dados.Obra
import com.motiscan.app.dados.Prefs
import com.motiscan.app.dados.num
import java.time.Instant
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

/** Avisa de capítulos novos nas obras com o sino ligado, mesmo com o app fechado. */
object Alertas {
    const val CANAL = "capitulos_novos"
    const val CANAL_SUGESTOES = "sugestoes"

    fun agendar(ctx: Context) {
        criarCanal(ctx)
        val pedido = PeriodicWorkRequestBuilder<AlertasWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("alertas_capitulos", ExistingPeriodicWorkPolicy.KEEP, pedido)
    }

    private fun criarCanal(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(NotificationChannel(CANAL, "Capítulos novos", NotificationManager.IMPORTANCE_DEFAULT))
            nm?.createNotificationChannel(NotificationChannel(CANAL_SUGESTOES, "Sugestões para você", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    @SuppressLint("MissingPermission")
    fun notificar(ctx: Context, o: Obra) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val abrir = Intent(ctx, MainActivity::class.java)
            .putExtra("obra_id", o.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, o.id.toInt(), abrir, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setColor(0xFFFF6FB5.toInt())
            .setContentTitle(o.titulo)
            .setContentText("Capítulo ${num(o.ultimo_cap_num)} disponível! 🌸")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(o.id.toInt(), n)
    }

    /** Notificação inteligente (escolhida pelo banco): capa grande, título e motivo. */
    @SuppressLint("MissingPermission")
    suspend fun notificarSugestao(ctx: Context, obraId: Long, titulo: String, texto: String, capa: String?, adulto: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val abrir = Intent(ctx, MainActivity::class.java).putExtra("obra_id", obraId).putExtra("sugestao", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, 900_000 + obraId.toInt(), abrir, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // capa da obra na notificação
        val imagem = capa?.let { url ->
            runCatching {
                val r = coil.ImageLoader(ctx).execute(
                    coil.request.ImageRequest.Builder(ctx).data(url).size(480, 640).allowHardware(false).build(),
                )
                (r.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            }.getOrNull()
        }
        val n = NotificationCompat.Builder(ctx, CANAL_SUGESTOES)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setColor(0xFFFF6FB5.toInt())
            .setContentTitle(titulo)
            .setContentText(texto)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .apply {
                if (imagem != null) setLargeIcon(imagem).setStyle(NotificationCompat.BigPictureStyle().bigPicture(imagem).bigLargeIcon(null as android.graphics.Bitmap?).setSummaryText(texto))
                else setStyle(NotificationCompat.BigTextStyle().bigText(texto))
                if (adulto) {
                    // obra +18: na tela de bloqueio aparece só um aviso discreto, sem título nem capa
                    setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    setPublicVersion(
                        NotificationCompat.Builder(ctx, CANAL_SUGESTOES).setSmallIcon(R.drawable.ic_notificacao).setColor(0xFFFF6FB5.toInt())
                            .setContentTitle("MotiScan").setContentText("Tem uma sugestão nova para você 💖").build(),
                    )
                }
            }
            .build()
        NotificationManagerCompat.from(ctx).notify(900_000 + obraId.toInt(), n)
    }

    @SuppressLint("MissingPermission")
    fun notificarCheckin(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val abrir = Intent(ctx, MainActivity::class.java).putExtra("abrir", "checkin")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, 777, abrir, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setColor(0xFFB04EE0.toInt())
            .setContentTitle("Check-in diário liberado 💎")
            .setContentText("Entre na MotiScan e colete suas gemas de hoje!")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(777, n)
    }
}

class AlertasWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Api.iniciar(applicationContext)
        Prefs.iniciar(applicationContext)
        if (Api.sessao == null || !Prefs.alertas) return Result.success()
        // check-in diário: avisa uma vez quando as 24h passarem
        runCatching {
            val prox = Prefs.texto("checkin_proximo")
            val pronto = prox == "agora" || (prox != null && java.time.OffsetDateTime.parse(prox).toInstant().isBefore(Instant.now()))
            if (pronto && prox != null && Prefs.texto("checkin_notificado") != prox) {
                Prefs.texto("checkin_notificado", prox)
                Alertas.notificarCheckin(applicationContext)
            }
        }
        return try {
            val desde = Prefs.ultimaChecagem.takeIf { it > 0 } ?: (System.currentTimeMillis() - 3_600_000L)
            val favs = Api.lista<Favorito>("favoritos", "select" to "obra_id,alertas", "alertas" to "eq.true")
            if (favs.isNotEmpty()) {
                val novas = Api.lista<Obra>(
                    "obras",
                    "select" to "id,titulo,ultimo_cap_num,ultimo_cap_em",
                    "id" to "in.(${favs.joinToString(",") { it.obra_id.toString() }})",
                    "ultimo_cap_em" to "gt.${Instant.ofEpochMilli(desde)}",
                )
                novas.forEach { Alertas.notificar(applicationContext, it) }
            }
            Prefs.ultimaChecagem = System.currentTimeMillis()
            // notificação inteligente: o banco decide se agora é uma boa hora e o que sugerir (no máx. 1 por dia)
            if (Prefs.sugestoes) runCatching {
                val perfil = Prefs.texto("perfil_${Api.sessao?.user_id}")
                val txt = Api.rpcTexto("notificacao_inteligente", kotlinx.serialization.json.buildJsonObject {
                    if (perfil != null) put("p_perfil", perfil)
                    // quem escondeu as obras +18 no app não recebe sugestão delas
                    put("p_sem18", Prefs.ocultar18 || !Prefs.maiorIdade)
                })
                val o = Api.json.parseToJsonElement(txt)
                if (o is kotlinx.serialization.json.JsonObject) {
                    val p = o.jsonObject
                    Alertas.notificarSugestao(
                        applicationContext, p["obra_id"]!!.jsonPrimitive.long,
                        p["titulo"]?.jsonPrimitive?.contentOrNull ?: "MotiScan", p["texto"]?.jsonPrimitive?.contentOrNull ?: "",
                        p["capa"]?.jsonPrimitive?.contentOrNull,
                        adulto = p["adulto"]?.jsonPrimitive?.booleanOrNull == true,
                    )
                }
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
