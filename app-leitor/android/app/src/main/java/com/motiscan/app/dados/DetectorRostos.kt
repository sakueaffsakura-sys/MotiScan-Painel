package com.motiscan.app.dados

import android.content.Context
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Detector de rostos de anime/mangá/manhwa feito à mão (sem bibliotecas pesadas).
 * Usa o classificador "lbpcascade_animeface" (MIT, nagadomi) — o mesmo formato LBP do OpenCV:
 * imagem em cinza → imagem integral → janela de 24×24 em várias escalas → 20 estágios de testes LBP.
 * A lógica foi conferida contra o OpenCV: na escala base aprova exatamente as mesmas janelas.
 */
object DetectorRostos {
    private class Fraco(val feat: Int, val sub: IntArray, val l0: Float, val l1: Float)
    private class Estagio(val limiar: Float, val fracos: List<Fraco>)
    data class Rosto(val x: Int, val y: Int, val lado: Int, val vizinhos: Int)

    private var estagios: List<Estagio> = emptyList()
    private var feats: Array<IntArray> = emptyArray()
    private var tam = 24
    @Volatile private var pronto = false

    @Synchronized
    fun carregar(ctx: Context): Boolean {
        if (pronto) return true
        return runCatching {
            val est = mutableListOf<Estagio>()
            val fs = mutableListOf<IntArray>()
            var atual: MutableList<Fraco>? = null
            var limiar = 0f
            var nos: List<Int> = emptyList()
            ctx.assets.open("lbpcascade_animeface.xml").use { entrada ->
                val p = Xml.newPullParser()
                p.setInput(entrada, "UTF-8")
                var tag = ""
                while (p.next() != XmlPullParser.END_DOCUMENT) {
                    when (p.eventType) {
                        XmlPullParser.START_TAG -> tag = p.name
                        XmlPullParser.TEXT -> {
                            val t = p.text.trim()
                            if (t.isEmpty()) continue
                            when (tag) {
                                "width" -> tam = t.toInt()
                                "stageThreshold" -> { atual?.let { est += Estagio(limiar, it) }; limiar = t.toFloat() - 1e-5f /* o OpenCV tira 1e-5 ao carregar */; atual = mutableListOf() }
                                "internalNodes" -> nos = t.split(Regex("\\s+")).map { it.toInt() }
                                "leafValues" -> {
                                    val f = t.split(Regex("\\s+")).map { it.toFloat() }
                                    atual?.add(Fraco(nos[2], IntArray(8) { nos[3 + it] }, f[0], f[1]))
                                }
                                "rect" -> fs += t.split(Regex("\\s+")).map { it.toInt() }.toIntArray()
                            }
                        }
                        XmlPullParser.END_TAG -> tag = ""
                    }
                }
            }
            atual?.let { est += Estagio(limiar, it) }
            estagios = est; feats = fs.toTypedArray(); pronto = est.isNotEmpty() && fs.isNotEmpty()
            pronto
        }.getOrDefault(false)
    }

    /** Equaliza o histograma (como o equalizeHist do OpenCV): melhora rostos em páginas claras/escuras. */
    private fun equalizar(g: IntArray) {
        val hist = IntArray(256); g.forEach { hist[it]++ }
        var acum = 0; val lut = IntArray(256)
        val total = g.size.toFloat()
        val primeiro = hist.indexOfFirst { it > 0 }.coerceAtLeast(0)
        val base = hist[primeiro]
        for (i in 0 until 256) { acum += hist[i]; lut[i] = (((acum - base) / max(1f, total - base)) * 255f).roundToInt().coerceIn(0, 255) }
        for (i in g.indices) g[i] = lut[g[i]]
    }

