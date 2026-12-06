package com.motiscan.app.dados

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Capa do capítulo = o melhor RETRATO (versão 3.5) — a mesma conta do servidor (retrato.py) e do painel (js/rostos.js).
 *
 * Novidades da 3.5:
 *  - procura rostos também na página ESPELHADA e GIRADA ±18° (perfil, 3/4, cabeça inclinada): +24% de rostos;
 *  - VERIFICADOR (regressão logística treinada com 311 detecções conferidas a olho): corta balão de fala,
 *    nuca, cabelo, brilho e fundo que o detector confundia com rosto;
 *  - ENQUADRAMENTO INTELIGENTE: testa vários quadrados em volta do rosto e fica com o que tem menos balão,
 *    margem branca e borda de quadrinho, sem cortar o rosto.
 *
 * px = pixels ARGB da página na largura de análise; cinza = 0–255.
 */
object Retrato {
    const val VERSAO = "3.5"
    const val MIN_PAGINAS = 12
    const val EXCELENTE = 20.5

    private const val COS18 = 0.9510565162951535
    private const val SEN18 = 0.3090169943749474
    private const val PESO_B = -9.4458
    private const val CHANCE_MIN = 0.2
    private val DESL = doubleArrayOf(-0.3, -0.15, 0.0, 0.15, 0.3)
    private val TAMANHOS = doubleArrayOf(1.4, 1.65, 1.9, 2.2)

    class Candidato(val x: Int, val y: Int, val lado: Int, val vizinhos: Int, val acordo: Double, val normal: Double)
    class Medidas(
        val rel: Double, val viz: Int, val detalhe: Double, val pele: Double, val olhos: Double, val rubor: Double,
        val brilho: Double, val branco: Double, val preto: Double, val media: Double,
    )
    /** Rosto escolhido: nota de retrato e o quadrado da capa (lado, x0, y0). */
    class Achado(val x: Int, val y: Int, val lado: Int, val chance: Double, val nota: Double, val fofura: Double, val quadro: DoubleArray)
    /** Formato que o app desenha: janela quadrada em y + zoom em volta da origem (fx, fy). */
    class Enquadramento(val y: Double, val fx: Double, val fy: Double, val zoom: Double)

    private fun arred(v: Double): Int = floor(v + 0.5).toInt()
    private fun lum(p: Int): Double = 0.299 * ((p shr 16) and 255) + 0.587 * ((p shr 8) and 255) + 0.114 * (p and 255)

    fun ehPele(r: Int, g: Int, b: Int): Boolean {
        if (r < 90 || r <= g || r <= b) return false
        val claro = r > 200 && g > 165 && b > 130 && r - b in 18..95 && r - g in 6..60
        val medio = r > 120 && g > 70 && b > 45 && r - g in 12..80 && g >= b - 5 && r - b in 25..130
        return claro || medio
    }

    private fun espelhar(g: IntArray, w: Int, h: Int): IntArray {
        val o = IntArray(w * h)
        for (y in 0 until h) { val b = y * w; for (x in 0 until w) o[b + x] = g[b + w - 1 - x] }
        return o
    }

    /** Gira em volta do centro (vizinho mais próximo: mesmo resultado no app, no painel e no servidor). */
    private fun girar(g: IntArray, w: Int, h: Int, sen: Double): IntArray {
        val o = IntArray(w * h); val cx = w / 2.0; val cy = h / 2.0
        for (y in 0 until h) {
            val dy = y + 0.5 - cy
            for (x in 0 until w) {
                val dx = x + 0.5 - cx
                val sx = floor(COS18 * dx - sen * dy + cx).toInt().coerceIn(0, w - 1)
                val sy = floor(sen * dx + COS18 * dy + cy).toInt().coerceIn(0, h - 1)
                o[y * w + x] = g[sy * w + sx]
            }
        }
        return o
    }

