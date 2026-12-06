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
import com.motiscan.app.dados.DetectorRostos
import com.motiscan.app.dados.MiniCap
import com.motiscan.app.dados.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Capa inteligente dos capítulos.
 *
 * Antes a miniatura era sempre a 1ª página — quase sempre a página de créditos da scan.
 * Agora o app olha algumas páginas do começo/meio do capítulo (pula créditos do início e do fim),
 * procura o quadrado com o ROSTO e a EXPRESSÃO do personagem (pele enquadrada + olhos/boca + contraste;
 * fundo branco, tela preta, balão de texto e corpo de muito perto valem menos) e recorta ali.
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
    /** largura usada na análise: dá para achar rostos de ~15% da largura da página */
    private const val LARGURA = 300

    /** Resultado da análise de uma página. y = topo do quadrado; fx/fy = centro do rosto no quadrado; zoom = parte da largura mostrada. */
    private class Escolha(val url: String, val y: Float, val fx: Float, val fy: Float, val zoom: Float, val rosto: Boolean, val nota: Double)

    suspend fun calcular(ctx: Context, c: Capitulo, picante: Boolean) {
        // o servidor da MotiScan calcula e valida as capas de todos os capítulos; o celular só ajuda no Wi-Fi
        // (no 4G não baixa páginas extras: mostra a capa provisória até o servidor mandar a certa)
        val rede = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        if (rede == null || rede.isActiveNetworkMetered) return
        synchronized(tentadas) { if (!tentadas.add(c.id)) return }
        calculando[c.id] = true
        try {
            fila.withPermit {
                val pags = runCatching { Repo.capitulo(c.id)?.paginas }.getOrNull().orEmpty()
                if (pags.isEmpty()) return@withPermit
                withContext(Dispatchers.IO) { DetectorRostos.carregar(ctx) }
                var melhor: Escolha? = null
                for (i in candidatas(pags.size, picante)) {
                    val e = analisar(ctx, pags[i]) ?: continue
                    if (melhor == null || e.nota > melhor.nota) melhor = e
                }
                val m = melhor ?: return@withPermit
                prontas[c.id] = MiniCap(m.url, m.y, m.fx, m.fy, m.zoom)
                runCatching {
                    Api.rpc("definir_miniatura", buildJsonObject {
                        put("p_cap", c.id); put("p_url", m.url); put("p_y", m.y)
                        put("p_fx", m.fx); put("p_fy", m.fy); put("p_zoom", m.zoom); put("p_rosto", m.rosto)
                    })
                }
            }
        } finally {
            calculando.remove(c.id)
        }
    }

    /** Quais páginas olhar: pula a 1ª e a última (créditos/avisos). */
    private fun candidatas(n: Int, picante: Boolean): List<Int> {
        if (n <= 2) return listOf(0)
        @Suppress("UNUSED_VARIABLE") val p = picante
        val fr = listOf(0.12, 0.25, 0.4, 0.55)
        return fr.map { (n * it).toInt().coerceIn(1, n - 2) }.distinct()
    }

    private suspend fun analisar(ctx: Context, url: String): Escolha? {
        val req = ImageRequest.Builder(ctx).data(url)
            .size(Size(Dimension(LARGURA), Dimension.Undefined))
            .allowHardware(false).bitmapConfig(Bitmap.Config.ARGB_8888)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val res = ctx.imageLoader.execute(req) as? SuccessResult ?: return null
        val bmp = (res.drawable as? BitmapDrawable)?.bitmap ?: return null
        return withContext(Dispatchers.Default) { escolher(url, bmp) }
    }

    /**
     * 1º tenta achar ROSTOS (detector de rostos de anime): escolhe o rosto mais nítido e expressivo
     * (maior, com mais traços — olhos, boca, rubor) e centraliza a capa nele, com zoom.
     * Sem rosto na página, usa a busca antiga por pele + contornos.
     */
    private fun escolher(url: String, bmp0: Bitmap): Escolha? {
        // páginas gigantes: limita a altura analisada (rostos muito abaixo raramente são a melhor capa)
        val bmp = if (bmp0.height > bmp0.width * 22) Bitmap.createBitmap(bmp0, 0, 0, bmp0.width, bmp0.width * 22) else bmp0
        val w = bmp.width; val h = bmp.height
        if (w < 24 || h < 24) return null
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        if (h > w) {
            val cinza = IntArray(px.size) { i -> val p = px[i]; (((p shr 16) and 255) * 299 + ((p shr 8) and 255) * 587 + (p and 255) * 114) / 1000 }
            val rostos = DetectorRostos.detectar(cinza, w, h, ladoMin = max(24, (w * 0.15f).toInt()))
            val melhor = rostos.maxByOrNull { r -> notaRosto(cinza, w, r) }
            if (melhor != null) {
                val cx = melhor.x + melhor.lado / 2f
                val cy = melhor.y + melhor.lado * 0.55f          // um pouco abaixo do centro: pega boca/queixo (a expressão)
                val topo = (cy - w / 2f).coerceIn(0f, (h - w).toFloat())
                val lado = (melhor.lado * 1.9f).coerceIn(w * 0.3f, w.toFloat())
                return Escolha(
                    url, y = topo / (h - w).coerceAtLeast(1), fx = (cx / w).coerceIn(0f, 1f), fy = ((cy - topo) / w).coerceIn(0f, 1f),
                    zoom = (lado / w).coerceIn(0.3f, 1f), rosto = true,
                    nota = 10.0 + notaRosto(cinza, w, melhor) + melhor.lado.toDouble() / w * 4,
                )
            }
        }
        // sem rosto: busca por pele + contornos (quadrado da largura toda)
        if (h <= w) return Escolha(url, 0.5f, 0.5f, 0.5f, 1f, false, notaPx(px, w, 0, h))
        var melhorTopo = 0
        var melhorNota = Double.NEGATIVE_INFINITY
        val passo = max(1, w / 4)
        var topo = 0
        while (topo + w <= h) {
            val n = notaPx(px, w, topo, w)
            if (n > melhorNota) { melhorNota = n; melhorTopo = topo }
            topo += passo
        }
        return Escolha(url, (melhorTopo.toFloat() / (h - w).coerceAtLeast(1)).coerceIn(0f, 1f), 0.5f, 0.5f, 1f, false, melhorNota)
    }

    /** Quanto o rosto "diz": traços fortes (olhos, boca, sobrancelhas) na metade de baixo e de cima do rosto. */
    private fun notaRosto(cinza: IntArray, w: Int, r: DetectorRostos.Rosto): Double {
        val s = max(1, r.lado / 24)
        var soma = 0.0; var n = 0
        var y = r.y
        while (y < r.y + r.lado - s && (y + s) * w < cinza.size) {
            var x = r.x
            while (x < r.x + r.lado - s && x + s < w) {
                val l = cinza[y * w + x]
                soma += abs(l - cinza[y * w + x + s]) + abs(l - cinza[(y + s) * w + x]); n++
                x += s
            }
            y += s
        }
        val detalhe = if (n > 0) soma / n / 40.0 else 0.0
        return detalhe + r.vizinhos * 0.05
    }

    private fun nota(bmp: Bitmap, topo: Int, lado: Int): Double {
        val w = bmp.width
        val px = IntArray(w * lado)
        bmp.getPixels(px, 0, w, 0, topo, w, lado)
        return notaPx(px, w, 0, lado)
    }

    /** Pele de personagem (anime/manhwa: tons pêssego claros até morenos). */
    private fun ehPele(r: Int, g: Int, b: Int): Boolean {
        if (r < 90 || r <= g || r <= b) return false
        val claro = r > 200 && g > 165 && b > 130 && r - b in 18..95 && r - g in 6..60
        val medio = r > 120 && g > 70 && b > 45 && r - g in 12..80 && g >= b - 5 && r - b in 25..130
        return claro || medio
    }

    /**
     * Nota de um quadrado, focada no ROSTO e na EXPRESSÃO do personagem:
     *  - quanto de pele aparece (rosto enquadrado ≈ 20–45% do quadrado; muito mais que isso é corpo de perto e perde ponto);
     *  - traços escuros e cores fortes grudados na pele (olhos, sobrancelhas, boca, rubor) valem muito;
     *  - contraste e contornos ajudam; fundo branco liso, tela preta e balão de fala perdem ponto.
     */
    private fun notaPx(px: IntArray, w: Int, topo: Int, lado: Int): Double {
        val s = max(1, w / 40)
        var n = 0; var soma = 0.0; var soma2 = 0.0; var bordas = 0.0; var cor = 0.0
        var brancos = 0; var pretos = 0; var pele = 0; var tracos = 0; var olhos = 0
        var y = topo
        while (y < topo + lado - s) {
            var x = 0
            while (x < w - s) {
                val p = px[y * w + x]
                val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                val l = 0.299 * r + 0.587 * g + 0.114 * b
                val pd = px[y * w + x + s]; val pb = px[(y + s) * w + x]
                val rd = (pd shr 16) and 255; val gd = (pd shr 8) and 255; val bd = pd and 255
                val rb = (pb shr 16) and 255; val gb = (pb shr 8) and 255; val bb = pb and 255
                val ld = 0.299 * rd + 0.587 * gd + 0.114 * bd
                val lb = 0.299 * rb + 0.587 * gb + 0.114 * bb
                bordas += abs(l - ld) + abs(l - lb)
                cor += abs(r - g) + abs((r + g) / 2.0 - b)
                soma += l; soma2 += l * l; n++
                if (l > 232) brancos++
                if (l < 22) pretos++
                val aquiPele = ehPele(r, g, b)
                if (aquiPele) pele++
                // traço escuro encostado na pele = olho, sobrancelha, boca
                val vizPele = ehPele(rd, gd, bd) || ehPele(rb, gb, bb)
                if (!aquiPele && l < 75 && vizPele) tracos++
                // cor forte (íris, rubor, lábios) encostada na pele
                val sat = max(r, max(g, b)) - minOf(r, minOf(g, b))
                if (!aquiPele && sat > 70 && l in 40.0..210.0 && vizPele) olhos++
                x += s
            }
            y += s
        }
        if (n == 0) return Double.NEGATIVE_INFINITY
        val media = soma / n
        val desvio = sqrt(max(0.0, soma2 / n - media * media))
        val fb = brancos.toDouble() / n
        val fp = pretos.toDouble() / n
        val fPele = pele.toDouble() / n
        val fTraco = tracos.toDouble() / n
        val fOlho = olhos.toDouble() / n
        // rosto bem enquadrado: pele perto de 32% do quadrado
        val rosto = exp(-((fPele - 0.32) / 0.17).let { it * it })
        var nota = 2.2 * rosto + minOf(fTraco, 0.12) * 22.0 + minOf(fOlho, 0.08) * 18.0
        nota += desvio / 70.0 + (bordas / n) / 30.0 + (cor / n) / 120.0
        if (fPele < 0.06) nota -= 1.2                 // sem ninguém no quadro
        nota -= max(0.0, fPele - 0.6) * 5.0           // corpo de muito perto, sem rosto
        nota -= max(0.0, fb - 0.4) * 3.2              // fundo vazio ou balão de fala
        nota -= max(0.0, fp - 0.45) * 3.2             // transição preta
        if (desvio < 14) nota -= 1.5                  // quase liso
        return nota
    }
}
