package com.motiscan.app.dados

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ===================== Modelos (iguais às tabelas do Supabase) =====================

@Serializable
data class Contagem(val count: Long = 0)

@Serializable
data class Obra(
    val id: Long,
    val titulo: String = "",
    val titulo_original: String? = null,
    val capa_url: String? = null,
    val banner_url: String? = null,
    val tipo: String = "manhwa",
    val publico: String = "shoujo",
    val status: String = "em_andamento",
    val classificacao: String = "livre",
    val categoria_ids: List<Long> = emptyList(),
    val descricao: String? = null,
    val autor: String? = null,
    val artista: String? = null,
    val visualizacoes: Long = 0,
    val ultimo_cap_em: String? = null,
    val ultimo_cap_num: Double? = null,
    val destaque: Boolean = false,
    val nota: Int? = null,
    val capitulos: List<Contagem> = emptyList(),
) {
    val totalCaps: Long get() = capitulos.firstOrNull()?.count ?: 0L
    /** Se a obra entra na aba [k] (manhwa/manga/manhua mostram só shoujo; "yaoi" mostra as yaoi). */
    fun combina(k: String): Boolean = if (k == "yaoi") publico == "yaoi" else tipo == k && publico != "yaoi"
}

@Serializable
data class Capitulo(
    val id: Long,
    val numero: Double = 0.0,
    val titulo: String? = null,
    val created_at: String? = null,
    val miniatura: String? = null,
    val paginas: List<String> = emptyList(),
    val obra_id: Long = 0,
    /** preço em gemas (0 = grátis) */
    val preco: Int = 0,
    /** quantas páginas tem (para o tempo estimado de leitura) */
    val qtd_paginas: Int = 0,
    /** capa escolhida pelo algoritmo (melhor pedaço do capítulo) */
    val capitulo_miniaturas: MiniCap? = null,
)

/** Medalha criada no painel (imagem PNG da equipe). "atual" = progresso da pessoa; "ganha_em" = quando ganhou. */
@Serializable
data class Medalha(
    val id: Long,
    val nome: String = "",
    val descricao: String = "",
    val imagem_url: String? = null,
    val emoji: String? = null,
    val meta: Int = 1,
    val atual: Int = 0,
    val mes: String? = null,
    val ganha_em: String? = null,
) {
    val ganha: Boolean get() = ganha_em != null
    val fracao: Float get() = (atual.toFloat() / meta.coerceAtLeast(1)).coerceIn(0f, 1f)
}

@Serializable
data class RespMedalhas(val limite: Int = 0, val ganhas_mes: Int = 0, val mes: String = "", val medalhas: List<Medalha> = emptyList(), val erro: String? = null)

/** Miniatura do capítulo: qual página e onde recortar (0 = topo, 1 = fim da página). */
@Serializable
data class MiniCap(val url: String, val y: Float, val fx: Float = 0.5f, val fy: Float = 0.5f, val zoom: Float = 1f, val mini_url: String? = null)

@Serializable
data class Carteira(val gemas: Int = 0)

/** Slide da vitrine escolhido no painel. */
@Serializable
data class Slide(
    val id: Long = 0,
    val obra_id: Long = 0,
    val titulo_png: String? = null,
    val imagem_url: String? = null,
    val subtitulo: String? = null,
    val selos: List<String> = emptyList(),
    val obras: Obra? = null,
)

/** O que a vitrine mostra: a obra e, se houver, o título em PNG, a imagem, a frase e os selos do painel. */
data class ItemVitrine(
    val obra: Obra,
    val tituloPng: String? = null,
    val imagem: String? = null,
    val subtitulo: String? = null,
    val selos: List<String> = emptyList(),
)

@Serializable
data class EstadoCheckin(
    val ativo: Boolean = true,
    val pode: Boolean = false,
    val feitos: Int = 0,
    val sequencia: Int = 0,
    val premios: List<Int> = listOf(50, 100, 150, 200, 250, 300, 500),
    val ultimo_em: String? = null,
    val proximo_em: String? = null,
    val agora: String? = null,
)

@Serializable
data class RespostaCheckin(val dia: Int = 0, val ganho: Int = 0, val estado: EstadoCheckin = EstadoCheckin(), val saldo: Int = 0)

@Serializable
data class Desbloqueio(val capitulo_id: Long)

@Serializable
data class Pacote(
    val id: Long,
    val nome: String = "",
    val gemas: Int = 0,
    val bonus: Int = 0,
    val preco: String = "",
    val etiqueta: String? = null,
    val destaque: String? = null,
    val link: String? = null,
)

@Serializable
data class Categoria(val id: Long, val nome: String = "")

/** Gênero em destaque na busca: quantas obras tem e uma capa para o cartão. */
data class GeneroDestaque(val cat: Categoria, val qtd: Int, val capa: String?)

@Serializable
data class ObraLeve(val id: Long, val capa_url: String? = null, val categoria_ids: List<Long> = emptyList(), val classificacao: String = "livre")

@Serializable
data class Anuncio(
    val id: Long,
    val titulo: String = "",
    val link: String? = null,
    val imagem_url: String? = null,
    val posicao: String = "topo",
)

