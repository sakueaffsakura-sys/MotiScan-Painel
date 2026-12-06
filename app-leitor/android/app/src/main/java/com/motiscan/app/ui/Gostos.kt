package com.motiscan.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.motiscan.app.dados.AvisoDia
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.GostoOpcao
import com.motiscan.app.dados.Prefs
import com.motiscan.app.dados.Repo
import kotlinx.coroutines.launch

/**
 * "Do que você gosta?": a pessoa marca os gêneros. 1 toque = 💖 amo, 2 toques = 🚫 não curto, 3 toques = tanto faz.
 * O algoritmo de recomendação usa isso na hora (e esconde de vez os gêneros marcados como "não curto").
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FolhaGostos(fechar: (salvou: Boolean) -> Unit) {
    val escopo = rememberCoroutineScope()
    var opcoes by remember { mutableStateOf<List<GostoOpcao>?>(null) }
    val escolha = remember { mutableStateMapOf<Long, Int>() }
    var salvando by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val l = runCatching { Repo.gostosOpcoes() }.getOrDefault(emptyList())
        l.forEach { if (it.escolha != 0) escolha[it.id] = it.escolha }
        opcoes = l
    }
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { fechar(false) }, sheetState = estado, containerColor = Color(0xFF1F2027), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).barraNavegacao()) {
            Text("Do que você gosta? 💖", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                "Toque uma vez para 💖 amo, duas para 🚫 não curto. Suas sugestões e notificações passam a seguir isso.",
                Modifier.padding(top = 4.dp, bottom = 14.dp), fontSize = 13.sp, lineHeight = 18.sp, color = MudoClaro,
            )
            val lista = opcoes
            if (lista == null) Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) { Carregando() }
            else FlowRow(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                lista.forEach { g ->
                    val e = escolha[g.id] ?: 0
                    val fundo by animateColorAsState(
                        when (e) { 1 -> Color(0xFFFF4FA3); -1 -> Color(0xFF2A2830); else -> Color(0xFF26242B) }, tween(180), label = "gosto",
                    )
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(fundo)
                            .border(1.dp, if (e == 0) Color(0xFF3A3741) else Color.Transparent, RoundedCornerShape(50))
                            .toque { escolha[g.id] = when (e) { 0 -> 1; 1 -> -1; else -> 0 } }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (e != 0) Text(if (e == 1) "💖 " else "🚫 ", fontSize = 13.sp)
                        Text(
                            g.nome.replaceFirstChar { it.uppercase() }, fontSize = 14.sp,
                            fontWeight = if (e == 1) FontWeight.SemiBold else FontWeight.Normal,
                            color = when (e) { 1 -> Color.White; -1 -> Color(0xFF8E8A93); else -> Color(0xFFE4E0E6) },
                            textDecoration = if (e == -1) TextDecoration.LineThrough else null,
                        )
                    }
                }
            }
            val amo = escolha.values.count { it == 1 }
            val nao = escolha.values.count { it == -1 }
            Text(
                when {
                    amo == 0 && nao == 0 -> "Escolha pelo menos 3 para começar"
                    else -> "$amo que você ama" + if (nao > 0) " · $nao que você não curte" else ""
                },
                Modifier.padding(top = 14.dp), fontSize = 12.5.sp, color = MudoClaro,
            )
            Box(
                Modifier.padding(top = 10.dp, bottom = 16.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp))
                    .background(if (amo + nao > 0) Brush.horizontalGradient(listOf(Color(0xFFFF5BC0), Color(0xFFB463E8))) else Brush.horizontalGradient(listOf(Color(0xFF3A3741), Color(0xFF3A3741))))
                    .toque {
                        if (salvando) return@toque
                        salvando = true
                        escopo.launch {
                            val ok = runCatching { Repo.salvarGostos(escolha.toMap()) }.isSuccess
                            salvando = false
                            if (ok) {
                                Estado.perfilAtual?.let { Prefs.texto("gostos_feito_${it.id}", "1") }
                                Estado.avisar("Pronto! Suas sugestões já seguem seus gostos 💖")
                                fechar(true)
                            } else Estado.avisar("Não deu para salvar agora. Tente de novo.")
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Text(if (salvando) "Salvando…" else "Salvar meus gostos", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
        }
    }
}

/** Faixa do topo do Início no estilo do modelo: bolinha com a capa, uma frase e o ✕ (some até amanhã). */
@Composable
fun FaixaDoDia(aviso: AvisoDia, nav: NavController, modifier: Modifier = Modifier) {
    val chave = "${aviso.obra_id}-${java.time.LocalDate.now()}"
    var fechado by remember(chave) { mutableStateOf(Prefs.texto("faixa_dia_fechada") == chave) }
    if (fechado || aviso.texto.isBlank()) return
    Row(
        modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF3B3A44))
            .toque { nav.navigate("obra/${aviso.obra_id}") }.padding(start = 11.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(37.dp).clip(CircleShape).background(Color(0xFF5A1F22)).border(1.dp, Color(0x55FFFFFF), CircleShape)) {
            if (aviso.capa != null) Imagem(aviso.capa, Modifier.size(37.dp))
        }
        Text(
            aviso.texto, Modifier.weight(1f).padding(start = 12.dp), fontSize = 15.sp, lineHeight = 19.sp,
            color = Color(0xFFEDEAF0), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.size(40.dp).toque { Prefs.texto("faixa_dia_fechada", chave); fechado = true }, contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, "Fechar", Modifier.size(21.dp), tint = Color(0xFFE6E3EA))
        }
    }
}

/** Convite para escolher os gêneros (aparece até a pessoa escolher ou fechar). */
@Composable
fun FaixaGostos(abrir: () -> Unit, fechar: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(10.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF4A2550), Color(0xFF2E2A4E)))).toque(abrir).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("💖", fontSize = 22.sp)
        Column(Modifier.weight(1f).padding(start = 11.dp)) {
            Text("Conte do que você gosta", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
            Text("Sugestões e avisos sob medida para você", fontSize = 12.sp, color = Color(0xFFCFC6D8), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(40.dp).toque(fechar), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, "Fechar", Modifier.size(20.dp), tint = Color(0xFFCFC6D8))
        }
    }
}
