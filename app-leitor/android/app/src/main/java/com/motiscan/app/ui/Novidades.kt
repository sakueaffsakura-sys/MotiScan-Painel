package com.motiscan.app.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import com.motiscan.app.R
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Obra
import com.motiscan.app.dados.Prefs
import com.motiscan.app.dados.Repo
import kotlinx.coroutines.launch

// =====================================================================
//  Recursos novos: aviso +18, voltar ao topo, pesquisas recentes,
//  obras parecidas, tempo de leitura e a tela "Minhas conquistas".
// =====================================================================

/** Confirmação de idade: aparece a primeira vez que alguém abre uma obra +18 (ou liga as obras +18 em Mais). */
@Composable
fun Aviso18(aoConfirmar: () -> Unit, aoVoltar: () -> Unit) {
    Dialog(onDismissRequest = aoVoltar, properties = DialogProperties(dismissOnClickOutside = false)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF17151B))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFF0364F), Color(0xFFB04EE0)))),
                contentAlignment = Alignment.Center,
            ) { Text("18+", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Color.White) }
            Text("Conteúdo adulto", Modifier.padding(top = 16.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                "Esta obra tem cenas para maiores de 18 anos. Ao continuar, você confirma que tem 18 anos ou mais.",
                Modifier.padding(top = 8.dp), fontSize = 13.5.sp, lineHeight = 19.sp, color = MudoClaro, textAlign = TextAlign.Center,
            )
            Box(
                Modifier.padding(top = 22.dp).fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp)).background(GradienteHorizontal).toque(aoConfirmar),
                contentAlignment = Alignment.Center,
            ) { Text("Tenho 18 anos ou mais", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
            Text(
                "Voltar", Modifier.padding(top = 14.dp).toque(aoVoltar).padding(8.dp),
                fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Mudo,
            )
            Text(
                "Você pode esconder as obras +18 em Mais › Mostrar obras +18.",
                Modifier.padding(top = 6.dp), fontSize = 11.sp, color = Color(0xFF6C6871), textAlign = TextAlign.Center,
            )
        }
    }
}

/** Primeira abertura: o app é só para maiores de 18. Sem confirmar, não entra ("Sair" fecha o app). */
@Composable
fun TelaMaiorIdade(aoConfirmar: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.activity.compose.BackHandler { (ctx as? android.app.Activity)?.finish() }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A0F2C), Color(0xFF0B0509), Fundo))).toque { }) {
        Column(
            Modifier.fillMaxSize().barraStatus().barraNavegacao().padding(horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            MochiLogo(Modifier.size(110.dp))
            Box(
                Modifier.padding(top = 18.dp).size(70.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFF0364F), Color(0xFFB04EE0)))),
                contentAlignment = Alignment.Center,
            ) { Text("18+", fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = Color.White) }
            Text("Somente para maiores de 18 anos", Modifier.padding(top = 18.dp), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
            Text(
                "A MotiScan tem obras com conteúdo adulto. Para entrar, confirme que você tem 18 anos ou mais.",
                Modifier.padding(top = 8.dp), fontSize = 14.sp, lineHeight = 20.sp, color = MudoClaro, textAlign = TextAlign.Center,
            )
            Box(
                Modifier.padding(top = 26.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(GradienteHorizontal).apertar(0.97f, aoConfirmar),
                contentAlignment = Alignment.Center,
            ) { Text("Tenho 18 anos ou mais — entrar", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
            Text(
                "Sou menor de idade — sair", Modifier.padding(top = 16.dp).toque { (ctx as? android.app.Activity)?.finish() }.padding(8.dp),
                fontSize = 14.sp, color = Mudo,
            )
        }
    }
}

/** Botão redondo que aparece depois de rolar bastante e leva de volta ao começo da grade. */
@Composable
fun BotaoTopo(estado: LazyGridState, modifier: Modifier = Modifier) {
    val escopo = rememberCoroutineScope()
    val mostrar by remember { derivedStateOf { estado.firstVisibleItemIndex > 14 } }
    AnimatedVisibility(mostrar, modifier, enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut() + scaleOut(targetScale = 0.6f)) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(Color(0xEB1C1B20)).border(1.dp, Color(0x2EFFFFFF), CircleShape)
                .toque { escopo.launch { estado.animateScrollToItem(0) } },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.KeyboardArrowUp, "Voltar ao topo", Modifier.size(28.dp), tint = Color.White) }
    }
}

