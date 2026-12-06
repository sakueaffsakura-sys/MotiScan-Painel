package com.motiscan.app.dados

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import kotlin.random.Random

const val CAMPOS = "id,titulo,titulo_original,capa_url,banner_url,tipo,publico,status,classificacao,categoria_ids,descricao,autor,artista,visualizacoes,ultimo_cap_em,ultimo_cap_num,destaque,nota,capitulos(count)"

/** Consultas ao banco. */
object Repo {
    private val vistasSessao = mutableSetOf<Long>()

    suspend fun obras(vararg f: Pair<String, String>, ordem: String, de: Int = 0, qtd: Int = POR_PAG): List<Obra> =
        Api.lista<Obra>("obras", "select" to CAMPOS, *f, "order" to ordem, "offset" to de.toString(), "limit" to qtd.toString())

    suspend fun destaques(tipo: String?): List<Obra> {
        val f: Array<Pair<String, String>> = if (tipo != null) filtroTipo(tipo) else emptyArray()
        return obras(*f, ordem = "destaque.desc,visualizacoes.desc", qtd = 10)
    }

    /**
     * Vitrine (slide): as obras que a equipe escolheu no painel, na ordem definida lá.
     * Sem slides para o tipo, usa as obras em destaque.
     */
    suspend fun vitrine(tipo: String?): List<ItemVitrine> {
        val slides = runCatching {
            Api.lista<Slide>("vitrine", "select" to "id,obra_id,titulo_png,imagem_url,subtitulo,selos,obras($CAMPOS)", "ativo" to "eq.true", "order" to "ordem.asc,id.asc")
        }.getOrDefault(emptyList())
            .filter { it.obras != null && (tipo == null || it.obras.combina(tipo)) }
            .map { ItemVitrine(it.obras!!, it.titulo_png?.takeIf { t -> t.isNotBlank() }, it.imagem_url?.takeIf { t -> t.isNotBlank() }, it.subtitulo?.takeIf { t -> t.isNotBlank() }, it.selos.filter { s -> s.isNotBlank() }) }
        return slides.ifEmpty { destaques(tipo).map { ItemVitrine(it) } }
    }

    suspend fun obra(id: Long): Obra? = Api.lista<Obra>("obras", "select" to CAMPOS, "id" to "eq.$id").firstOrNull()

    suspend fun capitulos(obraId: Long): List<Capitulo> =
        Api.lista<Capitulo>("capitulos", "select" to "id,numero,titulo,created_at,miniatura,obra_id,preco,qtd_paginas,capitulo_miniaturas(url,y,fx,fy,zoom,mini_url)", "obra_id" to "eq.$obraId", "order" to "numero.asc")

    /** Capítulo com as páginas. As páginas vêm da função do banco, que barra capítulo pago não desbloqueado ("BLOQUEADO"). */
    suspend fun capituloMeta(id: Long): Capitulo? =
        Api.lista<Capitulo>("capitulos", "select" to "id,numero,titulo,obra_id,created_at,miniatura,preco", "id" to "eq.$id").firstOrNull()

    // últimos capítulos abertos/pré-carregados ficam na memória: abrir o próximo é instantâneo
    /** Esquece capítulos guardados na memória (usado pela limpeza ao fechar). */
    fun limparMemoria() { synchronized(cacheCaps) { cacheCaps.clear() } }

