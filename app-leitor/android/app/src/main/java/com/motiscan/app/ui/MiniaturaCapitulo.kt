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
import kotlin.math.ln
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
                // olha várias páginas espalhadas (até 16 no celular) e fica com o melhor retrato;
                // achou um close excelente depois de 8 páginas: para de procurar
                var melhor: Escolha? = null
                var vistas = 0
                for (i in ordemPaginas(pags.size, 16)) {
                    val e = analisar(ctx, pags[i]) ?: continue
                    vistas++
                    if (melhor == null || e.nota > melhor.nota) melhor = e
                    if (melhor.rosto && vistas >= MIN_PAGINAS && melhor.nota >= EXCELENTE) break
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

    private const val MIN_PAGINAS = 12
    private const val EXCELENTE = 17.5

    /** Páginas a olhar, em ordem que cobre o capítulo todo cedo (1/2, 1/4, 3/4, 1/8…); pula a 1ª e as últimas (créditos/anúncios). */
    private fun ordemPaginas(n: Int, maximo: Int): List<Int> {
        if (n <= 3) return (0 until n).toList()
        val ini = if (n > 6) 1 else 0
        val fim = n - (if (n > 12) 3 else if (n > 6) 2 else 1)
        if (fim <= ini) return listOf(ini)
        val vao = fim - ini
        val ordem = ArrayList<Int>(); val vistos = HashSet<Int>()
        var k = 1
        while (ordem.size < minOf(maximo, vao) && k < 4096) {
            var v = 0.0; var d = 0.5; var i = k
            while (i != 0) { if ((i and 1) == 1) v += d; d /= 2; i = i shr 1 }
            val idx = ini + minOf(vao - 1, (v * vao).toInt())
            if (vistos.add(idx)) ordem += idx
            k++
        }
        return ordem
    }

    private fun lum(p: Int): Double = 0.299 * ((p shr 16) and 255) + 0.587 * ((p shr 8) and 255) + 0.114 * (p and 255)

    /** Quadrado do retrato: rosto centralizado, cabelo e queixo dentro. [lado, rx0, ry0, cx, cy] */
    private fun recorte(w: Int, h: Int, r: DetectorRostos.Rosto): DoubleArray {
        val lado = (r.lado * 1.9).coerceIn(w * 0.3, w.toDouble())
        val cx = r.x + r.lado / 2.0; val cy = r.y + r.lado * 0.45
        val rx0 = (cx - lado / 2).coerceIn(0.0, w - lado)
        val ry0 = (cy - lado / 2).coerceIn(0.0, max(0.0, h - lado))
        return doubleArrayOf(lado, rx0, ry0, cx, cy)
    }

    /** Nota de retrato (igual ao servidor e ao painel): close grande, detecção firme, nitidez, pele com cor, olhos; balão/margem e falso rosto perdem. */
    private fun avaliarRosto(px: IntArray, w: Int, h: Int, r: DetectorRostos.Rosto): Double {
        val s = max(1, r.lado / 24)
        var n = 0; var det = 0.0; var pele = 0; var faixaN = 0; var marca = 0; var bochN = 0; var rosa = 0; var brilhoN = 0
        val fy0 = r.y + r.lado * 0.25; val fy1 = r.y + r.lado * 0.62; val fx0 = r.x + r.lado * 0.12; val fx1 = r.x + r.lado * 0.88
        val by0 = r.y + r.lado * 0.55; val by1 = r.y + r.lado * 0.88
        var y = r.y
        while (y < r.y + r.lado) {
            if (y >= 0 && y + s < h) {
                var x = r.x
                while (x < r.x + r.lado) {
                    if (x >= 0 && x + s < w) {
                        val p = px[y * w + x]
                        val R = (p shr 16) and 255; val G = (p shr 8) and 255; val B = p and 255
                        val l = 0.299 * R + 0.587 * G + 0.114 * B
                        val ld = lum(px[y * w + x + s]); val lb = lum(px[(y + s) * w + x])
                        det += abs(l - ld) + abs(l - lb); n++
                        val ehP = ehPele(R, G, B); if (ehP) pele++
                        if (y >= fy0 && y < fy1 && x >= fx0 && x < fx1) {
                            faixaN++
                            if (!ehP && (l < 80 || max(R, max(G, B)) - minOf(R, minOf(G, B)) > 90)) marca++
                            // brilho nos olhos: ponto bem claro grudado em ponto escuro
                            if ((l > 225 && (ld < 90 || lb < 90)) || (l < 90 && (ld > 225 || lb > 225))) brilhoN++
                        }
                        // rubor: rosa/vermelho forte nas bochechas
                        if (y >= by0 && y < by1 && ((x >= r.x + r.lado * 0.08 && x < r.x + r.lado * 0.42) || (x >= r.x + r.lado * 0.58 && x < r.x + r.lado * 0.92))) {
                            bochN++
                            if (R >= 150 && R - G >= 45 && R - B >= 25 && l >= 110 && l <= 235) rosa++
                        }
                    }
                    x += s
                }
            }
            y += s
        }
        if (n == 0) return Double.NEGATIVE_INFINITY
        val detalhe = det / n; val fPele = pele.toDouble() / n; val olhos = marca.toDouble() / max(1, faixaN)
        // expressão fofa (0 a 1): bochechas coradas + olhos grandes e brilhantes
        val fofura = 0.6 * minOf(1.0, rosa.toDouble() / max(1, bochN) / 0.12) + 0.4 * minOf(1.0, brilhoN.toDouble() / max(1, faixaN) / 0.12)
        val q = recorte(w, h, r); val lc = q[0]; val sc = max(1, lc.toInt() / 30)
        // recorte final: branco em volta do rosto (balão, margem), tela preta e cena escura atrapalham
        var branco = 0; var fora = 0; var preto = 0; var m = 0; var somaL = 0.0
        var yy = q[2].toInt()
        while (yy < (q[2] + lc).toInt()) {
            if (yy >= 0 && yy + sc < h) {
                var xx = q[1].toInt()
                while (xx < (q[1] + lc).toInt()) {
                    if (xx >= 0 && xx + sc < w) {
                        val l = lum(px[yy * w + xx])
                        if (!(yy >= r.y && yy < r.y + r.lado && xx >= r.x && xx < r.x + r.lado)) { fora++; if (l > 235) branco++ }
                        if (l < 18) preto++
                        somaL += l
                        m++
                    }
                    xx += sc
                }
            }
            yy += sc
        }
        val fb = if (fora > 0) branco.toDouble() / fora else 0.0
        val fp = if (m > 0) preto.toDouble() / m else 0.0
        val media = if (m > 0) somaL / m else 128.0
        val rel = r.lado.toDouble() / w
        // olhos abertos e marcados valem mais que fechados; escuro demais na faixa é fundo, não olho
        val nOlhos = if (olhos <= 0.5) minOf(1.0, olhos / 0.3) else max(0.0, 1.0 - (olhos - 0.5) * 3.0)
        var nota = 10.0 + 4.0 * (minOf(rel, 0.6) / 0.6) + 1.5 * minOf(1.0, ln(1.0 + r.vizinhos) / ln(16.0)) +
            minOf(1.0, detalhe / 60.0) + 1.8 * exp(-((fPele - 0.45) / 0.3).let { it * it }) + 1.5 * nOlhos + 1.5 * fofura
        nota -= 3.0 * max(0.0, fb - 0.35) + 4.0 * max(0.0, fp - 0.3)   // margem branca / tela preta
        if (media < 55) nota -= (55 - media) / 20.0                      // cena escura
        if (rel < 0.18) nota -= 1.5                                       // rosto pequeno: borra no zoom
        if (r.vizinhos <= 5) nota -= 0.8                                  // detecção fraca
        if (fPele < 0.12 && r.vizinhos < 8) nota -= 3.5                   // vulto, objeto, olho em close
        return nota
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
            val rostos = DetectorRostos.detectar(cinza, w, h, ladoMin = max(24, (w * 0.15).toInt()))
            val notas = rostos.associateWith { avaliarRosto(px, w, h, it) }
            val melhor = rostos.maxByOrNull { notas.getValue(it) }
            if (melhor != null) {
                // retrato: rosto no CENTRO do quadrado (o app amplia em volta da origem fx,fy)
                val q = recorte(w, h, melhor)
                val zoom = (q[0] / w).coerceIn(0.3, 1.0)
                val topo = (q[4] - w / 2.0).coerceIn(0.0, max(0.0, (h - w).toDouble()))
                var fx = 0.5; var fy = 0.5
                if (zoom < 0.999) {
                    fx = ((q[3] / w - zoom / 2) / (1 - zoom)).coerceIn(0.0, 1.0)
                    fy = (((q[4] - topo) / w - zoom / 2) / (1 - zoom)).coerceIn(0.0, 1.0)
                }
                return Escolha(
                    url, y = (topo / max(1, h - w)).toFloat(), fx = fx.toFloat(), fy = fy.toFloat(),
                    zoom = zoom.toFloat(), rosto = true, nota = notas.getValue(melhor),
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
