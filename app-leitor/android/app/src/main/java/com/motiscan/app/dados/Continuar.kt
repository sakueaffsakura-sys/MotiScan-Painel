package com.motiscan.app.dados

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * "Continuar de onde parei": guarda no aparelho em que página de qual capítulo a pessoa parou
 * em cada obra. Funciona sem login e sem internet. Com login, o progresso também vai para o banco
 * (tabela leituras), para aparecer em outros aparelhos.
 */
@Serializable
data class ItemContinuar(
    val obra_id: Long,
    val obra_titulo: String = "",
    val capa: String? = null,
    val cap_id: Long,
    val numero: Double = 0.0,
    val titulo_cap: String? = null,
    /** página (item da lista) onde parou e quanto já tinha rolado dentro dela */
    val pagina: Int = 0,
    val desloc: Int = 0,
    val total: Int = 0,
    val em: Long = 0,
    /** quanto da página já tinha passado (0..1). Mais confiável que o deslocamento em pixels,
     *  porque a página ainda carregando tem outra altura. -1 = marca antiga (só pixels). */
    val frac: Float = -1f,
) {
    /** 0..1 do capítulo já lido */
    val fracao: Float get() = if (total <= 1) 0f else ((pagina + 1).toFloat() / total).coerceIn(0f, 1f)
}

object Continuar {
    private const val BASE = "continuar_v1"
    private const val MAX = 30
    // cada perfil tem o seu "continuar lendo" (o principal herda o que já estava salvo antes dos perfis)
    private var CHAVE = BASE

    fun usarPerfil(id: String?, principal: Boolean) {
        val nova = if (id == null) BASE else "${BASE}_$id"
        if (id != null && principal && Prefs.texto(nova) == null) Prefs.texto(BASE)?.let { Prefs.texto(nova, it) }
        if (nova == CHAVE && carregado) return
        CHAVE = nova; carregado = false; itens.clear(); carregar()
    }

    /** Mais recente primeiro. Uma entrada por obra. */
    val itens = mutableStateListOf<ItemContinuar>()
    private var carregado = false

    /**
     * Obras tiradas do "Continuar lendo" (o ✕ do card): obra → quando foi tirada.
     * Antes o ✕ só apagava a marca do aparelho e a leitura da conta trazia o card de volta na hora.
     * O histórico (capítulos lidos) continua; a obra volta sozinha quando a pessoa ler de novo.
     */
    val ocultos = mutableStateMapOf<Long, Long>()
    private fun chaveOcultos() = "${CHAVE}_ocultos"
    fun oculto(obraId: Long, em: Long): Boolean { carregar(); val t = ocultos[obraId] ?: return false; return em <= t }

    fun carregar() {
        if (carregado) return
        carregado = true
        ocultos.clear()
        Prefs.texto(chaveOcultos())?.split(',')?.forEach { par ->
            val (o, t) = par.split(':').let { (it.getOrNull(0)?.toLongOrNull() ?: return@forEach) to (it.getOrNull(1)?.toLongOrNull() ?: return@forEach) }
            ocultos[o] = t
        }
        val txt = Prefs.texto(CHAVE) ?: return
        runCatching { Api.json.decodeFromString<List<ItemContinuar>>(txt) }.getOrNull()?.let { itens.clear(); itens.addAll(it.sortedByDescending { i -> i.em }) }
    }

    /** Onde parou neste capítulo (null se nunca abriu ou se já terminou e passou para o próximo). */
    fun marca(capId: Long): ItemContinuar? { carregar(); return itens.firstOrNull { it.cap_id == capId } }

    fun daObra(obraId: Long): ItemContinuar? { carregar(); return itens.firstOrNull { it.obra_id == obraId } }

    fun marcar(item: ItemContinuar) {
        carregar()
        if (ocultos.remove(item.obra_id) != null) salvarOcultos()
        val i = itens.indexOfFirst { it.obra_id == item.obra_id }
        if (i == 0) itens[0] = item else {
            if (i > 0) itens.removeAt(i)
            itens.add(0, item)
            while (itens.size > MAX) itens.removeAt(itens.lastIndex)
        }
        salvar()
    }

    fun remover(obraId: Long) {
        carregar()
        if (itens.removeAll { it.obra_id == obraId }) salvar()
        ocultos[obraId] = System.currentTimeMillis()
        salvarOcultos()
    }

    private fun salvarOcultos() {
        Prefs.texto(chaveOcultos(), ocultos.entries.toList().takeLast(200).joinToString(",") { "${it.key}:${it.value}" }.ifEmpty { null })
    }

    private fun salvar() {
        runCatching { Prefs.texto(CHAVE, Api.json.encodeToString(kotlinx.serialization.builtins.ListSerializer(ItemContinuar.serializer()), itens.toList())) }
    }
}