    private val cacheCaps = object : LinkedHashMap<Long, Capitulo>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Capitulo>?) = size > 6
    }

    suspend fun capitulo(id: Long): Capitulo? {
        synchronized(cacheCaps) { cacheCaps[id] }?.let { return it }
        val c = capituloMeta(id) ?: return null
        val txt = Api.rpcTexto("capitulo_paginas", buildJsonObject { put("p_cap", id) })
        val paginas = runCatching { Api.json.decodeFromString<List<String>?>(txt) }.getOrNull() ?: emptyList()
        val pronto = c.copy(paginas = paginas)
        if (paginas.isNotEmpty()) synchronized(cacheCaps) { cacheCaps[id] = pronto }
        return pronto
    }

    suspend fun estadoCheckin(): EstadoCheckin =
        Api.json.decodeFromString(Api.rpcTexto("estado_checkin", buildJsonObject { }))
    suspend fun fazerCheckin(): RespostaCheckin =
        Api.json.decodeFromString(Api.rpcTexto("fazer_checkin", buildJsonObject { }))

    /** Obras dos capítulos informados (para a aba Desbloqueadas). */
    suspend fun obrasDosCapitulos(caps: List<Long>): List<Long> =
        if (caps.isEmpty()) emptyList()
        else Api.lista<Capitulo>("capitulos", "select" to "id,obra_id", "id" to "in.(${caps.take(300).joinToString(",")})").map { it.obra_id }.distinct()

    // Sempre filtrar pela própria conta: para admin o banco devolve as carteiras de TODO mundo,
    // e o app pegava a primeira da lista (era por isso que o saldo aparecia errado, ex.: 5 em vez de 10.009).
    private fun minhaConta(): Pair<String, String> = "user_id" to "eq.${Api.sessao?.user_id}"
    suspend fun gemas(): Int = Api.lista<Carteira>("carteiras", "select" to "gemas", minhaConta()).firstOrNull()?.gemas ?: 0
    suspend fun desbloqueados(): List<Long> = Api.lista<Desbloqueio>("desbloqueios", "select" to "capitulo_id", minhaConta()).map { it.capitulo_id }
    suspend fun pacotes(): List<Pacote> =
        Api.lista<Pacote>("pacotes_gemas", "select" to "id,nome,gemas,bonus,preco,etiqueta,destaque,link", "ativo" to "eq.true", "order" to "ordem.asc,gemas.asc")

    /** Gasta gemas e libera os capítulos. Devolve o saldo novo. */
    suspend fun desbloquear(ids: List<Long>): Int {
        val txt = Api.rpcTexto("desbloquear", buildJsonObject { putJsonArray("p_caps") { ids.forEach { add(it) } } })
        return txt.trim().toIntOrNull() ?: 0
    }

    /** "Você também pode gostar": mesmo público e gêneros em comum, as mais parecidas primeiro. */
    suspend fun parecidas(o: Obra, qtd: Int = 12): List<Obra> {
        // vizinhos pré-calculados no servidor (leitoras em comum + gêneros + mesmo autor); se falhar, o jeito antigo
        runCatching {
            val ids = Api.json.decodeFromString<List<Long>>(Api.rpcTexto("parecidas", buildJsonObject { put("p_obra", o.id); put("p_qtd", qtd) }))
            if (ids.isNotEmpty()) return naOrdem(ids)
        }
        val f = mutableListOf("id" to "neq.${o.id}", "publico" to "eq.${o.publico}")
        if (o.categoria_ids.isNotEmpty()) f += "categoria_ids" to "ov.{${o.categoria_ids.joinToString(",")}}"
        return obras(*f.toTypedArray(), ordem = "visualizacoes.desc", qtd = 40)
            .sortedByDescending { x -> x.categoria_ids.count { it in o.categoria_ids } * 100_000L + minOf(x.visualizacoes, 99_999L) }
            .take(qtd)
    }

    suspend fun obrasPorIds(ids: Collection<Long>, tipo: String? = null): List<Obra> {
        if (ids.isEmpty()) return emptyList()
        val f = mutableListOf("id" to "in.(${ids.joinToString(",")})")
        if (tipo != null) f += filtroTipo(tipo)
        return obras(*f.toTypedArray(), ordem = "id.asc", qtd = 500)
    }

    /**
     * Busca inteligente (no banco): ignora acento e maiúscula, acha pedaço do nome, nome original,
     * autor e gênero, e tolera erro de digitação ("imperatris" acha "Imperatriz"). Ordem = mais parecida primeiro.
     */
    suspend fun busca(termo: String): List<Obra> {
        val t = termo.trim()
        if (t.isEmpty()) return emptyList()
        return runCatching {
            Api.rpcLista<Obra>("buscar_obras", buildJsonObject { put("p_termo", t); put("p_qtd", 30) }, "select" to CAMPOS)
        }.getOrElse {
            // banco sem a função (ou fora do ar): busca simples de antes
            val s = t.replace(Regex("[,()*%.:]"), " ").trim()
            obras("or" to "(titulo.ilike.*$s*,titulo_original.ilike.*$s*,autor.ilike.*$s*)", ordem = "visualizacoes.desc", qtd = 30)
        }
    }

    /** Busca as obras pelos ids e devolve na mesma ordem (as funções do banco já mandam ordenado). */
    private suspend fun naOrdem(ids: List<Long>, tipo: String? = null): List<Obra> {
        if (ids.isEmpty()) return emptyList()
        val porId = obrasPorIds(ids, tipo).associateBy { it.id }
        return ids.mapNotNull { porId[it] }.filterNot { Prefs.ocultar18 && it.classificacao == "18" }
    }

    /** "Em alta agora": atividade dos últimos dias (leituras, obras salvas, comentários) com peso maior para o que é recente. */
    suspend fun emAlta(tipo: String? = null, qtd: Int = 12): List<Obra> {
        val publico = when (tipo) { null -> null; "yaoi" -> "yaoi"; else -> "shoujo" }
        val txt = Api.rpcTexto("em_alta", buildJsonObject { put("p_qtd", if (tipo == null) qtd else 40); put("p_publico", publico) })
        val ids = Api.json.decodeFromString<List<Long>>(txt)
        return naOrdem(ids, tipo).take(qtd)
    }

    // ---------- buscas ----------
    suspend fun buscasEmAlta(): List<String> =
        Api.json.decodeFromString(Api.rpcTexto("buscas_em_alta", buildJsonObject { put("p_qtd", 8) }))

    /** Sugestão do "Você quis dizer": uma obra (obraId) ou um gênero (categoriaId). */
    data class SugestaoBusca(val texto: String, val obraId: Long?, val categoriaId: Long?)

    /** "Você quis dizer": título ou gênero parecido com o que foi digitado (tolera erro de digitação e falta de acento). */
    suspend fun sugerirBusca(termo: String): SugestaoBusca? {
        val o = Api.json.parseToJsonElement(Api.rpcTexto("sugerir_busca", buildJsonObject { put("p_termo", termo) }))
        if (o !is kotlinx.serialization.json.JsonObject) return null
        fun campo(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content
        val texto = campo("texto") ?: return null
        return SugestaoBusca(texto, campo("obra_id")?.toLongOrNull(), campo("categoria_id")?.toLongOrNull())
    }

    fun registrarBusca(termo: String, resultados: Int) {
        Estado.rodar { Api.rpc("registrar_busca", buildJsonObject { put("p_termo", termo); put("p_resultados", resultados); put("p_aparelho", Prefs.aparelho) }) }
    }

    /** "Não me interessa": a obra some das recomendações e os gêneros dela pesam menos. */
    suspend fun naoMeInteressa(obraId: Long) {
        val perfil = Estado.perfilAtual ?: return
        Api.inserir("recomendacoes_ocultas", buildJsonObject { put("perfil_id", perfil.id); put("obra_id", obraId) }, conflito = "perfil_id,obra_id")
    }

    /** "Feito para você": recomendações do perfil atual, com o motivo de cada uma. */
    suspend fun recomendados(tipo: String? = null, qtd: Int = 12, excluir: Collection<Long> = emptyList()): List<Pair<Obra, String>> {
        if (Api.sessao == null) return emptyList()
        val publico = when (tipo) { null -> null; "yaoi" -> "yaoi"; else -> "shoujo" }
        val txt = Api.rpcTexto("recomendar", buildJsonObject {
            Estado.perfilAtual?.let { put("p_perfil", it.id) }
            put("p_qtd", if (tipo == null) qtd + excluir.size else 40); put("p_publico", publico)
        })
        val itens = Api.json.decodeFromString<List<Recomendacao>>(txt).filter { it.id !in excluir }
        val motivo = itens.associate { it.id to it.motivo }
        return naOrdem(itens.map { it.id }, tipo).take(qtd).map { it to (motivo[it.id] ?: "") }
    }

    /** Círculos de obras + faixa do dia do Início, do perfil atual. */
    suspend fun inicioParaVoce(tipo: String? = null): InicioParaVoce {
        if (Api.sessao == null) return InicioParaVoce()
        val publico = when (tipo) { null -> null; "yaoi" -> "yaoi"; else -> "shoujo" }
        return Api.json.decodeFromString(Api.rpcTexto("inicio_para_voce", buildJsonObject {
            Estado.perfilAtual?.let { put("p_perfil", it.id) }
            put("p_publico", publico); put("p_sem18", Prefs.ocultar18 || !Prefs.maiorIdade)
        }))
    }

    /** Gêneros para a tela "Do que você gosta?" (com o que o perfil já escolheu). */
    suspend fun gostosOpcoes(): List<GostoOpcao> =
        Api.json.decodeFromString(Api.rpcTexto("gostos_opcoes", buildJsonObject { Estado.perfilAtual?.let { put("p_perfil", it.id) } }))

    suspend fun salvarGostos(escolhas: Map<Long, Int>) {
        val perfil = Estado.perfilAtual ?: return
        Api.rpc("salvar_gostos", buildJsonObject {
            put("p_perfil", perfil.id)
            putJsonArray("p_gostos") {
                escolhas.filterValues { it != 0 }.forEach { (c, p) -> add(buildJsonObject { put("c", c); put("p", p) }) }
            }
        })
    }

    suspend fun topVistas(): List<Obra> = obras(ordem = "visualizacoes.desc", qtd = 10)

    suspend fun capasMural(): List<String> =
        Api.lista<Obra>("obras", "select" to "id,capa_url", "capa_url" to "not.is.null", "order" to "visualizacoes.desc", "limit" to "18").mapNotNull { it.capa_url }

    /** Páginas de alguns capítulos (para o "Continuar lendo" mostrar o ponto onde parou, lido em outro aparelho). */
    suspend fun paginasDosCapitulos(ids: Collection<Long>): Map<Long, List<String>> {
        if (ids.isEmpty()) return emptyMap()
        return Api.lista<Capitulo>("capitulos", "select" to "id,paginas", "id" to "in.(${ids.joinToString(",")})").associate { it.id to it.paginas }
    }

    /** Lista de capas do mural guardada no aparelho: o fundo aparece na hora (as imagens já estão no cache das capas). */
    fun muralGuardado(chave: String): List<String> =
        runCatching { Api.json.decodeFromString<List<String>>(Prefs.texto("mural_$chave") ?: "[]") }.getOrDefault(emptyList())
    fun guardarMural(chave: String, capas: List<String>) { if (capas.isNotEmpty()) Prefs.texto("mural_$chave", Api.json.encodeToString(capas)) }

    /**
     * Anúncios escolhidos pelo algoritmo do banco para esta pessoa (prioridade × cliques × gosto × cansaço,
     * agenda e limite por dia em cada aparelho). Se a função falhar, cai na lista simples de antes.
     */
    suspend fun anuncios(posicoes: List<String>): List<Anuncio> = posicoes.flatMap { pos ->
        runCatching {
            val txt = Api.rpcTexto("anuncios_para", buildJsonObject {
                put("p_posicao", pos); put("p_aparelho", Prefs.aparelho); put("p_qtd", 6)
                Estado.perfilAtual?.let { put("p_perfil", it.id) }
            })
            Api.json.decodeFromString<List<Anuncio>>(txt)
        }.getOrElse {
            Api.lista<Anuncio>("anuncios", "select" to "id,titulo,link,imagem_url,posicao", "posicao" to "eq.$pos", "order" to "created_at.desc", "limit" to "6")
        }
    }

    /** Conta visualização/clique do anúncio (o algoritmo usa para mostrar mais o que funciona). */
    fun registrarAnuncio(id: Long?, tipo: String) {
        if (id == null) return
        Estado.rodar { Api.rpc("registrar_anuncio", buildJsonObject { put("p_id", id); put("p_tipo", tipo); put("p_aparelho", Prefs.aparelho) }) }
    }

    /** Faixas promocionais. Posições do painel: topo = Início, lateral = Destaques, leitor = fim do capítulo. */
    suspend fun promos(posicao: String): List<Promo> {
        val lista = runCatching { anuncios(listOf(posicao)) }.getOrDefault(emptyList())
            .map { Promo(it.titulo, null, it.imagem_url, it.link, it.id) }.toMutableList()
        Estado.config["discord"]?.takeIf { it.isNotBlank() }?.let { lista += Promo("Entre no Discord", "Converse com a equipe e outros leitores", null, it) }
        if (lista.isEmpty()) lista += Promo("Novos capítulos", "Veja o que saiu hoje na MotiScan", null, "#lista/novos")
        return lista
    }

    /** Medalhas do perfil (o banco entrega as que a pessoa alcançou, respeitando o limite por mês). Sem conta: só o catálogo. */
    suspend fun medalhas(): RespMedalhas {
        val perfil = Estado.perfilAtual
        if (Api.sessao == null || perfil == null) {
            return RespMedalhas(medalhas = Api.lista<Medalha>("medalhas", "select" to "id,nome,descricao,imagem_url,emoji,meta,mes", "order" to "ordem.asc,id.asc"))
        }
        val txt = Api.rpcTexto("minhas_medalhas", buildJsonObject { put("p_perfil", perfil.id) })
        return Api.json.decodeFromString<RespMedalhas>(txt)
    }

    /**
     * Gêneros mais usados (para os cartões da busca). Conta as obras de cada gênero; os cartões usam só obras não +18,
     * para não aparecerem tags explícitas em destaque. Também guarda a contagem de todos os gêneros (a lista completa esconde os vazios).
     */
    suspend fun generosPopulares(qtd: Int = 8): List<GeneroDestaque> {
        val obras = Api.lista<ObraLeve>("obras", "select" to "id,capa_url,categoria_ids,classificacao", "order" to "visualizacoes.desc", "limit" to "600")
        val todas = mutableMapOf<Long, Int>()
        obras.forEach { o -> o.categoria_ids.distinct().forEach { todas[it] = (todas[it] ?: 0) + 1 } }
        Estado.contagemGeneros = todas
        val livres = obras.filter { it.classificacao != "18" }
        val contagem = mutableMapOf<Long, Int>()
        livres.forEach { o -> o.categoria_ids.distinct().forEach { contagem[it] = (contagem[it] ?: 0) + 1 } }
        val usadas = mutableSetOf<String>()
        return contagem.entries.sortedByDescending { it.value }
            .mapNotNull { e -> Estado.categorias.firstOrNull { it.id == e.key }?.let { it to e.value } }
            .filterNot { (c, _) -> c.nome.isBlank() || c.nome.equals("teste", true) }
            .take(qtd)
            .map { (c, n) ->
                // capa: a obra mais vista do gênero que ainda não foi usada em outro cartão
                val capa = livres.firstOrNull { c.id in it.categoria_ids && it.capa_url != null && it.capa_url !in usadas }?.capa_url
                capa?.let { usadas += it }
                GeneroDestaque(c, n, capa)
            }
    }

    suspend fun categorias(): List<Categoria> = Api.lista<Categoria>("categorias", "select" to "id,nome", "order" to "nome.asc")
    suspend fun config(): Map<String, String> = Api.lista<Config>("configuracoes", "select" to "chave,valor").associate { it.chave to (it.valor ?: "") }
    suspend fun perfil(uid: String): Perfil? = Api.lista<Perfil>("perfis", "select" to "nome,cargo", "id" to "eq.$uid").firstOrNull()
    // lista e favoritos são do perfil escolhido (sem perfil carregado ainda: o banco usa o principal)
    private fun doPerfil(): Array<Pair<String, String>> = Estado.perfilAtual?.let { arrayOf("perfil_id" to "eq.${it.id}") } ?: emptyArray()
    suspend fun leituras(): List<Leitura> = Api.lista<Leitura>("leituras", "select" to "obra_id,capitulo_id,numero,progresso,lidos,atualizado_em", *doPerfil())
    suspend fun favoritos(): List<Favorito> = Api.lista<Favorito>("favoritos", "select" to "obra_id,alertas,created_at", *doPerfil())

    // ---------- perfis ----------
    suspend fun meusPerfis(): List<PerfilLeitor> = Api.json.decodeFromString(Api.rpcTexto("meus_perfis", buildJsonObject { }))
    suspend fun criarPerfil(nome: String, avatarId: Long?, cor: String?) {
        Api.inserir("perfis_leitor", buildJsonObject { put("nome", nome.trim()); put("avatar_id", avatarId); put("cor", cor) })
    }
    suspend fun editarPerfil(id: String, nome: String, avatarId: Long?, cor: String?) =
        Api.atualizar("perfis_leitor", buildJsonObject { put("nome", nome.trim()); put("avatar_id", avatarId); put("cor", cor) }, "id" to "eq.$id")
    suspend fun apagarPerfil(id: String) = Api.apagar("perfis_leitor", "id" to "eq.$id")
    suspend fun avatares(): List<Avatar> =
        Api.lista<Avatar>("avatares", "select" to "id,url,colecao,ordem", "ativo" to "eq.true", "order" to "colecao.asc,ordem.asc,id.asc", "limit" to "600")
    /** Capas para o mural atrás da tela de perfis (o banco escolhe: populares, novidades, da sua lista e um sorteio do dia). */
    suspend fun muralPerfis(): List<String> =
        Api.json.decodeFromString(Api.rpcTexto("mural_perfis", buildJsonObject { put("p_qtd", 24) }))

    suspend fun meuVoto(obraId: Long): Int = Api.lista<Avaliacao>("avaliacoes", "select" to "valor", "obra_id" to "eq.$obraId", minhaConta()).firstOrNull()?.valor ?: 0
    suspend fun votar(obraId: Long, valor: Int) {
        if (valor == 0) Api.apagar("avaliacoes", "obra_id" to "eq.$obraId")
        else Api.inserir("avaliacoes", buildJsonObject { put("obra_id", obraId); put("valor", valor) }, conflito = "user_id,obra_id")
    }

    suspend fun favoritar(obraId: Long, alertas: Boolean): Favorito {
        val txt = Api.inserir("favoritos", buildJsonObject { put("obra_id", obraId); put("alertas", alertas); Estado.perfilAtual?.let { put("perfil_id", it.id) } }, conflito = "perfil_id,obra_id", retornar = true)
        return Api.json.decodeFromString<List<Favorito>>(txt).first()
    }
    suspend fun desfavoritar(obraId: Long) = Api.apagar("favoritos", "obra_id" to "eq.$obraId", *doPerfil())
    suspend fun mudarAlertas(obraId: Long, alertas: Boolean) = Api.atualizar("favoritos", buildJsonObject { put("alertas", alertas) }, "obra_id" to "eq.$obraId", *doPerfil())
    suspend fun removerLeitura(obraId: Long) = Api.apagar("leituras", "obra_id" to "eq.$obraId", *doPerfil())

    suspend fun salvarLeitura(l: Leitura) {
        val corpo = buildJsonObject {
            put("obra_id", l.obra_id)
            put("capitulo_id", l.capitulo_id)
            put("numero", l.numero)
            put("progresso", l.progresso)
            putJsonArray("lidos") { l.lidos.forEach { add(it) } }
            put("atualizado_em", l.atualizado_em)
            Estado.perfilAtual?.let { put("perfil_id", it.id) }
        }
        Api.inserir("leituras", corpo, conflito = "perfil_id,obra_id")
    }

    suspend fun contarVisualizacao(id: Long) {
        if (!vistasSessao.add(id)) return
        runCatching { Api.rpc("contar_visualizacao", buildJsonObject { put("obra", id) }) }
    }

    suspend fun denunciar(obraId: Long, capId: Long?, motivo: String) =
        Api.rpc("denunciar", buildJsonObject { put("obra", obraId); put("capitulo", capId); put("motivo", motivo) })

    suspend fun sugestoes(cats: List<Long>, excluir: Collection<Long>): List<Obra> {
        if (cats.isEmpty()) return emptyList()
        val f = mutableListOf("categoria_ids" to "ov.{${cats.joinToString(",")}}")
        if (excluir.isNotEmpty()) f += "id" to "not.in.(${excluir.joinToString(",")})"
        return obras(*f.toTypedArray(), ordem = "visualizacoes.desc", qtd = 6)
    }

    suspend fun aleatoria(tipo: String): Long? {
        val n = Api.contar("obras", *filtroTipo(tipo))
        if (n <= 0) return null
        val pos = Random.nextLong(n)
        return Api.lista<Obra>("obras", "select" to "id", *filtroTipo(tipo), "order" to "id.asc", "offset" to pos.toString(), "limit" to "1").firstOrNull()?.id
    }
}