/** "Pesquisas recentes" da tela de busca: toque para buscar de novo, ✕ para tirar uma, "Limpar" tira todas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuscasRecentes(lista: List<String>, aoTocar: (String) -> Unit, aoRemover: (String) -> Unit, aoLimpar: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 10.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Pesquisas recentes", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("Limpar", Modifier.toque(aoLimpar).padding(4.dp), fontSize = 13.sp, color = Mudo)
        }
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            lista.forEach { t ->
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF1C1B20)).toque { aoTocar(t) }
                        .padding(start = 11.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.History, null, Modifier.size(15.dp), tint = Mudo)
                    Text(t, Modifier.padding(horizontal = 6.dp), fontSize = 13.5.sp, color = Color(0xFFE5E1E8), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.size(20.dp).clip(CircleShape).toque { aoRemover(t) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Close, "Tirar", Modifier.size(13.dp), tint = Mudo)
                    }
                }
            }
        }
    }
}

/** Fileira "Você também pode gostar" no fim da página da obra. */
@Composable
fun ObrasParecidas(lista: List<Obra>, aoAbrir: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 26.dp)) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0xFF0E0D10)))
        Text(
            "Você também pode gostar", Modifier.padding(start = 15.dp, top = 18.dp, bottom = 12.dp),
            fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 15.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(lista, key = { it.id }) { o ->
                Box(Modifier.width(104.dp)) { CartaoCapa(o, mostrarRodape = false) { aoAbrir(o.id) } }
            }
        }
    }
}

/** Soma o tempo que a pessoa passa no leitor (vale para "Minhas conquistas"). */
@Composable
fun ContarTempoLeitura(capId: Long) {
    DisposableEffect(capId) {
        val inicio = SystemClock.elapsedRealtime()
        onDispose {
            val seg = (SystemClock.elapsedRealtime() - inicio) / 1000
            if (seg in 5..7200) Prefs.somarLeitura(Estado.perfilAtual?.id, seg)
        }
    }
}

// ======================= GÊNEROS (cartões da busca) =======================

private val CORES_GENERO = listOf(
    0xFFE8457C, 0xFF7D5CF2, 0xFF1E9E8F, 0xFFE37A2F, 0xFF3D7BE0, 0xFFB04EE0, 0xFFD94C6A, 0xFF2F9E5B,
).map { Color(it) }

/** 8 cartões coloridos (2 por linha) com a capa inclinada no canto, como nos apps de música; o último leva a "Ver todos". */
@Composable
fun CartoesGeneros(lista: List<com.motiscan.app.dados.GeneroDestaque>, aoAbrir: (Long) -> Unit, aoVerTodos: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (lista.isEmpty()) {
            repeat(3) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    repeat(2) { Box(Modifier.weight(1f).height(74.dp).clip(RoundedCornerShape(10.dp)).brilho()) }
                }
            }
            return@Column
        }
        lista.chunked(2).forEachIndexed { linha, par ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                par.forEachIndexed { j, g ->
                    val cor = CORES_GENERO[(linha * 2 + j) % CORES_GENERO.size]
                    Box(
                        Modifier.weight(1f).height(74.dp).clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(listOf(cor, cor.copy(alpha = 0.72f))))
                            .apertar(0.96f) { aoAbrir(g.cat.id) },
                    ) {
                        if (g.capa != null) Imagem(
                            g.capa,
                            Modifier.align(Alignment.BottomEnd).padding(end = 0.dp).size(width = 50.dp, height = 70.dp)
                                .graphicsLayer { rotationZ = 20f; translationX = 14.dp.toPx(); translationY = 12.dp.toPx() }
                                .clip(RoundedCornerShape(4.dp)),
                        )
                        Column(Modifier.padding(start = 12.dp, top = 10.dp, end = 46.dp)) {
                            Text(g.cat.nome, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${g.qtd} obra${if (g.qtd == 1) "" else "s"}", fontSize = 11.sp, color = Color(0xD9FFFFFF))
                        }
                    }
                }
                if (par.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Box(
            Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C1B20)).apertar(0.97f, aoVerTodos),
            contentAlignment = Alignment.Center,
        ) { Text("Ver todos os gêneros", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White) }
    }
}

// ============================ CONQUISTAS ============================

data class Conquista(val emoji: String, val titulo: String, val descricao: String, val atual: Int, val meta: Int) {
    val feita: Boolean get() = atual >= meta
    val fracao: Float get() = (atual.toFloat() / meta).coerceIn(0f, 1f)
}

