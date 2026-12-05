package com.motiscan.app.dados

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Resposta do banco ao registrar o tempo de leitura de um capítulo. */
@Serializable
data class RespLeitura(
    val ok: Boolean = false,
    val ativo: Boolean = true,
    val valida: Boolean = false,
    val motivo: String? = null,
    val ganhou: Int = 0,
    val faltam: Int = 0,
    val meta: Int = 3,
    val qtd: Int = 3,
    val saldo: Int? = null,
)

@Serializable
data class EstadoLeitura(val ativo: Boolean = true, val qtd: Int = 3, val faltam: Int = 3, val meta: Int = 3)

/**
 * Gemas por leitura: o app mede só o tempo em que a pessoa está de fato lendo
 * (app aberto e rolando a página) e manda para o banco, que decide se o capítulo
 * "valeu" e paga as gemas a cada 3–4 capítulos lidos.
 */
object GemasLeitura {
    /** quanto falta para o próximo prêmio (null = ainda não sabe / sem login / desligado) */
    var estado by mutableStateOf<EstadoLeitura?>(null)
    /** prêmio que acabou de sair, para a comemoração na tela */
    var premio by mutableStateOf<Int?>(null)

    suspend fun atualizarEstado() {
        if (Api.sessao == null) { estado = null; return }
        runCatching { Api.json.decodeFromString<EstadoLeitura>(Api.rpcTexto("estado_leitura", buildJsonObject { })) }
            .onSuccess { estado = it }
    }

    suspend fun registrar(capId: Long, segundos: Int, paginasVistas: Int, terminou: Boolean): RespLeitura? {
        if (Api.sessao == null) return null
        val r = runCatching {
            Api.json.decodeFromString<RespLeitura>(Api.rpcTexto("registrar_leitura", buildJsonObject {
                put("p_cap", capId); put("p_segundos", segundos); put("p_paginas_vistas", paginasVistas); put("p_terminou", terminou)
            }))
        }.getOrNull() ?: return null
        if (r.ok) {
            estado = EstadoLeitura(r.ativo, r.qtd, r.faltam, r.meta)
            r.saldo?.let { Estado.gemas = it }
            if (r.ganhou > 0) premio = r.ganhou
        }
        return r
    }
}