/** Estado do app compartilhado entre as telas. */
object Estado {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    /** roda uma tarefa curta em segundo plano, sem travar a tela (erros são ignorados) */
    fun rodar(bloco: suspend () -> Unit) { escopo.launch { runCatching { bloco() } } }

    var sessao by mutableStateOf<Sessao?>(null)
    var perfil by mutableStateOf<Perfil?>(null)
    var gemas by mutableStateOf(0)
    var checkin by mutableStateOf<EstadoCheckin?>(null)
    var abrirTela by mutableStateOf<String?>(null)
    val desbloqueados = mutableStateMapOf<Long, Boolean>()
    val leituras = mutableStateMapOf<Long, Leitura>()
    val favoritos = mutableStateMapOf<Long, Favorito>()
    var categorias by mutableStateOf<List<Categoria>>(emptyList())
    var config by mutableStateOf<Map<String, String>>(emptyMap())
    var tipo by mutableStateOf("manhwa")
    var novidade by mutableStateOf(false)
    var pedidoLogin by mutableStateOf<Pair<String, String>?>(null)
    var aviso by mutableStateOf<String?>(null)
    var abrirObra by mutableStateOf<Long?>(null)
    // perfis de leitura da conta
    val perfis = mutableStateListOf<PerfilLeitor>()
    var perfilAtual by mutableStateOf<PerfilLeitor?>(null)
    var medalhas by mutableStateOf<RespMedalhas?>(null)
    /** média real de segundos por página (das sessões de leitura); usada no "~N min" de cada capítulo */
    var segundosPorPagina by mutableStateOf(6.0)
    var contagemGeneros by mutableStateOf<Map<Long, Int>>(emptyMap())   // obras por gênero (some o gênero sem obra)
    var versaoFiltro by mutableStateOf(0)            // muda quando liga/desliga as obras +18 (as listas recarregam)
    var escolherPerfil by mutableStateOf(false)      // mostra a tela "Quem vai ler hoje?"
    private var perguntouNestaAbertura = false