    /** Rostos na página normal, espelhada e girada ±18°; o mesmo rosto achado em várias vira um só (caixa média). */
    fun candidatos(cinza: IntArray, w: Int, h: Int): List<Candidato> {
        val ladoMin = max(24, (w * 0.15).toInt())
        val lista = ArrayList<IntArray>()
        for (r in DetectorRostos.detectar(cinza, w, h, ladoMin = ladoMin)) lista += intArrayOf(0, r.x, r.y, r.lado, r.vizinhos)
        for (r in DetectorRostos.detectar(espelhar(cinza, w, h), w, h, ladoMin = ladoMin)) lista += intArrayOf(1, w - r.x - r.lado, r.y, r.lado, r.vizinhos)
        for ((k, sen) in listOf(2 to -SEN18, 3 to SEN18)) {
            for (r in DetectorRostos.detectar(girar(cinza, w, h, sen), w, h, ladoMin = ladoMin)) {
                val dx = r.x + r.lado / 2.0 - w / 2.0; val dy = r.y + r.lado / 2.0 - h / 2.0
                val px = COS18 * dx - sen * dy + w / 2.0; val py = sen * dx + COS18 * dy + h / 2.0
                lista += intArrayOf(k, arred(px - r.lado / 2.0), arred(py - r.lado / 2.0), r.lado, r.vizinhos)
            }
        }
        lista.sortWith { a, b -> var c = 0; for (i in 0 until 5) { if (a[i] != b[i]) { c = a[i].compareTo(b[i]); break } }; c }
        val grupos = ArrayList<MutableList<IntArray>>()
        for (c in lista) {
            var achou = false
            for (g in grupos) {
                val g0 = g[0]; val m = max(c[3], g0[3]).toDouble()
                val razao = c[3].toDouble() / g0[3]
                if (abs(c[1] + c[3] / 2.0 - g0[1] - g0[3] / 2.0) < 0.35 * m && abs(c[2] + c[3] / 2.0 - g0[2] - g0[3] / 2.0) < 0.35 * m &&
                    razao > 0.67 && razao < 1.5
                ) { g += c; achou = true; break }
            }
            if (!achou) grupos += mutableListOf(c)
        }
        return grupos.map { g ->
            var wt = 0.0; var sx = 0.0; var sy = 0.0; var sl = 0.0; var vm = 0; var normal = 0.0
            for (c in g) { wt += c[4]; sx += c[1].toDouble() * c[4]; sy += c[2].toDouble() * c[4]; sl += c[3].toDouble() * c[4]; vm = max(vm, c[4]); if (c[0] == 0) normal = 1.0 }
            Candidato(arred(sx / wt), arred(sy / wt), arred(sl / wt), vm, min(g.size, 4) / 4.0, normal)
        }
    }

    /** Quadrado do retrato padrão: rosto centralizado, cabelo e queixo dentro. [lado, rx0, ry0] */
    private fun recorte(w: Int, h: Int, x: Int, y: Int, lado: Int): DoubleArray {
        val lc = (lado * 1.9).coerceIn(w * 0.3, w.toDouble())
        val cx = x + lado / 2.0; val cy = y + lado * 0.45
        val rx0 = (cx - lc / 2).coerceIn(0.0, w - lc)
        val ry0 = (cy - lc / 2).coerceIn(0.0, max(0.0, h - lc))
        return doubleArrayOf(lc, rx0, ry0)
    }

