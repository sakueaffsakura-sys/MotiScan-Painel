package com.motiscan.app.dados

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import java.io.File

/**
 * Limpeza do cache ao fechar o app.
 *
 * Apaga as imagens guardadas (capas e páginas já vistas), a cópia baixada de atualização e outros temporários.
 * NÃO apaga: capítulos baixados para ler sem internet, login, lista, progresso e preferências.
 *
 * O Android nem sempre avisa quando o app é fechado, então são três caminhos:
 *  1. fechou pelo "voltar" (a tela termina) → limpa na hora;
 *  2. arrastou o app para fora da lista de recentes → o [Sentinela] percebe e limpa;
 *  3. o sistema matou o app sem avisar → limpa logo na próxima abertura, antes de carregar imagens.
 */
object Limpeza {
    /** Tamanho do cache de imagens + temporários, em bytes. */
    fun tamanho(ctx: Context): Long = ctx.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    @OptIn(ExperimentalCoilApi::class)
    @Synchronized
    fun limpar(ctx: Context, motivo: String) {
        val app = ctx.applicationContext
        runCatching { app.imageLoader.memoryCache?.clear() }
        runCatching { app.imageLoader.diskCache?.clear() }
        // temporários (menos a atualização que está sendo instalada agora)
        val emUso = Atualizador.fase !is Atualizador.Fase.Parado && Atualizador.fase !is Atualizador.Fase.Erro
        app.cacheDir.listFiles()?.forEach { f ->
            if (f.name == "atualizacao" && emUso) return@forEach
            if (f.name == "imagens") return@forEach // o próprio Coil já limpou
            runCatching { f.deleteRecursively() }
        }
        Repo.limparMemoria()
        Prefs.sessaoAberta = false
        Prefs.texto("ultima_limpeza", "${System.currentTimeMillis()}|$motivo")
    }

    /** Chamado na abertura: se a última sessão não limpou (app fechado à força), limpa agora. */
    fun naAbertura(ctx: Context) {
        val precisa = Prefs.limparAoFechar && Prefs.sessaoAberta
        Prefs.sessaoAberta = true
        if (precisa) emSegundoPlano { limpar(ctx, "abertura"); Prefs.sessaoAberta = true }
    }

    fun aoFechar(ctx: Context) {
        if (Prefs.limparAoFechar) emSegundoPlano { limpar(ctx, "fechou") } else Prefs.sessaoAberta = false
    }

    /** apagar centenas de arquivos não pode travar a tela */
    private fun emSegundoPlano(bloco: () -> Unit) = Thread { runCatching(bloco) }.apply { name = "limpeza"; start() }
}

/** Serviço "vigia": só existe para saber quando o app é arrastado para fora dos recentes. */
class Sentinela : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY
    override fun onTaskRemoved(rootIntent: Intent?) {
        Limpeza.aoFechar(applicationContext)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }
}

@Suppress("unused")
private fun File.tamanhoTotal(): Long = walkTopDown().filter { it.isFile }.sumOf { it.length() }