@Serializable
data class Config(val chave: String, val valor: String? = null)

@Serializable
data class Perfil(val nome: String? = null, val cargo: String? = null)

@Serializable
data class Leitura(
    val obra_id: Long,
    val capitulo_id: Long? = null,
    val numero: Double? = null,
    val progresso: Float = 0f,
    val lidos: List<Double> = emptyList(),
    val atualizado_em: String? = null,
)

@Serializable
data class Favorito(val obra_id: Long, val alertas: Boolean = true, val created_at: String? = null)

/** Perfil de leitura da conta (como nos apps de streaming): cada um tem a própria lista e os próprios favoritos. */
@Serializable
data class PerfilLeitor(
    val id: String,
    val nome: String = "",
    val avatar_id: Long? = null,
    val avatar_url: String? = null,
    val cor: String? = null,
    val principal: Boolean = false,
    val ordem: Int = 0,
    val salvas: Int = 0,
    val lendo: Int = 0,
)

/** Uma recomendação do banco: a obra e o porquê ("Porque você leu X"). */
@Serializable
data class Recomendacao(val id: Long, val motivo: String = "", val tipo: String = "", val emoji: String = "📖", val gancho: String? = null)

/** Uma obra nos círculos do Início: as que a pessoa acompanha (com pontinho quando tem capítulo novo) e as sugestões do dia. */
@Serializable
data class HistoriaObra(val id: Long, val titulo: String = "", val capa: String? = null, val novo: Boolean = false, val sugestao: Boolean = false)

/** Faixa do dia no Início ("Capítulo 12 de X já saiu!" ou o gancho da melhor sugestão). */
@Serializable
data class AvisoDia(val obra_id: Long, val capa: String? = null, val texto: String = "", val tipo: String = "")

@Serializable
data class InicioParaVoce(val historias: List<HistoriaObra> = emptyList(), val aviso: AvisoDia? = null, val tem_gostos: Boolean = true)

/** Um gênero da tela "Do que você gosta?": escolha 1 = amo, -1 = não curto, 0 = tanto faz. */
@Serializable
data class GostoOpcao(val id: Long, val nome: String = "", val n: Int = 0, val escolha: Int = 0)

/** Notificação já pronta, montada no banco (título com emoji, frase-gancho, capa). */
@Serializable
data class NotifPronta(
    val obra_id: Long, val tipo: String = "", val titulo: String = "MotiScan", val texto: String = "",
    val subtexto: String? = null, val capa: String? = null, val adulto: Boolean = false, val emoji: String = "📖",
)

/** Foto de perfil enviada pela equipe no painel, agrupada por coleção. */
@Serializable
data class Avatar(val id: Long, val url: String, val colecao: String = "MotiScan", val ordem: Int = 0)

@Serializable
data class Avaliacao(val valor: Int = 0)

/** Faixa colorida de anúncio/aviso que aparece no meio das listas. */
data class Promo(val titulo: String, val sub: String? = null, val imagem: String? = null, val link: String? = null, val anuncio: Long? = null)

// ===================== Preferências do aparelho =====================

object Prefs {
    private lateinit var p: SharedPreferences

    fun iniciar(ctx: Context) {
        if (!::p.isInitialized) p = ctx.applicationContext.getSharedPreferences("moti_app", Context.MODE_PRIVATE)
    }

    var explorou: Boolean
        get() = p.getBoolean("explorou", false)
        set(v) { p.edit().putBoolean("explorou", v).apply() }
    var sinoPerguntado: Boolean
        get() = p.getBoolean("sino_perguntado", false)
        set(v) { p.edit().putBoolean("sino_perguntado", v).apply() }
    var alertas: Boolean
        get() = p.getBoolean("alertas", true)
        set(v) { p.edit().putBoolean("alertas", v).apply() }
    var tipo: String
        get() = p.getString("tipo", "manhwa") ?: "manhwa"
        set(v) { p.edit().putString("tipo", v).apply() }
    var vistoAlertas: Long
        get() = p.getLong("visto_alertas", 0L)
        set(v) { p.edit().putLong("visto_alertas", v).apply() }
    var ultimaChecagem: Long
        get() = p.getLong("ultima_checagem", 0L)
        set(v) { p.edit().putLong("ultima_checagem", v).apply() }

