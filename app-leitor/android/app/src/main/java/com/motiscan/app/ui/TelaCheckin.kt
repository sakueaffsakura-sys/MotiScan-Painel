package com.motiscan.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.motiscan.app.R
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.msgErro
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.OffsetDateTime

// cores tiradas da imagem do check-in
private val CkTopo = Color(0xFF281435)
private val CkHeroi = Color(0xFF2B133D)
private val CkFundo = Color(0xFF1F0A2F)
private val CkCartao = Color(0xFF301A41)
private val CkBorda = Color(0xFF452A5A)
private val CkLilas = Color(0xFFDD8BF6)
private val CkSelo = Color(0xFFCA64F0)
private val CkTitulo = Color(0xFFC77DFF)
private val CkTexto = Color(0xFFE8DAF2)
private val CkOuro = Color(0xFFF5B25A)

private val GEMAS_DIA = listOf(
    R.drawable.checkin_gema1, R.drawable.checkin_gema2, R.drawable.checkin_gema3,
    R.drawable.checkin_gema4, R.drawable.checkin_gema5, R.drawable.checkin_gema6,
)

@Composable
fun TelaCheckin(nav: NavController) {
    val escopo = rememberCoroutineScope()
    var ocupado by remember { mutableStateOf(false) }
    var ganhou by remember { mutableStateOf<Pair<Int, Int>?>(null) } // dia, gemas
    var restante by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { Estado.atualizarCheckin() }
    val ck = Estado.checkin
    val premios = ck?.premios?.takeIf { it.size >= 7 } ?: listOf(50, 100, 150, 200, 250, 300, 500)
    val feitos = ck?.feitos ?: 0
    val pode = ck?.pode == true && ck.ativo

    // contagem até o próximo check-in (corrige o relógio do celular pelo do servidor)
    LaunchedEffect(ck) {
        if (ck == null || ck.pode) return@LaunchedEffect
        val prox = ck.proximo_em ?: return@LaunchedEffect
        val alvo = runCatching { OffsetDateTime.parse(prox).toInstant().toEpochMilli() }.getOrNull() ?: return@LaunchedEffect
        val desvio = runCatching { OffsetDateTime.parse(ck.agora).toInstant().toEpochMilli() - System.currentTimeMillis() }.getOrDefault(0L)
        while (true) {
            restante = alvo - (System.currentTimeMillis() + desvio)
            if (restante <= 0) { Estado.atualizarCheckin(); break }
            delay(1000)
        }
    }

    fun coletar() {
        if (ocupado) return
        if (!Estado.exigirLogin("Entre na sua conta para fazer o check-in e ganhar gemas.")) return
        ocupado = true
        escopo.launch {
            try {
                val r = com.motiscan.app.dados.Repo.fazerCheckin()
                Estado.checkin = r.estado
                Estado.gemas = r.saldo
                com.motiscan.app.dados.Prefs.texto("checkin_proximo", r.estado.proximo_em)
                ganhou = r.dia to r.ganho
                delay(2200); ganhou = null
            } catch (e: Exception) {
                Estado.avisar(msgErro(e)); Estado.atualizarCheckin()
            } finally { ocupado = false }
        }
    }

    Box(Modifier.fillMaxSize().background(CkFundo)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // topo: voltar + mochi + MotiScan + galho de sakura
            Box(Modifier.fillMaxWidth().background(CkTopo).statusBarsPadding().height(46.dp)) {
                Imagem(R.drawable.checkin_sakura, Modifier.align(Alignment.TopEnd).width(143.dp).height(43.dp), escala = ContentScale.Crop)
                Row(Modifier.align(Alignment.CenterStart).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).border(1.dp, Color(0xFF6A4A7E), CircleShape).toque { nav.popBackStack() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Voltar", Modifier.size(19.dp), tint = Color.White) }
                    Imagem(R.drawable.mochi_almofada, Modifier.padding(start = 12.dp).size(width = 42.dp, height = 30.dp), escala = ContentScale.Fit)
                    Text(
                        buildAnnotatedString { append("Moti"); withStyle(SpanStyle(color = Color(0xFFFF8FD0))) { append("Scan") } },
                        Modifier.padding(start = 8.dp), fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Color.White,
                    )
                }
            }
            // herói: mochi na almofada + "Check-in Diário"
            Box(Modifier.fillMaxWidth().height(113.dp).background(CkHeroi)) {
                Petalas()
                Imagem(R.drawable.mochi_almofada, Modifier.align(Alignment.BottomStart).offset(x = (-6).dp, y = 6.dp).size(width = 172.dp, height = 122.dp), escala = ContentScale.Fit)
                Column(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).width(170.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.EventAvailable, null, Modifier.size(40.dp), tint = CkTitulo)
                        Column(Modifier.padding(start = 6.dp)) {
                            Text("Check-in", fontSize = 25.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                            Text("Diário", fontSize = 25.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold, color = CkTitulo)
                        }
                    }
                    Text(
                        "Entre todos os dias e ganhe gemas especiais!", Modifier.padding(top = 6.dp),
                        fontSize = 11.5.sp, lineHeight = 14.sp, color = CkTexto,
                    )
                    Canvas(Modifier.padding(top = 4.dp, start = 26.dp).width(74.dp).height(6.dp)) {
                        drawArc(CkTitulo, 200f, 140f, false, Offset(0f, 0f), Size(size.width, size.height * 3),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    }
                }
            }
            // grade dos dias
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(CkFundo).padding(horizontal = 12.dp, vertical = 14.dp),
            ) {
                for (linha in 0..1) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (col in 0..2) {
                            val d = linha * 3 + col + 1
                            CartaoDia(d, premios[d - 1], feito = d <= feitos, hoje = pode && d == feitos + 1, Modifier.weight(1f)) { if (pode && d == feitos + 1) coletar() }
                        }
                    }
                }
                CartaoDia7(premios[6], feito = feitos >= 7, hoje = pode && feitos == 6) { if (pode && feitos == 6) coletar() }

                // botão principal
                Spacer(Modifier.height(16.dp))
                val texto = when {
                    ck?.ativo == false -> "Check-in desligado"
                    !Estado.logado -> "Entrar para coletar"
                    pode -> "Coletar +${milhar(premios[feitos.coerceIn(0, 6)])} Gemas"
                    else -> "Check-in Realizado!"
                }
                Box(
                    Modifier.align(Alignment.CenterHorizontally).width(276.dp).height(44.dp).clip(RoundedCornerShape(22.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFFA75AD8), Color(0xFF8A3FBE))))
                        .border(1.5.dp, Color(0xFFC98AF0), RoundedCornerShape(22.dp))
                        .toque { if (!Estado.logado) Estado.pedirLogin("entrar", "Entre para coletar suas gemas do check-in.") else if (pode) coletar() },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (pode) Icons.Outlined.Redeem else Icons.Filled.Check, null, Modifier.size(24.dp), tint = Color.White)
                        Text("  $texto", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
                if (!pode && restante > 0) Text(
                    "Próximo check-in em ${formatarTempo(restante)}", Modifier.fillMaxWidth().padding(top = 8.dp),
                    fontSize = 12.sp, color = Color(0xFFB9A7C8), textAlign = TextAlign.Center,
                )
                // sequência
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.align(Alignment.CenterHorizontally).width(314.dp).height(42.dp).clip(RoundedCornerShape(21.dp)).background(Color(0xFF2C183C))
                        .border(1.dp, Color(0xFF4A2A5E), RoundedCornerShape(21.dp)),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(24.dp), tint = Color(0xFFD9A8F5))
                    Text("   Sequência atual:   ", fontSize = 14.sp, color = CkTexto)
                    val seq = ck?.sequencia ?: 0
                    Text("$seq ${if (seq == 1) "dia" else "dias"} ", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Icon(Icons.Filled.LocalFireDepartment, null, Modifier.size(20.dp), tint = Color(0xFFFF6FC8))
                }
                Spacer(Modifier.height(24.dp))
                Box(Modifier.navigationBarsPadding())
            }
        }

        // animação ao coletar
        AnimatedVisibility(ganhou != null, Modifier.align(Alignment.Center), enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut()) {
            val (dia, qtd) = ganhou ?: (1 to 0)
            Column(
                Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xF02B133D)).border(1.5.dp, CkLilas, RoundedCornerShape(20.dp))
                    .padding(horizontal = 34.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Imagem(if (dia >= 7) R.drawable.checkin_bau else GEMAS_DIA[(dia - 1).coerceIn(0, 5)], Modifier.size(width = 130.dp, height = 80.dp), escala = ContentScale.Fit)
                Text("+${milhar(qtd)} Gemas!", Modifier.padding(top = 8.dp), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Text("Dia $dia coletado 💜", fontSize = 13.sp, color = CkTexto)
            }
        }
    }
}