    /** Reduz a imagem em cinza (bilinear). */
    private fun reduzir(g: IntArray, w: Int, h: Int, nw: Int, nh: Int): IntArray {
        val out = IntArray(nw * nh)
        val sx = w.toFloat() / nw; val sy = h.toFloat() / nh
        for (y in 0 until nh) {
            val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, (h - 1).toFloat())
            val y0 = fy.toInt(); val y1 = min(y0 + 1, h - 1); val dy = fy - y0
            for (x in 0 until nw) {
                val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, (w - 1).toFloat())
                val x0 = fx.toInt(); val x1 = min(x0 + 1, w - 1); val dx = fx - x0
                val a = g[y0 * w + x0]; val b = g[y0 * w + x1]; val c = g[y1 * w + x0]; val d = g[y1 * w + x1]
                out[y * nw + x] = ((a * (1 - dx) + b * dx) * (1 - dy) + (c * (1 - dx) + d * dx) * dy).roundToInt()
            }
        }
        return out
    }

    /**
     * Acha os rostos numa imagem em cinza (0–255). ladoMin = menor rosto procurado, em pixels.
     * Devolve os rostos agrupados (como o detectMultiScale com minNeighbors = vizinhosMin).
     */
    fun detectar(cinza: IntArray, w: Int, h: Int, ladoMin: Int = 24, vizinhosMin: Int = 3): List<Rosto> {
        if (!pronto) return emptyList()
        val g = cinza.copyOf(); equalizar(g)
        val candidatos = ArrayList<IntArray>()
        // escalas iguais às do OpenCV: 1; 1,1; 1,21… (em double, guardadas em float), pulando janelas menores que ladoMin
        var fator = 1.0
        while (true) {
            val escala = fator.toFloat()
            if ((tam * fator).roundToInt() < ladoMin) { fator *= 1.1; continue }
            val sw = (w / escala.toDouble()).roundToInt(); val sh = (h / escala.toDouble()).roundToInt()
            if (sw < tam || sh < tam) break
            val im = if (escala == 1f) g else reduzir(g, w, h, sw, sh)
            // imagem integral (uma linha e uma coluna a mais)
            val iw = sw + 1
            val ii = IntArray(iw * (sh + 1))
            for (y in 0 until sh) {
                var soma = 0
                for (x in 0 until sw) { soma += im[y * sw + x]; ii[(y + 1) * iw + x + 1] = ii[y * iw + x + 1] + soma }
            }
            val passo = if (escala > 2f) 1 else 2
            var y = 0
            while (y <= sh - tam) {
                var x = 0
                while (x <= sw - tam) {
                    val r = passa(ii, iw, x, y)
                    if (r < 0) candidatos += intArrayOf((x * escala.toDouble()).roundToInt(), (y * escala.toDouble()).roundToInt(), (tam * escala.toDouble()).roundToInt())
                    else if (r == 0) x += passo // caiu no 1º teste: pula a vizinha (igual ao OpenCV)
                    x += passo
                }
                y += passo
            }
            fator *= 1.1
        }
        return agrupar(candidatos, vizinhosMin)
    }

    /** -1 = passou em todos os estágios; senão, o estágio em que falhou. */
    private fun passa(ii: IntArray, iw: Int, x: Int, y: Int): Int {
        for ((ie, e) in estagios.withIndex()) {
            var s = 0.0
            for (f in e.fracos) {
                val r = feats[f.feat]
                val bx = x + r[0]; val by = y + r[1]; val fw = r[2]; val fh = r[3]
                fun blk(i: Int, j: Int): Int {
                    val a = bx + i * fw; val b = by + j * fh
                    return ii[(b + fh) * iw + a + fw] - ii[b * iw + a + fw] - ii[(b + fh) * iw + a] + ii[b * iw + a]
                }
                val c = blk(1, 1)
                val codigo = (if (blk(0, 0) >= c) 128 else 0) or (if (blk(1, 0) >= c) 64 else 0) or (if (blk(2, 0) >= c) 32 else 0) or
                    (if (blk(2, 1) >= c) 16 else 0) or (if (blk(2, 2) >= c) 8 else 0) or (if (blk(1, 2) >= c) 4 else 0) or
                    (if (blk(0, 2) >= c) 2 else 0) or (if (blk(0, 1) >= c) 1 else 0)
                s += if ((f.sub[codigo shr 5] ushr (codigo and 31)) and 1 != 0) f.l0 else f.l1
            }
            if (s < e.limiar) return ie
        }
        return -1
    }

    /** Junta janelas parecidas (mesma ideia do groupRectangles do OpenCV, eps = 0,2). */
    private fun agrupar(c: List<IntArray>, vizinhosMin: Int): List<Rosto> {
        val n = c.size
        if (n == 0) return emptyList()
        val pai = IntArray(n) { it }
        fun raiz(i: Int): Int { var r = i; while (pai[r] != r) r = pai[r]; var k = i; while (pai[k] != r) { val nx = pai[k]; pai[k] = r; k = nx }; return r }
        for (i in 0 until n) for (j in i + 1 until n) {
            val a = c[i]; val b = c[j]
            val delta = 0.2f * (min(a[2], b[2]) + min(a[2], b[2])) * 0.5f
            if (abs(a[0] - b[0]) <= delta && abs(a[1] - b[1]) <= delta &&
                abs(a[0] + a[2] - b[0] - b[2]) <= delta && abs(a[1] + a[2] - b[1] - b[2]) <= delta) pai[raiz(i)] = raiz(j)
        }
        val grupos = c.indices.groupBy { raiz(it) }.values.filter { it.size > vizinhosMin }
        val rostos = grupos.map { g ->
            Rosto(g.sumOf { c[it][0] } / g.size, g.sumOf { c[it][1] } / g.size, g.sumOf { c[it][2] } / g.size, g.size)
        }
        // tira rosto pequeno que está dentro de um maior e mais forte
        return rostos.filter { r ->
            rostos.none { o -> o !== r && o.vizinhos >= r.vizinhos && o.lado > r.lado &&
                r.x >= o.x - o.lado / 5 && r.y >= o.y - o.lado / 5 && r.x + r.lado <= o.x + o.lado * 6 / 5 && r.y + r.lado <= o.y + o.lado * 6 / 5 }
        }
    }
}