    val logado: Boolean get() = sessao != null

    fun iniciar() {
        sessao = Api.sessao
        tipo = Prefs.tipo
        // toda vez que o app abre com a conta conectada, começa em "Quem vai ler hoje?"
        if (sessao != null) { perguntouNestaAbertura = true; escolherPerfil = true }
    }

    suspend fun carregarTudo() = coroutineScope {
        launch { runCatching { categorias = Repo.categorias() } }
        launch { runCatching { config = Repo.config() } }
        launch { runCatching { segundosPorPagina = Api.rpcTexto("segundos_por_pagina", buildJsonObject { }).trim().toDouble() } }
        if (Api.sessao != null) launch { carregarConta() }
    }

    suspend fun carregarConta() {
        val s = Api.sessao ?: return
        sessao = s
        coroutineScope {
            launch { runCatching { perfil = Repo.perfil(s.user_id) } }
            launch { carregarPerfis() }
        }
        carregarBiblioteca()
    }

    /** Lê os perfis da conta e escolhe o que estava em uso neste aparelho. Ao abrir o app (ou entrar na conta) sempre pergunta "quem vai ler". */
    suspend fun carregarPerfis() {
        val uid = Api.sessao?.user_id ?: return
        val lista = runCatching { Repo.meusPerfis() }.getOrNull() ?: return
        perfis.clear(); perfis.addAll(lista)
        val salvo = Prefs.texto("perfil_$uid")
        val escolhido = lista.firstOrNull { it.id == salvo } ?: lista.firstOrNull { it.principal } ?: lista.firstOrNull()
        val mudou = perfilAtual?.id != escolhido?.id
        perfilAtual = escolhido
        if (escolhido != null) { Prefs.texto("perfil_$uid", escolhido.id); if (mudou) Continuar.usarPerfil(escolhido.id, escolhido.principal) }
        if (!perguntouNestaAbertura) { perguntouNestaAbertura = true; escolherPerfil = true }
    }

