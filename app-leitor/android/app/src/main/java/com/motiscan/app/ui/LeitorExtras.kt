package com.motiscan.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessLow
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motiscan.app.dados.Prefs

/** Ajustes do leitor, guardados no aparelho. */
object AjustesLeitor {
    /** 0 = normal … 0.75 = bem escuro (modo noturno) */
    var escurecer by mutableFloatStateOf(0f)
    /** 1 a 5: velocidade da rolagem automática */
    var velocidade by mutableIntStateOf(2)
    var telaLigada by mutableStateOf(true)
    var toqueDuplo by mutableStateOf(true)
    private var lido = false

    fun carregar() {
        if (lido) return
        lido = true
        escurecer = Prefs.texto("leitor_escurecer")?.toFloatOrNull() ?: 0f
        velocidade = Prefs.texto("leitor_velocidade")?.toIntOrNull() ?: 2
        telaLigada = Prefs.texto("leitor_tela_ligada") != "false"
        toqueDuplo = Prefs.texto("leitor_toque_duplo") != "false"
    }

    fun salvar() {
        Prefs.texto("leitor_escurecer", escurecer.toString())
        Prefs.texto("leitor_velocidade", velocidade.toString())
        Prefs.texto("leitor_tela_ligada", telaLigada.toString())
        Prefs.texto("leitor_toque_duplo", toqueDuplo.toString())
    }

    /** pixels por quadro (~60 por segundo) da rolagem automática */
    fun pixelsPorQuadro(): Float = when (velocidade) { 1 -> 1.2f; 2 -> 2.2f; 3 -> 3.5f; 4 -> 5f; else -> 7f }
}

/** Estado do zoom com pinça (1x a 3x) e o deslocamento para os lados. */
class ZoomLeitor {
    var escala by mutableFloatStateOf(1f)
    var deslocX by mutableFloatStateOf(0f)
    fun reset() { escala = 1f; deslocX = 0f }
}

/**
 * Pinça com dois dedos amplia a página; com zoom, um dedo arrasta para os lados.
 * A rolagem para cima e para baixo continua com a lista (não briga com o zoom).
 */
fun Modifier.zoomDePinca(z: ZoomLeitor, largura: () -> Float): Modifier = pointerInput(z) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val dedos = ev.changes.count { it.pressed }
            val limite = { (z.escala - 1f) * largura() / 2f }
            if (dedos >= 2) {
                z.escala = (z.escala * ev.calculateZoom()).coerceIn(1f, 3f)
                z.deslocX = (z.deslocX + ev.calculatePan().x).coerceIn(-limite(), limite())
                ev.changes.forEach { if (it.positionChanged()) it.consume() }
            } else if (z.escala > 1.01f) {
                // com zoom: o movimento para os lados mexe a página; o vertical segue para a lista
                z.deslocX = (z.deslocX + ev.calculatePan().x).coerceIn(-limite(), limite())
            }
            if (z.escala <= 1.01f) z.deslocX = 0f
        } while (ev.changes.any { it.pressed })
    }
}

/** Barra "12 / 40" com o controle deslizante para pular de página. */
@Composable
fun PularPagina(atual: Int, total: Int, aoIr: (Int) -> Unit) {
    if (total <= 1) return
    var arrastando by androidx.compose.runtime.remember { mutableStateOf<Float?>(null) }
    val mostrado = ((arrastando ?: atual.toFloat()).toInt() + 1).coerceIn(1, total)
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$mostrado", Modifier.width(30.dp), fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
        Slider(
            value = (arrastando ?: atual.toFloat()).coerceIn(0f, (total - 1).toFloat()),
            onValueChange = { arrastando = it },
            onValueChangeFinished = { arrastando?.let { aoIr(it.toInt()) }; arrastando = null },
            valueRange = 0f..(total - 1).toFloat(),
            modifier = Modifier.weight(1f).height(28.dp),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Rosa, inactiveTrackColor = Color(0xFF3A3540)),
        )
        Text("$total", Modifier.width(30.dp), fontSize = 12.sp, color = Color(0xFFB9AEB6), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

/** Folha "Ajustes de leitura": modo noturno, rolagem automática, tela ligada e toque duplo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaAjustesLeitor(fechar: () -> Unit) {
    ModalBottomSheet(onDismissRequest = { AjustesLeitor.salvar(); fechar() }, containerColor = Color(0xFF1F2027), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 26.dp).barraNavegacao()) {
            Text("Ajustes de leitura", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(18.dp))

            // modo noturno (escurece as páginas)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.BrightnessMedium, null, Modifier.size(20.dp), tint = Color.White)
                Text("  Modo noturno", Modifier.weight(1f), fontSize = 14.5.sp, color = Color.White)
                Text(if (AjustesLeitor.escurecer < 0.02f) "Desligado" else "${(AjustesLeitor.escurecer * 100 / 0.75f).toInt()}%", fontSize = 12.5.sp, color = Color(0xFFB9AEB6))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.LightMode, null, Modifier.size(16.dp), tint = Color(0xFFB9AEB6))
                Slider(
                    value = AjustesLeitor.escurecer, onValueChange = { AjustesLeitor.escurecer = it }, valueRange = 0f..0.75f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Rosa, inactiveTrackColor = Color(0xFF3A3540)),
                )
                Icon(Icons.Outlined.BrightnessLow, null, Modifier.size(16.dp), tint = Color(0xFFB9AEB6))
            }
            Spacer(Modifier.height(14.dp))

            // velocidade da rolagem automática
            Text("Velocidade da rolagem automática", fontSize = 14.5.sp, color = Color.White)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..5).forEach { v ->
                    val sel = AjustesLeitor.velocidade == v
                    Box(
                        Modifier.size(width = 48.dp, height = 34.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Rosa else Color(0xFF2B2C35)).toque { AjustesLeitor.velocidade = v },
                        contentAlignment = Alignment.Center,
                    ) { Text("${v}x", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
                }
            }
            Spacer(Modifier.height(18.dp))
            ChaveAjuste("Manter a tela ligada enquanto leio", AjustesLeitor.telaLigada) { AjustesLeitor.telaLigada = it }
            ChaveAjuste("Toque duplo para ampliar", AjustesLeitor.toqueDuplo) { AjustesLeitor.toqueDuplo = it }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ZoomIn, null, Modifier.size(16.dp), tint = Color(0xFF8E8A93))
                Text("  Dica: use dois dedos para ampliar a página.", fontSize = 12.sp, color = Color(0xFF8E8A93))
            }
        }
    }
}

@Composable
private fun ChaveAjuste(texto: String, ligado: Boolean, aoMudar: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(46.dp).toque { aoMudar(!ligado) }, verticalAlignment = Alignment.CenterVertically) {
        Text(texto, Modifier.weight(1f), fontSize = 14.5.sp, color = Color.White)
        Box(Modifier.width(40.dp).height(23.dp).clip(RoundedCornerShape(12.dp)).background(if (ligado) Rosa else Color(0xFF34323A))) {
            Box(Modifier.padding(3.dp).size(17.dp).align(if (ligado) Alignment.CenterEnd else Alignment.CenterStart).background(Color.White, CircleShape))
        }
    }
}
