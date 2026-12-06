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
import androidx.compose.material.icons.outlined.Lock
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

private fun capitulosLidos(): Int = Estado.leituras.values.sumOf { it.lidos.size }
private fun minutosLidos(): Int = (Prefs.segundosLidos(Estado.perfilAtual?.id) / 60).toInt()

/** Nível da leitora: sobe a cada 40 capítulos lidos (bem mais difícil que antes). */
private fun nivel(caps: Int): Triple<Int, String, Float> {
    val n = 1 + caps / 40
    val nome = when {
        n >= 40 -> "Lenda dos shoujos"
        n >= 25 -> "Rainha das leituras"
        n >= 12 -> "Leitora apaixonada"
        n >= 5 -> "Leitora assídua"
        n >= 2 -> "Leitora curiosa"
        else -> "Leitora iniciante"
    }
    return Triple(n, nome, (caps % 40) / 40f)
}

private fun tempo(min: Int): String = when {
    min < 60 -> "${min}min"
    min % 60 == 0 -> "${min / 60}h"
    else -> "${min / 60}h ${min % 60}min"
}

private val MESES = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")
private fun nomeMes(mes: String?): String = mes?.split('-')?.getOrNull(1)?.toIntOrNull()?.let { MESES.getOrNull(it - 1) } ?: ""

@Composable
fun TelaConquistas(nav: NavController) {
    val caps = capitulosLidos()
    val (nv, nomeNivel, progresso) = nivel(caps)
    var carregando by remember { mutableStateOf(Estado.medalhas == null) }
    LaunchedEffect(Estado.perfilAtual?.id, Estado.logado) {
        runCatching { Estado.medalhas = Repo.medalhas() }
        carregando = false
    }
    val resp = Estado.medalhas
    val medalhas = resp?.medalhas.orEmpty()
    val feitas = medalhas.count { it.ganha }
    var generos by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }
    LaunchedEffect(Estado.leituras.size) {
        generos = runCatching {
            Repo.obrasPorIds(Estado.leituras.keys.toList()).flatMap { it.categoria_ids }.groupingBy { it }.eachCount()
                .entries.sortedByDescending { it.value }.mapNotNull { e -> Estado.nomeCat(e.key)?.let { it to e.value } }
                .filterNot { it.first.equals("teste", true) }.take(5)
        }.getOrDefault(emptyList())
    }
    val barra by animateFloatAsState(progresso, tween(900), label = "nivel")
    var aberta by remember { mutableStateOf<com.motiscan.app.dados.Medalha?>(null) }

    Column(Modifier.fillMaxSize().background(Fundo)) {
        Row(Modifier.fillMaxWidth().barraStatus().height(52.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).toque { nav.popBackStack() }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_voltar), "Voltar", Modifier.size(28.dp), tint = Color.White)
            }
            Text("Minhas conquistas", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            if (medalhas.isNotEmpty()) Text("$feitas/${medalhas.size}", Modifier.padding(end = 12.dp), fontSize = 13.sp, color = Rosa, fontWeight = FontWeight.SemiBold)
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
                Text("Faltam ${40 - caps % 40} capítulos para o nível ${nv + 1}", Modifier.padding(top = 7.dp), fontSize = 11.5.sp, color = MudoClaro)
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

            // medalhas (criadas no painel, com PNG da equipe)
            Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Medalhas", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (resp != null && resp.limite > 0 && Estado.logado) Text(
                    "Este mês: ${resp.ganhas_mes}/${resp.limite}",
                    Modifier.clip(RoundedCornerShape(50)).background(Color(0x26FF6FB5)).padding(horizontal = 10.dp, vertical = 4.dp),
                    fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Rosa2,
                )
            }
            if (resp != null && Estado.logado && resp.limite > 0 && resp.ganhas_mes >= resp.limite) Text(
                "Você já ganhou todas as medalhas permitidas neste mês 🌙 As próximas são liberadas no dia 1º.",
                Modifier.padding(bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF16131B)).padding(12.dp),
                fontSize = 12.5.sp, lineHeight = 17.sp, color = MudoClaro,
            )
            when {
                carregando && medalhas.isEmpty() -> repeat(3) { Box(Modifier.padding(bottom = 8.dp).fillMaxWidth().height(80.dp).clip(RoundedCornerShape(12.dp)).brilho()) }
                medalhas.isEmpty() -> Text("Nenhuma medalha disponível ainda. A equipe cria novas medalhas pelo painel 🌸", fontSize = 13.sp, color = Mudo)
                else -> {
                    // grade de medalhas: 3 por linha; toque mostra os detalhes
                    medalhas.chunked(3).forEachIndexed { l, linha ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            linha.forEachIndexed { j, m -> CartaoMedalha(m, l * 3 + j, Modifier.weight(1f)) { aberta = m } }
                            repeat(3 - linha.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (!Estado.logado) Text(
                "Entre na conta para ganhar medalhas.",
                Modifier.padding(top = 10.dp).toque { Estado.pedirLogin("entrar") }, fontSize = 12.5.sp, color = Rosa,
            )
            Spacer(Modifier.height(28.dp))
            Spacer(Modifier.barraNavegacao())
        }
    }
    aberta?.let { m -> DetalheMedalha(m, resp) { aberta = null } }
}

/** Imagem da medalha (PNG da equipe). Sem PNG, usa o emoji. Bloqueada fica cinza e apagada. */
@Composable
private fun ImagemMedalha(m: com.motiscan.app.dados.Medalha, tamanho: androidx.compose.ui.unit.Dp) {
    val cinza = remember { androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }) }
    Box(Modifier.size(tamanho), contentAlignment = Alignment.Center) {
        if (m.ganha) Box(Modifier.size(tamanho).background(Brush.radialGradient(listOf(Color(0x66FF6FB5), Color.Transparent)), CircleShape))
        if (!m.imagem_url.isNullOrBlank()) coil.compose.AsyncImage(
            model = m.imagem_url, contentDescription = m.nome,
            modifier = Modifier.size(tamanho * 0.86f).graphicsLayer { alpha = if (m.ganha) 1f else 0.38f },
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            colorFilter = if (m.ganha) null else cinza,
        ) else Text(
            m.emoji ?: "🏅", Modifier.graphicsLayer { alpha = if (m.ganha) 1f else 0.35f },
            fontSize = (tamanho.value * 0.48f).sp,
        )
        if (!m.ganha) Box(
            Modifier.align(Alignment.BottomEnd).size(tamanho * 0.3f).clip(CircleShape).background(Color(0xFF26232B)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Lock, null, Modifier.size(tamanho * 0.17f), tint = Mudo) }
    }
}