    /** Troca de perfil: cada um tem a própria lista, favoritos e "continuar lendo". */
    fun trocarPerfil(p: PerfilLeitor) {
        val uid = Api.sessao?.user_id ?: return
        escolherPerfil = false
        if (perfilAtual?.id == p.id) { perfilAtual = p; return }
        perfilAtual = p
        Prefs.texto("perfil_$uid", p.id)
        leituras.clear(); favoritos.clear(); novidade = false
        Continuar.usarPerfil(p.id, p.principal)
        escopo.launch { carregarBiblioteca() }
    }

    /** Atualiza a lista (depois de criar/editar/apagar) mantendo o perfil atual. */
    suspend fun recarregarPerfis() {
        val lista = runCatching { Repo.meusPerfis() }.getOrNull() ?: return
        perfis.clear(); perfis.addAll(lista)
        val atual = lista.firstOrNull { it.id == perfilAtual?.id }
        if (atual != null) perfilAtual = atual else lista.firstOrNull { it.principal }?.let { trocarPerfil(it) }
    }

    suspend fun carregarBiblioteca() {
        if (Api.sessao == null) return
        // leituras, favoritos, gemas e check-in ao mesmo tempo (antes era um depois do outro)
        coroutineScope {
            launch {
                runCatching {
                    val l = async { Repo.leituras() }
                    val f = async { Repo.favoritos() }
                    val (ll, ff) = l.await() to f.await()
                    leituras.clear(); ll.forEach { leituras[it.obra_id] = it }
                    favoritos.clear(); ff.forEach { favoritos[it.obra_id] = it }
                }
            }
            launch { atualizarGemas() }
            launch { atualizarCheckin() }
        }
        if (Api.sessao == null) sessao = null
        verificarNovidade()
    }

