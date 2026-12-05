package com.motiscan.app.dados

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Comentário no fim de um capítulo. O nome e o selo de equipe são preenchidos pelo banco. */
@Serializable
data class Comentario(
    val id: Long,
    val capitulo_id: Long = 0,
    val user_id: String = "",
    val autor_nome: String? = null,
    val autor_equipe: Boolean = false,
    val autor_avatar: String? = null,
    val texto: String = "",
    val created_at: String? = null,
)

object ComentariosRepo {
    const val POR_VEZ = 20
    private const val CAMPOS = "id,capitulo_id,user_id,autor_nome,autor_equipe,autor_avatar,texto,created_at"

    suspend fun listar(capId: Long, de: Int = 0): List<Comentario> =
        Api.lista<Comentario>(
            "comentarios", "select" to CAMPOS, "capitulo_id" to "eq.$capId",
            "order" to "created_at.desc", "offset" to de.toString(), "limit" to POR_VEZ.toString(),
        )

    suspend fun contar(capId: Long): Long = Api.contar("comentarios", "capitulo_id" to "eq.$capId")

    suspend fun enviar(capId: Long, texto: String): Comentario {
        val txt = Api.inserir("comentarios", buildJsonObject { put("capitulo_id", capId); put("texto", texto.trim()); Estado.perfilAtual?.let { put("perfil_id", it.id) } }, retornar = true)
        return Api.json.decodeFromString<List<Comentario>>(txt).first()
    }

    suspend fun apagar(id: Long) = Api.apagar("comentarios", "id" to "eq.$id")
}
