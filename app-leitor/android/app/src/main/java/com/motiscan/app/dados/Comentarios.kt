package com.motiscan.app.dados

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Medalha mostrada ao lado do nome de quem comentou. */
@Serializable
data class MedalhaMini(val img: String? = null, val emoji: String? = null, val nome: String = "")

/** Comentário no fim de um capítulo. Nome, nível, medalhas e votos vêm prontos do banco. */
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
    val imagem_url: String? = null,
    val spoiler: Boolean = false,
    val resposta_a: Long? = null,
    @kotlinx.serialization.SerialName("super") val destaque: Boolean = false,
    val super_gemas: Int = 0,
    val curtidas: Int = 0,
    val descurtidas: Int = 0,
    val meu_voto: Int = 0,
    val respostas: Int = 0,
    val nivel: Int = 1,
    val medalhas: List<MedalhaMini> = emptyList(),
    /** muitos 👎 da comunidade: aparece recolhido (toque para ver) */
    val recolhido: Boolean = false,
)

/** Reações do capítulo (uma por pessoa) e a minha. */
@Serializable
data class Reacoes(val curti: Int = 0, val amei: Int = 0, val fogo: Int = 0, val nao: Int = 0, val minha: String? = null) {
    val total: Int get() = curti + amei + fogo + nao
    fun de(tipo: String): Int = when (tipo) { "curti" -> curti; "amei" -> amei; "fogo" -> fogo; else -> nao }
}

object ComentariosRepo {
    const val POR_VEZ = 20

    /** ordem: recentes | principais | antigos | respondidos. pai = id do comentário para listar as respostas. */
    suspend fun listar(capId: Long, ordem: String = "recentes", de: Int = 0, pai: Long? = null): List<Comentario> {
        val txt = Api.rpcTexto("comentarios_lista", buildJsonObject {
            put("p_cap", capId); put("p_ordem", ordem); put("p_de", de); put("p_qtd", POR_VEZ)
            if (pai != null) put("p_pai", pai)
        })
        return Api.json.decodeFromString<List<Comentario>>(txt)
    }

    suspend fun contar(capId: Long): Long = Api.contar("comentarios", "capitulo_id" to "eq.$capId")

    suspend fun enviar(capId: Long, texto: String, imagem: String? = null, spoiler: Boolean = false, respostaA: Long? = null) {
        Api.inserir("comentarios", buildJsonObject {
            put("capitulo_id", capId); put("texto", texto.trim()); put("spoiler", spoiler)
            if (imagem != null) put("imagem_url", imagem)
            if (respostaA != null) put("resposta_a", respostaA)
            Estado.perfilAtual?.let { put("perfil_id", it.id) }
        })
    }

    /** Super chat: comentário em destaque, pago com gemas (o banco confere o saldo). */
    suspend fun enviarSuper(capId: Long, texto: String, imagem: String? = null, spoiler: Boolean = false) {
        Api.rpcTexto("comentar_super", buildJsonObject {
            put("p_cap", capId); put("p_texto", texto.trim()); put("p_spoiler", spoiler)
            Estado.perfilAtual?.let { put("p_perfil", it.id) }
            if (imagem != null) put("p_imagem", imagem)
        })
    }

    suspend fun apagar(id: Long) = Api.apagar("comentarios", "id" to "eq.$id")

    /** valor 1 = 👍, -1 = 👎, 0 = tira o voto */
    suspend fun votar(id: Long, valor: Int) {
        if (valor == 0) Api.apagar("comentario_votos", "comentario_id" to "eq.$id", "user_id" to "eq.${Api.sessao?.user_id}")
        else Api.inserir("comentario_votos", buildJsonObject { put("comentario_id", id); put("valor", valor) }, conflito = "comentario_id,user_id")
    }

    suspend fun reacoes(capId: Long): Reacoes =
        Api.json.decodeFromString(Api.rpcTexto("reacoes_capitulo", buildJsonObject { put("p_cap", capId) }))

    /** tipo null = tira a reação */
    suspend fun reagir(capId: Long, tipo: String?) {
        if (tipo == null) Api.apagar("capitulo_reacoes", "capitulo_id" to "eq.$capId", "user_id" to "eq.${Api.sessao?.user_id}")
        else Api.inserir("capitulo_reacoes", buildJsonObject { put("capitulo_id", capId); put("tipo", tipo) }, conflito = "capitulo_id,user_id")
    }

    /** Envia a foto do comentário (já reduzida) para a pasta da pessoa. */
    suspend fun enviarImagem(bytes: ByteArray): String {
        val uid = Api.sessao?.user_id ?: throw IllegalStateException("Entre na sua conta")
        return Api.enviarArquivo("comentarios/$uid/${System.currentTimeMillis()}.jpg", bytes, "image/jpeg")
    }
}