    suspend fun verificarNovidade() {
        val ids = favoritos.filterValues { it.alertas }.keys
        if (ids.isEmpty() || !Prefs.alertas) { novidade = false; return }
        val desde = Prefs.vistoAlertas.takeIf { it > 0 } ?: (System.currentTimeMillis() - 86_400_000L)
        novidade = runCatching {
            Api.contar("obras", "id" to "in.(${ids.joinToString(",")})", "ultimo_cap_em" to "gt.${Instant.ofEpochMilli(desde)}") > 0
        }.getOrDefault(false)
    }

    fun sair() {
        Api.sair(); sessao = null; perfil = null; leituras.clear(); favoritos.clear(); novidade = false
        perfis.clear(); perfilAtual = null; escolherPerfil = false; perguntouNestaAbertura = false
        Continuar.usarPerfil(null, true)
        gemas = 0; desbloqueados.clear(); checkin = null
    }

    /** Lê o check-in e guarda quando o próximo libera (para a notificação). */
    suspend fun atualizarCheckin() {
        if (Api.sessao == null) {
            // visitante: só para mostrar as recompensas (coletar pede login)
            checkin = runCatching { Repo.estadoCheckin() }.getOrNull()
            return
        }
        runCatching {
            val e = Repo.estadoCheckin()
            checkin = e
            Prefs.texto("checkin_proximo", if (e.pode) "agora" else e.proximo_em)
        }
    }