private fun capitulosLidos(): Int = Estado.leituras.values.sumOf { it.lidos.size }
private fun minutosLidos(): Int = (Prefs.segundosLidos(Estado.perfilAtual?.id) / 60).toInt()

fun listaConquistas(): List<Conquista> {
    val caps = capitulosLidos()
    val obras = Estado.leituras.size
    val lista = Estado.favoritos.size
    val seq = Estado.checkin?.sequencia ?: 0
    val min = minutosLidos()
    val gemas = Estado.desbloqueados.size
    return listOf(
        Conquista("📖", "Primeira página", "Leia seu primeiro capítulo", caps, 1),
        Conquista("🌸", "Leitora dedicada", "Leia 25 capítulos", caps, 25),
        Conquista("🔥", "Maratonista", "Leia 100 capítulos", caps, 100),
        Conquista("👑", "Lenda da MotiScan", "Leia 500 capítulos", caps, 500),
        Conquista("🧭", "Exploradora", "Comece 10 obras diferentes", obras, 10),
        Conquista("📚", "Colecionadora", "Salve 10 obras na sua lista", lista, 10),
        Conquista("💎", "Fiel ao check-in", "Faça 7 check-ins seguidos", seq, 7),
        Conquista("🔓", "Apoiadora", "Desbloqueie um capítulo com gemas", gemas, 1),
        Conquista("⏰", "Uma hora lendo", "Passe 60 minutos no leitor", min, 60),
        Conquista("🌙", "Coruja das histórias", "Passe 10 horas no leitor", min, 600),
    )
}

/** Nível da leitora: sobe a cada 20 capítulos lidos. */
private fun nivel(caps: Int): Triple<Int, String, Float> {
    val n = 1 + caps / 20
    val nome = when {
        n >= 25 -> "Lenda dos shoujos"
        n >= 15 -> "Rainha das leituras"
        n >= 8 -> "Leitora apaixonada"
        n >= 4 -> "Leitora assídua"
        n >= 2 -> "Leitora curiosa"
        else -> "Leitora iniciante"
    }
    return Triple(n, nome, (caps % 20) / 20f)
}

private fun tempo(min: Int): String = when {
    min < 60 -> "${min}min"
    min % 60 == 0 -> "${min / 60}h"
    else -> "${min / 60}h ${min % 60}min"
}