    /** Medidas do rosto e do quadrado da capa (iguais às do servidor). */
    fun medir(px: IntArray, w: Int, h: Int, x: Int, y: Int, lado: Int, viz: Int, quadro: DoubleArray? = null): Medidas? {
        val s = max(1, lado / 24)
        var n = 0; var det = 0.0; var pele = 0; var faixaN = 0; var marca = 0; var bochN = 0; var rosa = 0; var brilhoN = 0
        val fy0 = y + lado * 0.25; val fy1 = y + lado * 0.62; val fx0 = x + lado * 0.12; val fx1 = x + lado * 0.88
        val by0 = y + lado * 0.55; val by1 = y + lado * 0.88
        var yy = y
        while (yy < y + lado) {
            if (yy >= 0 && yy + s < h) {
                var xx = x
                while (xx < x + lado) {
                    if (xx >= 0 && xx + s < w) {
                        val p = px[yy * w + xx]
                        val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                        val l = 0.299 * r + 0.587 * g + 0.114 * b
                        val ld = lum(px[yy * w + xx + s]); val lb = lum(px[(yy + s) * w + xx])
                        det += abs(l - ld) + abs(l - lb); n++
                        val ehP = ehPele(r, g, b); if (ehP) pele++
                        if (yy >= fy0 && yy < fy1 && xx >= fx0 && xx < fx1) {
                            faixaN++
                            if (!ehP && (l < 80 || max(r, max(g, b)) - min(r, min(g, b)) > 90)) marca++
                            if ((l > 225 && (ld < 90 || lb < 90)) || (l < 90 && (ld > 225 || lb > 225))) brilhoN++
                        }
                        if (yy >= by0 && yy < by1 && ((xx >= x + lado * 0.08 && xx < x + lado * 0.42) || (xx >= x + lado * 0.58 && xx < x + lado * 0.92))) {
                            bochN++
                            if (r >= 150 && r - g >= 45 && r - b >= 25 && l >= 110 && l <= 235) rosa++
                        }
                    }
                    xx += s
                }
            }
            yy += s
        }
        if (n == 0) return null
        val q = quadro ?: recorte(w, h, x, y, lado)
        val lc = q[0]; val sc = max(1, lc.toInt() / 30)
        var branco = 0; var fora = 0; var preto = 0; var m = 0; var somaL = 0.0
        var ya = q[2].toInt()
        while (ya < (q[2] + lc).toInt()) {
            if (ya >= 0 && ya + sc < h) {
                var xa = q[1].toInt()
                while (xa < (q[1] + lc).toInt()) {
                    if (xa >= 0 && xa + sc < w) {
                        val l = lum(px[ya * w + xa])
                        if (!(ya >= y && ya < y + lado && xa >= x && xa < x + lado)) { fora++; if (l > 235) branco++ }
                        if (l < 18) preto++
                        somaL += l; m++
                    }
                    xa += sc
                }
            }
            ya += sc
        }
        return Medidas(
            rel = lado.toDouble() / w, viz = viz, detalhe = det / n, pele = pele.toDouble() / n, olhos = marca.toDouble() / max(1, faixaN),
            rubor = rosa.toDouble() / max(1, bochN), brilho = brilhoN.toDouble() / max(1, faixaN),
            branco = if (fora > 0) branco.toDouble() / fora else 0.0, preto = if (m > 0) preto.toDouble() / m else 0.0,
            media = if (m > 0) somaL / m else 128.0,
        )
    }

    /** 0 a 1: bochechas coradas + olhos grandes e brilhantes (expressão fofa). */
    fun fofura(m: Medidas) = 0.6 * min(1.0, m.rubor / 0.12) + 0.4 * min(1.0, m.brilho / 0.12)

    fun notaRetrato(m: Medidas): Double {
        val nOlhos = if (m.olhos <= 0.5) min(1.0, m.olhos / 0.3) else max(0.0, 1.0 - (m.olhos - 0.5) * 3.0)
        var nota = 10.0 + 4.0 * (min(m.rel, 0.6) / 0.6) + 1.5 * min(1.0, ln(1.0 + m.viz) / ln(16.0)) +
            min(1.0, m.detalhe / 60.0) + 1.8 * exp(-((m.pele - 0.45) / 0.3).let { it * it }) + 1.5 * nOlhos + 1.5 * fofura(m)
        nota -= 3.0 * max(0.0, m.branco - 0.35) + 4.0 * max(0.0, m.preto - 0.3)
        if (m.media < 55) nota -= (55 - m.media) / 20.0
        if (m.rel < 0.18) nota -= 1.5
        if (m.viz <= 5) nota -= 0.8
        if (m.pele < 0.12 && m.viz < 8) nota -= 3.5
        return nota
    }

    /** Rosto reduzido a 24×24 (média de blocos inteiros, pela imagem integral). [r,g,b] por célula; null se pequeno demais. */
    private fun grade24(px: IntArray, w: Int, h: Int, x: Int, y: Int, lado: Int): DoubleArray? {
        val x0 = max(0, x); val y0 = max(0, y); val x1 = min(w, x + lado); val y1 = min(h, y + lado)
        if (x1 - x0 < 24 || y1 - y0 < 24) return null
        val hh = y1 - y0; val ww = x1 - x0; val iw = ww + 1
        val ii = Array(3) { DoubleArray(iw * (hh + 1)) }
        for (c in 0 until 3) {
            val sh = 16 - 8 * c
            val ic = ii[c]
            for (yy in 0 until hh) {
                var lin = 0.0
                for (xx in 0 until ww) { lin += (px[(y0 + yy) * w + x0 + xx] shr sh) and 255; ic[(yy + 1) * iw + xx + 1] = ic[yy * iw + xx + 1] + lin }
            }
        }
        val out = DoubleArray(24 * 24 * 3)
        for (i in 0 until 24) {
            val a = i * hh / 24; val b = (i + 1) * hh / 24
            for (j in 0 until 24) {
                val c0 = j * ww / 24; val d = (j + 1) * ww / 24; val area = ((b - a) * (d - c0)).toDouble()
                for (c in 0 until 3) { val ic = ii[c]; out[(i * 24 + j) * 3 + c] = (ic[b * iw + d] - ic[a * iw + d] - ic[b * iw + c0] + ic[a * iw + c0]) / area }
            }
        }
        return out
    }