    suspend fun atualizarGemas() {
        if (Api.sessao == null) return
        coroutineScope {
            launch { runCatching { gemas = Repo.gemas() } }
            launch { runCatching { val d = Repo.desbloqueados(); desbloqueados.clear(); d.forEach { desbloqueados[it] = true } } }
        }
    }

    /** Equipe lê tudo; capítulo baixado também abre. */
    fun bloqueado(c: Capitulo): Boolean {
        if (c.preco <= 0 || desbloqueados.containsKey(c.id) || Downloads.itens.containsKey(c.id)) return false
        val cargo = perfil?.cargo ?: ""
        return cargo != "admin" && cargo != "moderador"
    }

    fun pedirLogin(modo: String = "entrar", msg: String = "") { pedidoLogin = modo to msg }
    fun avisar(texto: String) { aviso = texto }
    fun exigirLogin(msg: String): Boolean { if (logado) return true; pedirLogin("entrar", msg); return false }
    fun nomeCat(id: Long): String? = categorias.firstOrNull { it.id == id }?.nome
    fun naoLidos(o: Obra): Long { val l = leituras[o.id] ?: return 0; return (o.totalCaps - l.lidos.size).coerceAtLeast(0) }

    fun salvarLeitura(c: Capitulo, terminou: Boolean, progresso: Float = if (terminou) 1f else 0f) {
        if (!logado) return
        val atual = leituras[c.obra_id]
        val lidos = (atual?.lidos ?: emptyList()).toMutableSet().apply { if (terminou) add(c.numero) }.sorted()
        val nova = Leitura(c.obra_id, c.id, c.numero, if (terminou) 1f else progresso.coerceIn(0f, 1f), lidos, Instant.now().toString())
        leituras[c.obra_id] = nova
        escopo.launch { runCatching { Repo.salvarLeitura(nova) } }
    }

