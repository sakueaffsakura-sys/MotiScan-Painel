package com.motiscan.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.motiscan.app.dados.Capitulo
import com.motiscan.app.dados.Downloads
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Promo
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.msgErro
import com.motiscan.app.dados.num
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.File

class LeitorVM(val capId: Long) : ViewModel() {
    var cap by mutableStateOf<Capitulo?>(null); private set
    var obraTitulo by mutableStateOf(""); private set
    var todos by mutableStateOf<List<Capitulo>>(emptyList()); private set
    var offline by mutableStateOf(false); private set
    var erro by mutableStateOf<String?>(null); private set
    var promo by mutableStateOf<Promo?>(null); private set
    /** capítulo pago ainda não desbloqueado */
    var travado by mutableStateOf<Capitulo?>(null); private set
    var capa by mutableStateOf<String?>(null); private set

    init {
        // anúncio "Fim do capítulo" do painel
        viewModelScope.launch {
            promo = runCatching { Repo.anuncios(listOf("leitor")).firstOrNull() }.getOrNull()?.let { Promo(it.titulo, null, it.imagem_url, it.link) }
        }
        viewModelScope.launch {
            val local = Downloads.itens[capId]
            if (local != null) {
                // capítulo baixado: lê do aparelho, funciona sem internet
                offline = true
                cap = Capitulo(capId, local.numero, local.titulo, paginas = local.arquivos, obra_id = local.obra_id)
                obraTitulo = local.obra_titulo
                todos = runCatching { Repo.capitulos(local.obra_id) }.getOrElse {
                    Downloads.itens.values.filter { it.obra_id == local.obra_id }.map { Capitulo(it.cap_id, it.numero, obra_id = it.obra_id) }.sortedBy { it.numero }
                }
            } else {
                try {
                    val c = Repo.capitulo(capId) ?: throw IllegalStateException("Capítulo indisponível")
                    cap = c
                    coroutineScope {
                        val o = async { Repo.obra(c.obra_id) }
                        val t = async { Repo.capitulos(c.obra_id) }
                        obraTitulo = o.await()?.titulo ?: ""
                        todos = t.await()
                    }
                } catch (e: Exception) {
                    if (e.message?.contains("BLOQUEADO") == true) {
                        // pago: mostra a tela de desbloqueio com gemas
                        runCatching {
                            val meta = Repo.capituloMeta(capId)
                            if (meta != null) { todos = Repo.capitulos(meta.obra_id); travado = meta }
                            Repo.obra(travado?.obra_id ?: 0)?.let { obraTitulo = it.titulo; capa = it.capa_url }
                        }
                        if (travado == null) erro = "Capítulo pago"
                    } else erro = msgErro(e)
                }
            }
            cap?.let { Estado.salvarLeitura(it, terminou = false) }
        }
    }
}