    /** 0 a 1: chance de ser rosto de verdade (verificador). */
    private fun chanceRosto(m: Medidas, q: DoubleArray, c: Candidato, w: Int): Double {
        fun l(i: Int, j: Int): Double { val k = (i * 24 + j) * 3; return 0.299 * q[k] + 0.587 * q[k + 1] + 0.114 * q[k + 2] }
        fun s(i: Int, j: Int): Double { val k = (i * 24 + j) * 3; return max(q[k], max(q[k + 1], q[k + 2])) - min(q[k], min(q[k + 1], q[k + 2])) }
        var cor = 0; var n = 0; var s1 = 0.0; var s2 = 0.0
        for (i in 6 until 20) for (j in 5 until 19) { n++; if (s(i, j) >= 18 && l(i, j) > 60) cor++ }
        for (i in 0 until 6) for (j in 3 until 21) s1 += l(i, j)
        for (i in 6 until 15) for (j in 3 until 21) s2 += l(i, j)
        var z = PESO_B
        z += 1.6023 * m.olhos
        z += 4.8958 * (m.detalhe / 60.0)
        z += 1.5441 * m.branco
        z += -3.1813 * (m.media / 255.0)
        z += 2.9408 * m.rubor
        z += -13.0552 * m.brilho
        z += 3.9519 * (ln(1.0 + m.viz) / ln(16.0))
        z += 4.341 * (c.lado.toDouble() / w)
        z += 2.0474 * (cor.toDouble() / n)
        z += -2.7213 * ((s1 / 108.0 - s2 / 162.0) / 255.0)
        z += 3.0669 * c.acordo
        z += 0.364 * c.normal
        return 1.0 / (1.0 + exp(-z))
    }

    /** O que no quadrado não é o retrato: [branco liso fora do rosto, linhas/colunas lisas, atravessa vão entre quadrinhos (0/1)]. */
    private fun sujeira(px: IntArray, w: Int, h: Int, x0: Double, y0: Double, S: Double, x: Int, y: Int, lado: Int): DoubleArray {
        val s = S / 30.0
        val ys = IntArray(30) { k -> (y0 + (k + 0.5) * s).toInt().coerceIn(0, h - 1) }
        val xs = IntArray(30) { k -> (x0 + (k + 0.5) * s).toInt().coerceIn(0, w - 1) }
        var branco = 0; var fora = 0; val lin = IntArray(30); val col = IntArray(30)
        for (a in 0 until 30) for (b in 0 until 30) {
            val p = px[ys[a] * w + xs[b]]
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val bl = p and 255
            val l = 0.299 * r + 0.587 * g + 0.114 * bl; val sat = max(r, max(g, bl)) - min(r, min(g, bl))
            val claro = l > 238 && sat < 14; val liso = claro || l < 16
            val dentro = ys[a] >= y && ys[a] < y + lado && xs[b] >= x && xs[b] < x + lado
            if (!dentro) { fora++; if (claro) branco++ }
            if (liso) { lin[a]++; col[b]++ }
        }
        var lisas = 0; var corte = 0
        for (v in arrayOf(lin, col)) {
            val idx = ArrayList<Int>(); val cheias = ArrayList<Int>()
            for (k in 0 until 30) { if (v[k] > 27) { idx += k; lisas++ } else cheias += k }
            if (idx.isNotEmpty() && cheias.isNotEmpty()) { val mn = cheias.minOrNull()!!; val mx = cheias.maxOrNull()!!; if (idx.any { it > mn && it < mx }) corte = 1 }
        }
        return doubleArrayOf(if (fora > 0) branco.toDouble() / fora else 0.0, lisas / 60.0, corte.toDouble())
    }