@Composable
private fun CartaoDia(dia: Int, gemas: Int, feito: Boolean, hoje: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val brilho = if (hoje) rememberInfiniteTransition(label = "hoje").animateFloat(0.45f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "b").value else 1f
    val borda = when { feito -> CkLilas; hoje -> CkLilas.copy(alpha = brilho); else -> CkBorda }
    Box(
        modifier.height(80.dp).clip(RoundedCornerShape(13.dp)).background(CkCartao)
            .border(if (feito || hoje) 2.dp else 1.dp, borda, RoundedCornerShape(13.dp)).toque(onClick),
    ) {
        Column(Modifier.fillMaxSize().padding(top = 6.dp, bottom = 7.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
            Text("Dia $dia", fontSize = 13.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, color = CkTexto)
            Imagem(GEMAS_DIA[dia - 1], Modifier.height(30.dp).width(60.dp).scale(if (hoje) 0.92f + 0.08f * brilho else 1f), escala = ContentScale.Fit)
            Text("+${milhar(gemas)} Gemas", fontSize = 12.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        if (feito) SeloFeito(Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun SeloFeito(modifier: Modifier) {
    Box(
        modifier.size(width = 24.dp, height = 22.dp).background(CkSelo, RoundedCornerShape(topEnd = 12.dp, bottomStart = 10.dp)),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = Color.White) }
}

@Composable
private fun CartaoDia7(gemas: Int, feito: Boolean, hoje: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(90.dp).clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF2C1530), Color(0xFF3A1C3F), Color(0xFF4A2048))))
            .border(2.dp, Brush.horizontalGradient(listOf(Color(0xFFE9A350), CkOuro, Color(0xFFF9D27E))), RoundedCornerShape(14.dp))
            .toque(onClick),
    ) {
        Column(Modifier.align(Alignment.CenterStart).padding(start = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Spa, null, Modifier.size(16.dp).rotate(-30f), tint = CkOuro)
                Text("  Dia 7  ", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Icon(Icons.Outlined.Spa, null, Modifier.size(16.dp).rotate(30f), tint = CkOuro)
            }
            Text("Recompensa\nEspecial", fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, color = CkOuro, textAlign = TextAlign.Center)
            Text("+${milhar(gemas)} Gemas", Modifier.padding(top = 2.dp), fontSize = 10.5.sp, color = Color.White)
        }
        Imagem(R.drawable.checkin_bau, Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(width = 148.dp, height = 84.dp), escala = ContentScale.Fit)
        if (feito) SeloFeito(Modifier.align(Alignment.TopEnd))
        if (hoje) Text(
            "HOJE", Modifier.align(Alignment.TopEnd).padding(8.dp).background(CkOuro, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp),
            fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF3A1C3F),
        )
    }
}

/** Pétalas de sakura espalhadas no fundo. */
@Composable
private fun Petalas() {
    Canvas(Modifier.fillMaxSize()) {
        val pts = listOf(0.08f to 0.15f, 0.93f to 0.82f, 0.55f to 0.08f, 0.78f to 0.12f)
        pts.forEachIndexed { i, (x, y) ->
            rotate(35f * i + 20f, Offset(size.width * x, size.height * y)) {
                drawOval(Color(0xFFF7A8D2), Offset(size.width * x - 7.dp.toPx(), size.height * y - 4.dp.toPx()), Size(14.dp.toPx(), 8.dp.toPx()))
            }
        }
    }
}

private fun formatarTempo(ms: Long): String {
    val s = ms / 1000
    return String.format("%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
}

@Suppress("unused")
private val semUso = Instant.EPOCH