@Composable
private fun CartaoMedalha(m: com.motiscan.app.dados.Medalha, ordem: Int, modifier: Modifier, onClick: () -> Unit) {
    // entram uma depois da outra
    val entrada = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(45L * ordem); entrada.animateTo(1f, tween(380)) }
    Column(
        modifier.graphicsLayer { alpha = entrada.value; translationY = (1f - entrada.value) * 40f }
            .clip(RoundedCornerShape(14.dp))
            .background(if (m.ganha) Color(0xFF1F1426) else Color(0xFF121115))
            .border(1.dp, if (m.ganha) Color(0x66FF6FB5) else Color(0x14FFFFFF), RoundedCornerShape(14.dp))
            .apertar(0.95f, onClick).padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ImagemMedalha(m, 62.dp)
        Text(
            m.nome, Modifier.padding(top = 8.dp), fontSize = 12.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
            color = if (m.ganha) Color.White else Color(0xFFB0ACB5), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (m.ganha) Text("Conquistada", fontSize = 10.5.sp, color = Rosa)
        else {
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF26242C))) {
                Box(Modifier.fillMaxWidth(m.fracao).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Rosa))
            }
            Text("${milhar(minOf(m.atual, m.meta))}/${milhar(m.meta)}", Modifier.padding(top = 3.dp), fontSize = 10.sp, color = Mudo)
        }
        if (m.mes != null) Text("Só em ${nomeMes(m.mes)}", Modifier.padding(top = 3.dp), fontSize = 9.5.sp, color = Color(0xFFFFC46B))
    }
}

@Composable
private fun DetalheMedalha(m: com.motiscan.app.dados.Medalha, resp: com.motiscan.app.dados.RespMedalhas?, fechar: () -> Unit) {
    Dialog(onDismissRequest = fechar) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF17151B))
                .border(1.dp, if (m.ganha) Color(0x66FF6FB5) else Color(0x22FFFFFF), RoundedCornerShape(18.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ImagemMedalha(m, 120.dp)
            Text(m.nome, Modifier.padding(top = 14.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
            Text(m.descricao, Modifier.padding(top = 6.dp), fontSize = 13.5.sp, lineHeight = 19.sp, color = MudoClaro, textAlign = TextAlign.Center)
            val status = when {
                m.ganha -> "Conquistada em ${com.motiscan.app.dados.dataCurta(m.ganha_em)} ✨"
                m.atual >= m.meta && resp != null && resp.ganhas_mes >= resp.limite -> "Meta alcançada! Ela é liberada no próximo mês (limite de ${resp.limite} por mês)."
                else -> "Progresso: ${milhar(minOf(m.atual, m.meta))} de ${milhar(m.meta)}"
            }
            Text(status, Modifier.padding(top = 14.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (m.ganha) Rosa else Color.White, textAlign = TextAlign.Center)
            if (!m.ganha) Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF26242C))) {
                Box(Modifier.fillMaxWidth(m.fracao).height(6.dp).clip(RoundedCornerShape(3.dp)).background(GradienteHorizontal))
            }
            if (m.mes != null) Text("Medalha especial: só pode ser ganha em ${nomeMes(m.mes)}.", Modifier.padding(top = 10.dp), fontSize = 12.sp, color = Color(0xFFFFC46B), textAlign = TextAlign.Center)
            Text("Fechar", Modifier.padding(top = 18.dp).toque(fechar).padding(8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Rosa)
        }
    }
}