    /** O quadrado com menos balão/margem/borda de quadro, sem cortar o rosto. [S, x0, y0, branco, lisas, corte] */
    private fun melhorQuadro(px: IntArray, w: Int, h: Int, x: Int, y: Int, lado: Int): DoubleArray {
        val cx = x + lado / 2.0; val cy = y + lado * 0.45
        var melhor: DoubleArray? = null; var melhorN = 0.0
        for (k in TAMANHOS) {
            val S = min(max(lado * k, w * 0.3), w.toDouble())
            for (dy in DESL) for (dx in DESL) {
                val x0 = min(max(cx + dx * lado - S / 2.0, 0.0), w - S)
                val y0 = min(max(cy + dy * lado - S / 2.0, 0.0), max(0.0, h - S))
                val fol = 0.04 * S
                if (x < x0 + fol - 0.1 * lado || x + lado > x0 + S - fol + 0.1 * lado || y < y0 + fol - 0.15 * lado || y + lado > y0 + S - fol + 0.1 * lado) continue
                val u = sujeira(px, w, h, x0, y0, S, x, y, lado)
                val ax = (x0 + S / 2.0 - cx) / lado; val ay = (y0 + S / 2.0 - cy) / lado
                val n = -4.0 * u[0] - 6.0 * u[1] - 2.5 * u[2] - 0.8 * sqrt(ax * ax + ay * ay) - 0.6 * abs(k - 1.9)
                if (melhor == null || n > melhorN) { melhorN = n; melhor = doubleArrayOf(S, x0, y0, u[0], u[1], u[2]) }
            }
        }
        if (melhor != null) return melhor
        val q = recorte(w, h, x, y, lado)
        val u = sujeira(px, w, h, q[1], q[2], q[0], x, y, lado)
        return doubleArrayOf(q[0], q[1], q[2], u[0], u[1], u[2])
    }

    fun enquadrar(w: Int, h: Int, quadro: DoubleArray): Enquadramento {
        val S = quadro[0]; val cx = quadro[1] + S / 2.0; val cy = quadro[2] + S / 2.0
        val zoom = (S / w).coerceIn(0.3, 1.0)
        val topo = (cy - w / 2.0).coerceIn(0.0, max(0.0, (h - w).toDouble()))
        var fx = 0.5; var fy = 0.5
        if (zoom < 0.999) {
            fx = ((cx / w - zoom / 2) / (1 - zoom)).coerceIn(0.0, 1.0)
            fy = (((cy - topo) / w - zoom / 2) / (1 - zoom)).coerceIn(0.0, 1.0)
        }
        return Enquadramento(topo / max(1.0, (h - w).toDouble()), fx, fy, zoom)
    }

    /** Rostos da página com nota de retrato e o quadrado escolhido, do melhor para o pior. */
    fun rostosDaPagina(px: IntArray, cinza: IntArray, w: Int, h: Int): List<Achado> {
        if (h <= w) return emptyList()
        val achados = ArrayList<Achado>()
        for (c in candidatos(cinza, w, h)) {
            val m = medir(px, w, h, c.x, c.y, c.lado, c.vizinhos) ?: continue
            val q = grade24(px, w, h, c.x, c.y, c.lado) ?: continue
            val chance = chanceRosto(m, q, c, w)
            if (chance < CHANCE_MIN) continue
            val u = melhorQuadro(px, w, h, c.x, c.y, c.lado)
            val quadro = doubleArrayOf(u[0], u[1], u[2])
            val m2 = medir(px, w, h, c.x, c.y, c.lado, c.vizinhos, quadro) ?: continue
            // capa limpa: sem balão/margem e sem atravessar o vão entre quadrinhos vale mais; rosto saindo da página perde
            var nota = notaRetrato(m2) + 4.0 * (chance - 0.5) - 4.0 * max(0.0, u[3] - 0.15) - 6.0 * u[4] - 2.5 * u[5]
            val fx = (min(w, c.x + c.lado) - max(0, c.x)).toDouble() / c.lado
            val fy = (min(h, c.y + c.lado) - max(0, c.y)).toDouble() / c.lado
            nota -= 6.0 * (1.0 - max(0.0, fx) * max(0.0, fy))
            achados += Achado(c.x, c.y, c.lado, chance, nota, fofura(m2), quadro)
        }
        return achados.sortedByDescending { it.nota }
    }
}