    /** Limpa as imagens guardadas e os arquivos temporários quando o app é fechado. */
    var limparAoFechar: Boolean
        get() = ::p.isInitialized && p.getBoolean("limpar_ao_fechar", true)
        set(v) { p.edit().putBoolean("limpar_ao_fechar", v).apply() }
    /** O app estava aberto e não limpou ao fechar (fechado à força): limpa na próxima abertura. */
    var sessaoAberta: Boolean
        get() = ::p.isInitialized && p.getBoolean("sessao_aberta", false)
        set(v) { p.edit().putBoolean("sessao_aberta", v).commit() }
    /** Sugestões por notificação (obra parada com capítulo novo, recomendação, em alta). */
    var sugestoes: Boolean
        get() = ::p.isInitialized && p.getBoolean("sugestoes", true)
        set(v) { p.edit().putBoolean("sugestoes", v).apply() }
    /** Identificador anônimo do aparelho (limite de anúncios por dia e números de visualização). */
    val aparelho: String
        get() = p.getString("aparelho", null) ?: java.util.UUID.randomUUID().toString().also { p.edit().putString("aparelho", it).apply() }
    /** Esconde as obras +18 de todas as listas (Mais › Mostrar obras +18). */
    var ocultar18: Boolean
        get() = ::p.isInitialized && p.getBoolean("ocultar18", false)
        set(v) { p.edit().putBoolean("ocultar18", v).apply() }
    /** Confirmou na primeira abertura que é maior de idade (o app é só para maiores). */
    var maiorIdade: Boolean
        get() = ::p.isInitialized && p.getBoolean("maior_idade", false)
        set(v) { p.edit().putBoolean("maior_idade", v).putBoolean("confirmou18", v).apply() }
    /** A pessoa já confirmou que tem 18 anos ou mais. */
    var confirmou18: Boolean
        get() = p.getBoolean("confirmou18", false)
        set(v) { p.edit().putBoolean("confirmou18", v).apply() }
    var buscasRecentes: List<String>
        get() = p.getString("buscas_recentes", null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
        set(v) { p.edit().putString("buscas_recentes", v.joinToString("\n")).apply() }
    /** Tempo no leitor, por perfil (para "Minhas conquistas"). */
    fun segundosLidos(perfil: String?): Long = p.getLong("seg_lidos_${perfil ?: "visitante"}", 0L)
    fun somarLeitura(perfil: String?, seg: Long) {
        val k = "seg_lidos_${perfil ?: "visitante"}"
        p.edit().putLong(k, p.getLong(k, 0L) + seg).apply()
    }

    fun texto(k: String): String? = p.getString(k, null)
    fun texto(k: String, v: String?) {
        val ed = p.edit()
        if (v == null) ed.remove(k) else ed.putString(k, v)
        ed.apply()
    }
}

// ===================== Utilidades =====================

val TIPOS = listOf("manhwa" to "Manhwa", "manga" to "Mangá", "manhua" to "Manhua", "yaoi" to "Yaoi")
val NOME_TIPO = mapOf("manhwa" to "Manhwa", "manga" to "Mangá", "manhua" to "Manhua", "webtoon" to "Webtoon", "novel" to "Novel", "yaoi" to "Yaoi")

/** Filtro do banco para cada aba: as abas de formato mostram só shoujo; a aba Yaoi mostra as obras yaoi (BL). */
fun filtroTipo(tipo: String): Array<Pair<String, String>> =
    if (tipo == "yaoi") arrayOf("publico" to "eq.yaoi") else arrayOf("tipo" to "eq.$tipo", "publico" to "neq.yaoi")
const val POR_PAG = 24
const val LINK_WEB = "https://sakueaffsakura-sys.github.io/MotiScan-Painel/app-leitor/www/#obra/"

private val ptBR: Locale = Locale.forLanguageTag("pt-BR")

fun instante(iso: String?): Instant? =
    iso?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() ?: runCatching { Instant.parse(it) }.getOrNull() }

fun recente(iso: String?, dias: Long = 3): Boolean {
    val t = instante(iso) ?: return false
    return Duration.between(t, Instant.now()).toDays() < dias
}

fun atras(iso: String?): String {
    val t = instante(iso) ?: return ""
    val min = Duration.between(t, Instant.now()).toMinutes()
    return when {
        min < 60 -> "há ${maxOf(1, min)} min"
        min < 1440 -> "há ${min / 60} h"
        min < 43200 -> { val d = min / 1440; "há $d dia${if (d > 1) "s" else ""}" }
        else -> dataCurta(iso)
    }
}

private val formatoData = DateTimeFormatter.ofPattern("dd MMM yyyy", ptBR)
fun dataCurta(iso: String?): String {
    val t = instante(iso) ?: return ""
    return formatoData.format(t.atZone(ZoneId.systemDefault())).replace(".", "")
}

fun num(n: Double?): String {
    if (n == null) return ""
    return if (n % 1.0 == 0.0) n.toLong().toString() else String.format(ptBR, "%.1f", n)
}

fun compacto(n: Long): String = when {
    n >= 1_000_000 -> String.format(ptBR, "%.1f mi", n / 1_000_000.0).replace(",0 ", " ")
    n >= 1_000 -> String.format(ptBR, "%.1f mil", n / 1_000.0).replace(",0 ", " ")
    else -> n.toString()
}

fun msgErro(e: Throwable): String = when (e) {
    is ErroApi -> when {
        e.message?.contains("invalid", true) == true && e.message?.contains("credential", true) == true -> "E-mail ou senha incorretos."
        e.message?.contains("already", true) == true -> "Este e-mail já tem conta."
        e.message?.contains("confirm", true) == true -> "Confirme seu e-mail antes de entrar."
        else -> e.message ?: "Erro"
    }
    is IOException -> "Sem conexão com a internet."
    else -> e.message ?: "Algo deu errado."
}
