package com.motiscan.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.mutableStateMapOf
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Dimension
import coil.size.Size
import com.motiscan.app.dados.Api
import com.motiscan.app.dados.Capitulo
import com.motiscan.app.dados.MiniCap
import com.motiscan.app.dados.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Capa inteligente dos capítulos.
 *
 * Antes a miniatura era sempre a 1ª página — quase sempre a página de créditos da scan.
 * Agora o app olha algumas páginas do começo/meio do capítulo (pula créditos do início e do fim),
 * procura o quadrado com mais "coisa acontecendo" (contraste, contornos e cor; fundo branco liso,
 * tela preta e balão de texto valem menos) e recorta ali.
 *
 * A primeira pessoa que abrir a obra calcula e manda para o banco; todo mundo depois já recebe pronto.
 * Se a equipe escolheu a capa no painel (botão 🖼 do capítulo), vale a escolha da equipe.
 */
object Miniaturas {
    /** calculadas nesta sessão (aparecem na hora, sem esperar recarregar a lista) */
    val prontas = mutableStateMapOf<Long, MiniCap>()
    /** em cálculo (a lista mostra o brilho de carregando) */
    val calculando = mutableStateMapOf<Long, Boolean>()
    private val tentadas = mutableSetOf<Long>()
    private val fila = Semaphore(2)
    private const val LARGURA = 96

    suspend fun calcular(ctx: Context, c: Capitulo, picante: Boolean) {
        synchronized(tentadas) { if (!tentadas.add(c.id)) return }
        calculando[c.id] = true
        try {
            fila.withPermit {
                val pags = runCatching { Repo.capitulo(c.id)?.paginas }.getOrNull().orEmpty()
                if (pags.isEmpty()) return@withPermit
                var melhor: Triple<String, Float, Double>? = null
                for (i in candidatas(pags.size, picante)) {
                    val url = pags[i]
                    val (y, nota) = analisar(ctx, url) ?: continue
                    if (melhor == null || nota > melhor.third) melhor = Triple(url, y, nota)
                }
                val m = melhor ?: return@withPermit
                prontas[c.id] = MiniCap(m.first, m.second)
                runCatching {
                    Api.rpc("definir_miniatura", buildJsonObject { put("p_cap", c.id); put("p_url", m.first); put("p_y", m.second) })
                }
            }
        } finally {
            calculando.remove(c.id)
        }
    }

    /** Quais páginas olhar: pula a 1ª e a última (créditos/avisos); +18 fica no começo. */
    private fun candidatas(n: Int, picante: Boolean): List<Int> {
        if (n <= 2) return listOf(0)
        // mesmo critério para todas as obras (picante só fica registrado para ajustes futuros)
        @Suppress("UNUSED_VARIABLE") val p = picante
        val fr = listOf(0.15, 0.33, 0.5)
        return fr.map { (n * it).toInt().coerceIn(1, n - 2) }.distinct()
    }

    /** Baixa a página pequena e devolve (onde recortar 0..1, nota do melhor quadrado). */
    private suspend fun analisar(ctx: Context, url: String): Pair<Float, Double>? {
        val req = ImageRequest.Builder(ctx).data(url)
            .size(Size(Dimension(LARGURA), Dimension.Undefined))
            .allowHardware(false).bitmapConfig(Bitmap.Config.ARGB_8888)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val res = ctx.imageLoader.execute(req) as? SuccessResult ?: return null
        val bmp = (res.drawable as? BitmapDrawable)?.bitmap ?: return null
        return withContext(Dispatchers.Default) { melhorQuadrado(bmp) }
    }

    private fun melhorQuadrado(bmp: Bitmap): Pair<Float, Double>? {
        val w = bmp.width
        val h = bmp.height
        if (w < 8 || h < 8) return null
        if (h <= w) return 0.5f to nota(bmp, 0, h)
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var melhorTopo = 0
        var melhorNota = Double.NEGATIVE_INFINITY
        val passo = max(1, w / 4)
        var topo = 0
        while (topo + w <= h) {
            val n = notaPx(px, w, topo, w)
            if (n > melhorNota) { melhorNota = n; melhorTopo = topo }
            topo += passo
        }
        val y = melhorTopo.toFloat() / (h - w).coerceAtLeast(1)
        return y.coerceIn(0f, 1f) to melhorNota
    }

    private fun nota(bmp: Bitmap, topo: Int, lado: Int): Double {
        val w = bmp.width
        val px = IntArray(w * lado)
        bmp.getPixels(px, 0, w, 0, topo, w, lado)
        return notaPx(px, w, 0, lado)
    }

    /** Nota de um quadrado: contraste + contornos + cor, menos fundo liso branco/preto. */
    private fun notaPx(px: IntArray, w: Int, topo: Int, lado: Int): Double {
        val s = max(1, w / 32)
        var n = 0; var soma = 0.0; var soma2 = 0.0; var bordas = 0.0; var cor = 0.0
        var brancos = 0; var pretos = 0
        var y = topo
        while (y < topo + lado - s) {
            var x = 0
            while (x < w - s) {
                val p = px[y * w + x]
                val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                val l = 0.299 * r + 0.587 * g + 0.114 * b
                val pd = px[y * w + x + s]; val pb = px[(y + s) * w + x]
                val ld = 0.299 * ((pd shr 16) and 255) + 0.587 * ((pd shr 8) and 255) + 0.114 * (pd and 255)
                val lb = 0.299 * ((pb shr 16) and 255) + 0.587 * ((pb shr 8) and 255) + 0.114 * (pb and 255)
                bordas += abs(l - ld) + abs(l - lb)
                cor += abs(r - g) + abs((r + g) / 2.0 - b)
                soma += l; soma2 += l * l; n++
                if (l > 232) brancos++
                if (l < 22) pretos++
                x += s
            }
            y += s
        }
        if (n == 0) return Double.NEGATIVE_INFINITY
        val media = soma / n
        val desvio = sqrt(max(0.0, soma2 / n - media * media))
        val fb = brancos.toDouble() / n
        val fp = pretos.toDouble() / n
        var nota = desvio / 50.0 + (bordas / n) / 22.0 + (cor / n) / 70.0
        nota -= max(0.0, fb - 0.35) * 3.2   // muito branco: fundo vazio ou balão de fala
        nota -= max(0.0, fp - 0.45) * 3.2   // muito preto: transição de cena
        if (desvio < 14) nota -= 1.5        // quase liso
        return nota
    }
}