@Composable
fun TelaConquistas(nav: NavController) {
    val caps = capitulosLidos()
    val (nv, nomeNivel, progresso) = nivel(caps)
    val conquistas = listaConquistas()
    val feitas = conquistas.count { it.feita }
    var generos by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }
    LaunchedEffect(Estado.leituras.size) {
        generos = runCatching {
            Repo.obrasPorIds(Estado.leituras.keys.toList()).flatMap { it.categoria_ids }.groupingBy { it }.eachCount()
                .entries.sortedByDescending { it.value }.mapNotNull { e -> Estado.nomeCat(e.key)?.let { it to e.value } }
                .filterNot { it.first.equals("teste", true) }.take(5)
        }.getOrDefault(emptyList())
    }
    val barra by animateFloatAsState(progresso, tween(900), label = "nivel")

    Column(Modifier.fillMaxSize().background(Fundo)) {
        Row(Modifier.fillMaxWidth().barraStatus().height(52.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).toque { nav.popBackStack() }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_voltar), "Voltar", Modifier.size(28.dp), tint = Color.White)
            }
            Text("Minhas conquistas", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("$feitas/${conquistas.size}", Modifier.padding(end = 12.dp), fontSize = 13.sp, color = Rosa, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 15.dp)) {
            // cartão do nível
            Column(
                Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF2A1430), Color(0xFF151027), Color(0xFF0D0C22))))
                    .border(1.dp, Color(0x33FF6FB5), RoundedCornerShape(14.dp)).padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val p = Estado.perfilAtual
                    if (p != null) AvatarPerfil(p, 54.dp, borda = 2.dp)
                    else Box(Modifier.size(54.dp).clip(CircleShape).background(Color(0xFFF3E3EC)), contentAlignment = Alignment.Center) {
                        MochiLogo(Modifier.size(44.dp), piscando = false)
                    }
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(p?.nome ?: "Visitante", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(nomeNivel, fontSize = 12.5.sp, color = Rosa2)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Nível", fontSize = 10.sp, color = MudoClaro)
                        Text("$nv", fontSize = 26.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                    }
                }
                Box(Modifier.padding(top = 16.dp).fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x33FFFFFF))) {
                    Box(Modifier.fillMaxWidth(barra).height(7.dp).clip(RoundedCornerShape(4.dp)).background(GradienteHorizontal))
                }
                Text(
                    "Faltam ${20 - caps % 20} capítulos para o nível ${nv + 1}",
                    Modifier.padding(top = 7.dp), fontSize = 11.5.sp, color = MudoClaro,
                )
            }

            // números
            Text("Sua leitura", Modifier.padding(top = 24.dp, bottom = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            val numeros = listOf(
                "Capítulos lidos" to "$caps",
                "Obras começadas" to "${Estado.leituras.size}",
                "Na minha lista" to "${Estado.favoritos.size}",
                "Tempo no leitor" to tempo(minutosLidos()),
                "Check-ins seguidos" to "${Estado.checkin?.sequencia ?: 0}",
                "Gemas" to milhar(Estado.gemas),
            )
            numeros.chunked(3).forEach { linha ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    linha.forEach { (rotulo, valor) ->
                        Column(
                            Modifier.weight(1f).height(72.dp).clip(RoundedCornerShape(10.dp)).background(CinzaCartao).padding(horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            Text(valor, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                            Text(rotulo, Modifier.padding(top = 2.dp), fontSize = 10.5.sp, lineHeight = 13.sp, color = Mudo, textAlign = TextAlign.Center, maxLines = 2)
                        }
                    }
                }
            }

            // gêneros favoritos
            val gs = generos
            if (!gs.isNullOrEmpty()) {
                Text("Seus gêneros favoritos", Modifier.padding(top = 16.dp, bottom = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                val maior = gs.maxOf { it.second }.coerceAtLeast(1)
                gs.forEach { (nome, qtd) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(nome, Modifier.width(110.dp), fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(Modifier.weight(1f).height(9.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF1C1B20))) {
                            Box(Modifier.fillMaxWidth(qtd.toFloat() / maior).height(9.dp).clip(RoundedCornerShape(5.dp)).background(Lilas))
                        }
                        Text("$qtd", Modifier.width(30.dp), fontSize = 12.sp, color = Mudo, textAlign = TextAlign.End)
                    }
                }
            }

            // medalhas
            Text("Medalhas", Modifier.padding(top = 22.dp, bottom = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            conquistas.sortedByDescending { it.feita }.forEachIndexed { i, c -> LinhaConquista(c, i) }
            if (!Estado.logado) Text(
                "Entre na conta para guardar seu progresso em todos os aparelhos.",
                Modifier.padding(top = 10.dp).toque { Estado.pedirLogin("entrar") }, fontSize = 12.5.sp, color = Rosa,
            )
            Spacer(Modifier.height(28.dp))
            Spacer(Modifier.barraNavegacao())
        }
    }
}

@Composable
private fun LinhaConquista(c: Conquista, ordem: Int) {
    // as medalhas entram uma depois da outra, subindo
    val entrada = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(45L * ordem); entrada.animateTo(1f, tween(380)) }
    Row(
        Modifier.graphicsLayer { alpha = entrada.value; translationY = (1f - entrada.value) * 40f }.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp))
            .background(if (c.feita) Color(0xFF1F1426) else Color(0xFF121115))
            .border(1.dp, if (c.feita) Color(0x55FF6FB5) else Color(0x14FFFFFF), RoundedCornerShape(12.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(if (c.feita) Color(0xFF3A1E3F) else Color(0xFF1E1D23)),
            contentAlignment = Alignment.Center,
        ) { Text(c.emoji, fontSize = 22.sp, color = if (c.feita) Color.White else Color(0x66FFFFFF)) }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(c.titulo, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = if (c.feita) Color.White else Color(0xFFB0ACB5))
            Text(c.descricao, fontSize = 11.5.sp, color = Mudo)
            if (!c.feita) Box(Modifier.padding(top = 7.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF26242C))) {
                Box(Modifier.fillMaxWidth(c.fracao).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Rosa))
            }
        }
        Text(
            if (c.feita) "✓" else "${minOf(c.atual, c.meta)}/${c.meta}",
            Modifier.padding(start = 10.dp), fontSize = if (c.feita) 18.sp else 12.sp,
            fontWeight = FontWeight.Bold, color = if (c.feita) Rosa else Mudo,
        )
    }
}
