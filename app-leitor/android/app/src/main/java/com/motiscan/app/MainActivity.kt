package com.motiscan.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.motiscan.app.dados.Estado
import com.motiscan.app.ui.AppMoti
import com.motiscan.app.ui.MotiTema

class MainActivity : ComponentActivity() {
    override fun onCreate(salvo: Bundle?) {
        installSplashScreen()
        super.onCreate(salvo)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#000000")),
        )
        lerIntent(intent)
        setContent { MotiTema { AppMoti() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        lerIntent(intent)
    }

    // toque numa notificação de capítulo novo abre a obra
    private fun lerIntent(i: Intent?) {
        val id = i?.getLongExtra("obra_id", 0L) ?: 0L
        if (id > 0) Estado.abrirObra = id
        i?.getStringExtra("abrir")?.let { Estado.abrirTela = it }
    }
}