    fun lancar(bloco: suspend CoroutineScope.() -> Unit) { escopo.launch { bloco() } }
}

/** Capítulo salvo no aparelho para ler sem internet. */
@Serializable
data class Baixado(
    val obra_id: Long,
    val obra_titulo: String,
    val capa: String? = null,
    val tipo: String = "manhwa",
    val cap_id: Long,
    val numero: Double,
    val titulo: String? = null,
    val arquivos: List<String> = emptyList(),
    val em: Long = 0,
)

object Downloads {
    val itens = mutableStateMapOf<Long, Baixado>()          // chave: id do capítulo
    val progresso = mutableStateMapOf<Long, String>()       // "3/12", "Erro"
    private lateinit var pasta: File
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun iniciar(ctx: Context) {
        if (::pasta.isInitialized) return
        pasta = File(ctx.filesDir, "offline").apply { mkdirs() }
        Prefs.texto("downloads")?.let { txt ->
            runCatching { Api.json.decodeFromString<Map<Long, Baixado>>(txt) }.getOrNull()?.let { itens.putAll(it) }
        }
    }

    private fun salvar() = Prefs.texto("downloads", Api.json.encodeToString(itens.toMap()))

    fun baixar(obra: Obra, caps: List<Capitulo>, aoTerminar: (Int) -> Unit) {
        escopo.launch {
            var ok = 0
            for (c in caps) {
                if (itens.containsKey(c.id)) continue
                try {
                    val cap = Repo.capitulo(c.id) ?: continue
                    if (cap.paginas.isEmpty()) continue
                    val dir = File(pasta, "o${obra.id}-c${c.id}").apply { mkdirs() }
                    val arquivos = mutableListOf<String>()
                    cap.paginas.forEachIndexed { n, url ->
                        withContext(Dispatchers.Main) { progresso[c.id] = "${n + 1}/${cap.paginas.size}" }
                        val ext = url.substringBefore('?').substringAfterLast('.', "jpg").lowercase().takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif", "avif") } ?: "jpg"
                        val f = File(dir, String.format("%03d.%s", n + 1, ext))
                        if (!f.exists() || f.length() == 0L) baixarArquivo(url, f)
                        arquivos += f.absolutePath
                    }
                    val b = Baixado(obra.id, obra.titulo, obra.capa_url, if (obra.publico == "yaoi") "yaoi" else obra.tipo, cap.id, cap.numero, cap.titulo, arquivos, System.currentTimeMillis())
                    withContext(Dispatchers.Main) { itens[c.id] = b; progresso.remove(c.id); salvar() }
                    ok++
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { progresso[c.id] = "Erro" }
                }
            }
            withContext(Dispatchers.Main) { aoTerminar(ok) }
        }
    }

    private suspend fun baixarArquivo(url: String, destino: File) {
        var ultimo: Exception? = null
        repeat(3) { tentativa ->
            try {
                val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android) MotiScanApp").build()
                Api.http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
                    val tmp = File(destino.path + ".parte")
                    r.body!!.byteStream().use { entrada -> FileOutputStream(tmp).use { saida -> entrada.copyTo(saida) } }
                    if (!tmp.renameTo(destino)) throw java.io.IOException("não salvou a página")
                }
                return
            } catch (e: Exception) {
                ultimo = e
                delay(800L * (tentativa + 1))
            }
        }
        throw ultimo ?: java.io.IOException("falha no download")
    }

    fun apagar(capIds: Collection<Long>) {
        capIds.forEach { id ->
            itens[id]?.let { b -> File(pasta, "o${b.obra_id}-c${b.cap_id}").deleteRecursively() }
            itens.remove(id)
        }
        salvar()
    }

    fun espacoUsado(): Long = if (::pasta.isInitialized) pasta.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
}
