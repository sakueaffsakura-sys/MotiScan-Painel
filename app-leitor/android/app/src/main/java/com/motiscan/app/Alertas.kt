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
import java.util.concurrent.TimeUnit

/** Avisa de capítulos novos nas obras com o sino ligado, mesmo com o app fechado. */
object Alertas {
    const val CANAL = "capitulos_novos"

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
}

class AlertasWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Api.iniciar(applicationContext)
        Prefs.iniciar(applicationContext)
        if (Api.sessao == null || !Prefs.alertas) return Result.success()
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
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