@Composable
fun TelaLeitor(nav: NavController, capId: Long) {
    val vm: LeitorVM = viewModel(key = "ler-$capId") { LeitorVM(capId) }
    val c = vm.cap
    var barras by remember { mutableStateOf(true) }
    var denuncia by remember { mutableStateOf(false) }
    val lista = rememberLazyListState()

    var folhaGemas by remember { mutableStateOf<Capitulo?>(null) }
    val irDireto: (Capitulo) -> Unit = { alvo -> nav.navigate("ler/${alvo.id}") { popUpTo("ler/{id}") { inclusive = true } } }
    val irPara: (Capitulo) -> Unit = { alvo -> if (Estado.bloqueado(alvo)) folhaGemas = alvo else irDireto(alvo) }
    val indice = vm.todos.indexOfFirst { it.id == capId }
    val anterior = if (indice > 0) vm.todos[indice - 1] else null
    val proximo = if (indice >= 0 && indice < vm.todos.size - 1) vm.todos[indice + 1] else null

    // esconde as barras ao rolar para baixo e mostra ao voltar
    LaunchedEffect(lista) {
        var antes = 0
        snapshotFlow { lista.firstVisibleItemIndex * 100_000 + lista.firstVisibleItemScrollOffset }.collect { agora ->
            if (agora > antes + 40) barras = false else if (agora < antes - 200) barras = true
            antes = agora
        }
    }
    // chegou ao fim: marca como lido
    LaunchedEffect(lista, c) {
        if (c == null) return@LaunchedEffect
        var marcado = false
        snapshotFlow { lista.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { ultimo ->
            if (!marcado && ultimo >= c.paginas.size) { marcado = true; Estado.salvarLeitura(c, terminou = true) }
        }
    }
    // pré-carrega as próximas 3 páginas enquanto a pessoa lê (menos espera ao rolar)
    val ctxLeitor = LocalContext.current
    val larguraTela = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    LaunchedEffect(lista, c) {
        if (c == null || vm.offline) return@LaunchedEffect
        val pedidas = mutableSetOf<Int>()
        snapshotFlow { lista.firstVisibleItemIndex }.collect { i ->
            for (j in i + 1..minOf(i + 3, c.paginas.size - 1)) {
                if (pedidas.add(j)) coil.Coil.imageLoader(ctxLeitor).enqueue(pedidoPagina(ctxLeitor, c.paginas[j], larguraTela))
            }
        }
    }
    val progresso by remember {
        derivedStateOf {
            val total = lista.layoutInfo.totalItemsCount
            if (total <= 1) 0f else ((lista.firstVisibleItemIndex + 1).toFloat() / total).coerceIn(0f, 1f)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            c != null -> LazyColumn(
                state = lista,
                modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { barras = !barras } },
            ) {
                items(c.paginas.size) { i ->
                    val p = c.paginas[i]
                    PaginaImagem(if (p.startsWith("/")) File(p) else p)
                }
                item { FimCapitulo(c, proximo, vm.promo, nav, aoProximo = { proximo?.let(irPara) }, aoVoltar = { nav.popBackStack() }) }
            }
            vm.travado != null -> TelaTravada(vm.travado!!, vm.obraTitulo, vm.capa) { folhaGemas = vm.travado }
            vm.erro != null -> Vazio(Icons.Outlined.WifiOff, vm.erro ?: "", "Baixe capítulos para ler sem conexão.", Modifier.align(Alignment.Center), botao = "Meus downloads") {
                nav.navigate("minhas?aba=downloads")
            }
            else -> Carregando(Modifier.align(Alignment.Center))
        }

        // linha de progresso
        Box(Modifier.fillMaxWidth(progresso).height(3.dp).background(Rosa).align(Alignment.TopStart))

        AnimatedVisibility(barras, Modifier.align(Alignment.TopCenter), enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            Row(Modifier.fillMaxWidth().background(Color(0xF20B0509)).barraStatus().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).toque { nav.popBackStack() }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ChevronLeft, "Voltar", Modifier.size(32.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(vm.obraTitulo, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Capítulo ${num(c?.numero)}" + (c?.titulo?.let { " — $it" } ?: "") + if (vm.offline) " · baixado" else "",
                        fontSize = 12.sp, color = Mudo, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(Modifier.size(44.dp).toque { if (c != null && Estado.exigirLogin("Entre para enviar uma denúncia.")) denuncia = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Flag, "Denunciar", Modifier.size(22.dp))
                }
            }
        }
        AnimatedVisibility(barras, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xF20B0509)).barraNavegacao().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                BotaoLeitor("Anterior", anterior != null, antes = true) { anterior?.let(irPara) }
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF241C23)).toque { nav.popBackStack() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.FormatListBulleted, "Capítulos", Modifier.size(22.dp))
                }
                BotaoLeitor("Próximo", proximo != null, antes = false) { proximo?.let(irPara) }
            }
        }
    }
    folhaGemas?.let { alvo -> FolhaGemas(alvo, vm.todos, vm.capa ?: c?.paginas?.firstOrNull(), { folhaGemas = null }) { lib -> irDireto(lib) } }
    if (denuncia && c != null) FolhaDenuncia(c.obra_id, c.id, vm.obraTitulo) { denuncia = false }
}

@Composable
private fun BotaoLeitor(texto: String, ativo: Boolean, antes: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF241C23)).toque { if (ativo) onClick() }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val cor = if (ativo) Color.White else Color(0x59FFFFFF)
        if (antes) Icon(Icons.Outlined.ChevronLeft, null, Modifier.size(20.dp), tint = cor)
        Text(texto, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = cor)
        if (!antes) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = cor)
    }
}

@Composable
private fun FimCapitulo(c: Capitulo, proximo: Capitulo?, promo: Promo?, nav: NavController, aoProximo: () -> Unit, aoVoltar: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxWidth().background(Fundo).padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = 120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MochiLogo(Modifier.size(90.dp), piscando = false)
        Spacer(Modifier.height(8.dp))
        Text("Fim do capítulo ${num(c.numero)}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        if (proximo != null) {
            BotaoGradiente("Próximo: Capítulo ${num(proximo.numero)}", onClick = aoProximo)
        } else {
            Text("Você está em dia! Ative as notificações para saber do próximo.", fontSize = 13.sp, color = Mudo, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            BotaoCinza("Voltar à obra", Modifier.fillMaxWidth(), onClick = aoVoltar)
        }
        if (promo != null) {
            Spacer(Modifier.height(22.dp))
            FaixaPromo(promo, 0) { abrirLink(ctx, nav, promo.link) }
        }
    }
}

/** Capítulo pago: capa desfocada + preço + botão de desbloquear. */
@Composable
private fun TelaTravada(c: Capitulo, titulo: String, capa: String?, aoDesbloquear: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Imagem(capa ?: c.miniatura, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color(0xE6000000)))
        Column(Modifier.align(Alignment.Center).padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Gema(46.dp)
            Spacer(Modifier.height(14.dp))
            Text(titulo, fontSize = 14.sp, color = Mudo, textAlign = TextAlign.Center, maxLines = 2)
            Text("Capítulo ${num(c.numero)}", fontSize = 21.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Row(Modifier.padding(top = 8.dp, bottom = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Desbloqueie por ", fontSize = 14.sp, color = Color(0xFFD9D3DC))
                Gema(15.dp)
                Text(" ${milhar(c.preco)}", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            BotaoGradiente("Desbloquear capítulo", Modifier.fillMaxWidth(), onClick = aoDesbloquear)
            Text("Você tem ${milhar(Estado.gemas)} gemas", Modifier.padding(top = 10.dp), fontSize = 12.sp, color = Mudo)
        }
    }
}