// ======================= PREVISÃO DO PRÓXIMO CAPÍTULO =======================

/** Ritmo de lançamento da obra: intervalo típico (mediana), se é regular e a data provável do próximo. */
data class Previsao(val proximo: java.time.LocalDate, val intervalo: Int, val regular: Boolean, val diaSemana: java.time.DayOfWeek?, val ultimo: java.time.LocalDate)

private val ZONA_BR: java.time.ZoneId = java.time.ZoneId.of("America/Sao_Paulo")

/**
 * Olha os dias em que saíram os últimos capítulos (capítulos do mesmo dia contam como 1 lançamento),
 * pega a mediana dos intervalos e vê se a obra é regular (desvio pequeno). Obras importadas de uma vez só
 * não têm ritmo e ficam sem previsão.
 */
fun previsaoCapitulo(caps: List<com.motiscan.app.dados.Capitulo>): Previsao? {
    val dias = caps.mapNotNull { com.motiscan.app.dados.instante(it.created_at)?.atZone(ZONA_BR)?.toLocalDate() }.distinct().sorted()
    if (dias.size < 4) return null
    val ultimos = dias.takeLast(13)
    val intervalos = ultimos.zipWithNext { a, b -> java.time.temporal.ChronoUnit.DAYS.between(a, b).toInt() }.filter { it in 1..120 }
    if (intervalos.size < 3) return null
    fun mediana(l: List<Int>): Int = l.sorted().let { s -> if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2 }
    val med = mediana(intervalos).coerceAtLeast(1)
    val desvio = mediana(intervalos.map { kotlin.math.abs(it - med) })
    val regular = desvio <= kotlin.math.max(1, med / 4)
    // dia da semana preferido: quando o ritmo é semanal (7, 14…) e a maioria saiu no mesmo dia
    val semanas = ultimos.takeLast(8).groupingBy { it.dayOfWeek }.eachCount()
    val (diaTop, qtdTop) = semanas.maxByOrNull { it.value }?.toPair() ?: (null to 0)
    val diaSemana = if (med % 7 == 0 && qtdTop >= kotlin.math.max(3, ultimos.takeLast(8).size * 6 / 10)) diaTop else null
    var proximo = ultimos.last().plusDays(med.toLong())
    if (diaSemana != null) while (proximo.dayOfWeek != diaSemana) proximo = proximo.plusDays(1)
    return Previsao(proximo, med, regular, diaSemana, ultimos.last())
}

private val NOMES_DIA = mapOf(
    java.time.DayOfWeek.MONDAY to "segunda", java.time.DayOfWeek.TUESDAY to "terça", java.time.DayOfWeek.WEDNESDAY to "quarta",
    java.time.DayOfWeek.THURSDAY to "quinta", java.time.DayOfWeek.FRIDAY to "sexta", java.time.DayOfWeek.SATURDAY to "sábado", java.time.DayOfWeek.SUNDAY to "domingo",
)

@Composable
fun CartaoPrevisao(p: Previsao) {
    val hoje = java.time.LocalDate.now(ZONA_BR)
    val faltam = java.time.temporal.ChronoUnit.DAYS.between(hoje, p.proximo).toInt()
    val semNovo = java.time.temporal.ChronoUnit.DAYS.between(p.ultimo, hoje).toInt()
    val ritmo = when {
        p.diaSemana != null && p.intervalo == 7 -> "Costuma sair toda ${NOMES_DIA[p.diaSemana]}"
        p.intervalo == 1 -> "Costuma sair todo dia"
        else -> "Costuma sair a cada ~${p.intervalo} dias"
    }
    val (titulo, cor) = when {
        semNovo > p.intervalo * 3 && semNovo > 14 -> "Sem capítulo novo há $semNovo dias" to Color(0xFFFFB067)
        faltam <= 0 -> "Capítulo novo pode sair hoje!" to Verde
        faltam == 1 -> "Próximo capítulo previsto: amanhã" to Color.White
        faltam < 7 -> "Próximo capítulo previsto: ${NOMES_DIA[p.proximo.dayOfWeek]} (em ~$faltam dias)" to Color.White
        else -> "Próximo capítulo previsto em ~$faltam dias" to Color.White
    }
    Row(
        Modifier.padding(horizontal = 15.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF15121A))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("📅", fontSize = 20.sp)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(titulo, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = cor)
            Text(
                ritmo + if (p.regular) "" else " (ritmo irregular, é só uma estimativa)",
                fontSize = 11.5.sp, color = Mudo,
            )
        }
    }
}

/** "Buscas em alta": o que muita gente procurou nesta semana (toque para buscar). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuscasEmAlta(lista: List<String>, aoTocar: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 10.dp, bottom = 8.dp)) {
        Text("Buscas em alta", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            lista.forEachIndexed { i, t ->
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(if (i < 3) Color(0x26FF6FB5) else Color(0xFF1C1B20)).toque { aoTocar(t) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (i < 3) "🔥 " else "↗ ", fontSize = 12.sp, color = Rosa2)
                    Text(t, fontSize = 13.5.sp, color = Color(0xFFE5E1E8), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
