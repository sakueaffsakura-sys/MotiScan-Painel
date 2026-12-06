package com.motiscan.app

import android.animation.Animator
import android.animation.AnimatorInflater
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.motiscan.app.dados.Estado
import kotlinx.coroutines.launch
import kotlinx.serialization.json.put
import com.motiscan.app.ui.AppMoti
import com.motiscan.app.ui.MotiTema

class MainActivity : ComponentActivity() {
    // ao voltar para o app, confere de novo as configurações (atualização obrigatória, manutenção, avisos)
    override fun onDestroy() {
        // fechou de verdade (voltar até sair): limpa o cache
        if (isFinishing) com.motiscan.app.dados.Limpeza.aoFechar(applicationContext)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        // vigia para limpar o cache quando o app for arrastado para fora dos recentes
        // (só dá para iniciar com o app na frente; se falhar, a limpeza acontece na próxima abertura)
        runCatching { startService(Intent(this, com.motiscan.app.dados.Sentinela::class.java)) }
        // voltou da tela "Instalar apps desconhecidos": continua a atualização
        com.motiscan.app.dados.Atualizador.aoVoltar(this)
        lifecycleScope.launch { runCatching { Estado.config = com.motiscan.app.dados.Repo.config() } }
        // saldo de gemas sempre em dia (ex.: gemas dadas pela equipe no painel aparecem ao voltar para o app)
        if (Estado.logado) lifecycleScope.launch { runCatching { Estado.atualizarGemas() } }
    }

    override fun onCreate(salvo: Bundle?) {
        val abertura = installSplashScreen()
        super.onCreate(salvo)
        // toda abertura do app (não só a primeira) começa em "Quem vai ler hoje?"
        if (salvo == null && Estado.logado) Estado.escolherPerfil = true
        // saída da abertura: o mochi cresce e some (res/animator).
        // Em alguns aparelhos o Android abre sem o ícone (ex.: pelo "Abrir" das configurações);
        // nesse caso, ou em qualquer falha, a abertura só é removida — nunca derruba o app.
        abertura.setOnExitAnimationListener { vista ->
            try {
                val icone = runCatching { vista.iconView }.getOrNull()
                val anims = mutableListOf<Animator>()
                if (icone != null) anims += AnimatorInflater.loadAnimator(this, R.animator.abertura_icone_saida).apply { setTarget(icone) }
                anims += AnimatorInflater.loadAnimator(this, R.animator.abertura_fundo_saida).apply { setTarget(vista.view) }
                AnimatorSet().apply {
                    playTogether(anims)
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) { runCatching { vista.remove() } }
                    })
                    start()
                }
            } catch (e: Throwable) {
                runCatching { vista.remove() }
            }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#000000")),
        )
        telaCheia()
        lerIntent(intent)
        setContent { MotiTema { AppMoti() } }
    }

    // app inteiro em tela cheia: some a barra de status e a de navegação;
    // deslizar da borda mostra por alguns segundos
    private fun telaCheia() {
        runCatching {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    override fun onWindowFocusChanged(temFoco: Boolean) {
        super.onWindowFocusChanged(temFoco)
        if (temFoco) telaCheia()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        lerIntent(intent)
    }

    // toque numa notificação de capítulo novo abre a obra
    private fun lerIntent(i: Intent?) {
        val id = i?.getLongExtra("obra_id", 0L) ?: 0L
        if (id > 0) Estado.abrirObra = id
        // veio de uma notificação inteligente: conta como aberta (o algoritmo aprende o que funciona)
        if (id > 0 && i?.getBooleanExtra("sugestao", false) == true) lifecycleScope.launch {
            runCatching { com.motiscan.app.dados.Api.rpc("notificacao_aberta", kotlinx.serialization.json.buildJsonObject { put("p_obra", id) }) }
        }
        i?.getStringExtra("abrir")?.let { Estado.abrirTela = it }
    }
}
