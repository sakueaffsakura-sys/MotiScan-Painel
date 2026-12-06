package com.motiscan.app.dados

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
    /** endereço da página onde parou (para o cartão mostrar a imagem daquele ponto) */
    val pagina_url: String? = null,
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
        FotoParou.apagar(obraId)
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


/**
 * Foto do ponto onde a pessoa parou, para o cartão do "Continuar lendo" no Início.
 * Ao sair do leitor (e de tempos em tempos enquanto lê), recorta da página que estava na tela o pedaço
 * que estava à vista e guarda um JPEG pequeno (216×292, ~20 KB) no aparelho: o cartão aparece na hora,
 * sem internet, e não some quando o cache das páginas é limpo.
 */
object FotoParou {
    private const val LARG = 216
    private const val ALT = 292 // mesma proporção do cartão (108×146)
    private val escopo = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.SupervisorJob())
    private var pasta: java.io.File? = null
    private val ultima = java.util.concurrent.ConcurrentHashMap<Long, Pair<Long, String>>() // obra -> (quando, qual)

    fun iniciar(ctx: android.content.Context) { if (pasta == null) pasta = java.io.File(ctx.applicationContext.filesDir, "continuar").apply { mkdirs() } }

    /** A foto deste ponto (capítulo + página); null se ainda não existe. */
    fun de(ctx: android.content.Context, item: ItemContinuar): java.io.File? {
        iniciar(ctx)
        return java.io.File(pasta, "${item.obra_id}_${item.cap_id}_${item.pagina}.jpg").takeIf { it.exists() && it.length() > 0 }
    }

    fun apagar(obraId: Long) {
        pasta?.listFiles { f -> f.name.startsWith("${obraId}_") }?.forEach { it.delete() }
    }

    /**
     * Recorta da página o pedaço à vista: começa onde a tela começava (frac da página) e desce até o meio da tela.
     * telaProp = altura da tela ÷ largura (a página ocupa a largura toda no leitor).
     */
    fun recortar(b: android.graphics.Bitmap, frac: Float, telaProp: Float): android.graphics.Bitmap {
        val w = b.width; val h = b.height
        val alt = kotlin.math.min(h, (w * ALT / LARG.toFloat()).roundToInt())
        val centro = frac.coerceIn(0f, 1f) * h + w * telaProp * 0.42f
        val y0 = (centro - alt / 2f).toInt().coerceIn(0, kotlin.math.max(0, h - alt))
        val r = android.graphics.Bitmap.createBitmap(b, 0, y0, w, alt)
        return if (w > LARG * 1.5f) android.graphics.Bitmap.createScaledBitmap(r, LARG, (alt * LARG / w.toFloat()).roundToInt().coerceAtLeast(1), true) else r
    }

    /** Guarda a foto (em segundo plano). agora = true ao sair do leitor; senão, no máximo a cada 8 s por obra. */
    fun salvar(ctx: android.content.Context, item: ItemContinuar, telaProp: Float, agora: Boolean) {
        val url = item.pagina_url ?: return
        val qual = "${item.cap_id}_${item.pagina}_${(item.frac * 20).toInt()}"
        val antes = ultima[item.obra_id]
        val t = System.currentTimeMillis()
        if (!agora && antes != null && (antes.second == qual || t - antes.first < 8000)) return
        ultima[item.obra_id] = t to qual
        iniciar(ctx)
        val app = ctx.applicationContext
        escopo.launch {
            runCatching {
                // a página acabou de ser lida: já está no cache das páginas (não baixa de novo)
                val req = coil.request.ImageRequest.Builder(app).data(url)
                    .size(coil.size.Size(coil.size.Dimension(360), coil.size.Dimension.Undefined))
                    .allowHardware(false).build()
                val res = com.motiscan.app.ImagensPaginas.de(app).execute(req) as? coil.request.SuccessResult ?: return@runCatching
                val bmp = (res.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@runCatching
                val foto = recortar(bmp, if (item.frac >= 0f) item.frac else 0f, telaProp)
                val destino = java.io.File(pasta, "${item.obra_id}_${item.cap_id}_${item.pagina}.jpg")
                val tmp = java.io.File(pasta, destino.name + ".tmp")
                tmp.outputStream().use { foto.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }
                apagar(item.obra_id)
                tmp.renameTo(destino)
            }
        }
    }
}

/** Para o cartão: a página onde parou, recortada no ponto (quando ainda não há foto guardada no aparelho). */
class RecorteParou(private val frac: Float, private val telaProp: Float) : coil.transform.Transformation {
    override val cacheKey: String = "parou:$frac:$telaProp"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap =
        FotoParou.recortar(input, frac, telaProp)
}
