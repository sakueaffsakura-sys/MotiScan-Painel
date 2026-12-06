package com.motiscan.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Repo

/** Primeira tela: mural de capas, logo e opções de entrada. */
@Composable
fun TelaEntrada(aoExplorar: () -> Unit) {
    var capas by remember { mutableStateOf(Repo.muralGuardado("entrada")) }
    LaunchedEffect(Unit) {
        val novas = runCatching { Repo.capasMural() }.getOrDefault(emptyList())
        if (novas.isNotEmpty()) { if (novas != capas) capas = novas; Repo.guardarMural("entrada", novas) }
    }
    val anim = rememberInfiniteTransition(label = "mural")
    val desloca by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(40000, easing = LinearEasing), RepeatMode.Reverse), label = "desloca")

    Box(Modifier.fillMaxSize().background(Fundo).toque { }) {
        // mural de capas com tom roxo
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp).graphicsLayer { translationY = -desloca * 600f - 60f; rotationZ = -3f },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (col in 0..2) {
                Column(Modifier.weight(1f).offset(y = if (col == 1) 46.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in 0..6) {
                        val url = if (capas.isEmpty()) null else capas[(i * 3 + col) % capas.size]
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(0.9f).clip(RoundedCornerShape(10.dp))
                                .border(1.5.dp, Color(0x99A070FF), RoundedCornerShape(10.dp)).background(Color(0xFF2A1A3A)),
                        ) {
                            if (url != null) Imagem(url, Modifier.fillMaxSize())
                            Box(Modifier.fillMaxSize().background(Color(0x664A2A9C)))
                        }
                    }
                }
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0x10000000), 0.36f to Color(0x990B0509), 0.5f to Color(0xF00B0509), 0.58f to Fundo),
            ),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().barraNavegacao().padding(horizontal = 15.dp).padding(bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MochiLogo(Modifier.size(96.dp).offset(y = 16.dp))
            Text(
                "MotiScan", fontFamily = Dancing, fontSize = 54.sp, fontWeight = FontWeight.Bold, color = Color.White,
                style = TextStyle(shadow = Shadow(Color(0xFFFF5FB0), blurRadius = 28f)),
            )
            Text("Mangás, manhwas e manhuas\nem um só lugar", fontSize = 16.5.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, lineHeight = 22.sp)
            Spacer(Modifier.height(34.dp))
            BotaoEntrada(Icons.Outlined.Email, "Continuar com e-mail") { Estado.pedirLogin("entrar") }
            Spacer(Modifier.height(8.dp))
            BotaoEntrada(Icons.Outlined.PersonAdd, "Criar uma conta") { Estado.pedirLogin("criar") }
            Spacer(Modifier.height(14.dp))
            Ou()
            Spacer(Modifier.height(20.dp))
            Row(Modifier.toque(aoExplorar), verticalAlignment = Alignment.CenterVertically) {
                Text("Explorar primeiro, entrar depois", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(24.dp))
            }
            Spacer(Modifier.height(44.dp))
            Text(
                buildAnnotatedString {
                    append("Ao criar uma conta, eu concordo com os ")
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append("Termos de Uso") }
                    append("\ne a ")
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append("Política de Privacidade") }
                    append(" da MotiScan")
                },
                fontSize = 12.5.sp, color = Mudo, textAlign = TextAlign.Center, lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun BotaoEntrada(icone: androidx.compose.ui.graphics.vector.ImageVector, texto: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(49.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF3B3A44)).toque(onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icone, null, Modifier.size(20.dp), tint = Rosa2)
        Spacer(Modifier.size(10.dp))
        Text(texto, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
