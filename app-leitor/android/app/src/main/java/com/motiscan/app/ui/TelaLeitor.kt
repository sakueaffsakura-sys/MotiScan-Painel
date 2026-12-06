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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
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
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.ui.graphics.graphicsLayer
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
import com.motiscan.app.dados.Continuar
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.motiscan.app.dados.GemasLeitura
import com.motiscan.app.dados.ItemContinuar
import com.motiscan.app.dados.Downloads
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Promo
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.msgErro
import com.motiscan.app.dados.num
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.width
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
    /** capa da obra, para o cartão de "Continuar lendo" no Início */
    var capaObra by mutableStateOf<String?>(null); private set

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
                capaObra = local.capa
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
                        val obra = o.await()
                        obraTitulo = obra?.titulo ?: ""
                        capaObra = obra?.capa_url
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelaLeitor(nav: NavController, capId: Long) {
    val vm: LeitorVM = viewModel(key = "ler-$capId") { LeitorVM(capId) }
    ContarTempoLeitura(capId)
    val c = vm.cap
    var barras by remember { mutableStateOf(true) }
    var denuncia by remember { mutableStateOf(false) }
    val lista = rememberLazyListState()
    val escopoLeitor = rememberCoroutineScope()
    // para a foto do "Continuar lendo": contexto e proporção da tela (altura ÷ largura)
    val ctxFoto = LocalContext.current
    val telaProp = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenHeightDp.toFloat() / it.screenWidthDp.coerceAtLeast(1) }
    // ===== recursos do leitor: zoom, modo noturno, rolagem automática, pular página =====
    LaunchedEffect(Unit) { AjustesLeitor.carregar() }
    val zoom = remember(capId) { ZoomLeitor() }
    var rolando by remember(capId) { mutableStateOf(false) }
    var ajustes by remember { mutableStateOf(false) }
    val densidade = androidx.compose.ui.platform.LocalDensity.current.density
    val vista = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(AjustesLeitor.telaLigada) {
        vista.keepScreenOn = AjustesLeitor.telaLigada
        onDispose { vista.keepScreenOn = false }
    }
    LaunchedEffect(rolando) {
        if (!rolando) return@LaunchedEffect
        barras = false
        while (rolando) {
            androidx.compose.runtime.withFrameNanos { }
            if (!lista.canScrollForward) { rolando = false; break }
            lista.scrollBy(AjustesLeitor.pixelsPorQuadro() * densidade / 2f)
        }
    }
    // tempo de leitura: [segundos ainda não enviados, maior página vista] e o momento da última ação da pessoa
    val tempo = remember(capId) { intArrayOf(0, 0) }
    val ultimaAcao = remember(capId) { longArrayOf(System.currentTimeMillis()) }

    var folhaGemas by remember { mutableStateOf<Capitulo?>(null) }
    val irDireto: (Capitulo) -> Unit = { alvo -> nav.navigate("ler/${alvo.id}") { popUpTo("ler/{id}") { inclusive = true } } }
    val irPara: (Capitulo) -> Unit = { alvo -> if (Estado.bloqueado(alvo)) folhaGemas = alvo else irDireto(alvo) }
    val indice = vm.todos.indexOfFirst { it.id == capId }
    val anterior = if (indice > 0) vm.todos[indice - 1] else null
    val proximo = if (indice >= 0 && indice < vm.todos.size - 1) vm.todos[indice + 1] else null

    // teclado aberto (escrevendo comentário): as barras saem da frente e a lista encolhe acima do teclado
    val tecladoAberto = WindowInsets.isImeVisible
    LaunchedEffect(tecladoAberto) { if (tecladoAberto) barras = false }

    // esconde as barras ao rolar para baixo e mostra ao voltar
    LaunchedEffect(lista) {
        var antes = 0
        snapshotFlow { lista.firstVisibleItemIndex * 100_000 + lista.firstVisibleItemScrollOffset }.collect { agora ->
            if (agora > antes + 40) barras = false else if (agora < antes - 200) barras = true
            antes = agora
        }
    }
    val proximoAtual by rememberUpdatedState(proximo)
    // chegou ao fim: marca como lido e o "Continuar lendo" passa a apontar para o próximo capítulo
    var terminou by remember(capId) { mutableStateOf(false) }
    LaunchedEffect(lista, c) {
        if (c == null) return@LaunchedEffect
        var marcado = false
        snapshotFlow { lista.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { ultimo ->
            if (!marcado && ultimo >= c.paginas.size) {
                marcado = true; terminou = true
                Estado.salvarLeitura(c, terminou = true)
                tempo[1] = c.paginas.size
                enviarTempo(c, tempo, true)
                val prox = proximoAtual
                if (prox != null) Continuar.marcar(ItemContinuar(c.obra_id, vm.obraTitulo, vm.capaObra, prox.id, prox.numero, prox.titulo, 0, 0, 0, System.currentTimeMillis()))
                else Continuar.remover(c.obra_id) // último capítulo: nada para continuar
            }
        }
    }

    // ===== continuar de onde parei =====
    // 1) ao abrir: volta para a página onde a pessoa estava
    var avisoRetomada by remember(capId) { mutableStateOf<Int?>(null) }
    // enquanto volta para o ponto salvo, não grava posição nova (senão a página 1 apagava a marca)
    var restaurado by remember(capId) { mutableStateOf(false) }
    val alturaProvisoria = with(androidx.compose.ui.platform.LocalDensity.current) { 420.dp.roundToPx() }
    LaunchedEffect(c?.id) {
        val cc = c ?: return@LaunchedEffect
        val m = Continuar.marca(cc.id)
        // vale também o meio da 1ª página (capítulos de páginas bem compridas)
        if (m == null || m.pagina >= cc.paginas.size || (m.pagina == 0 && m.desloc <= 0 && m.frac <= 0.01f)) { restaurado = true; return@LaunchedEffect }
        lista.scrollToItem(m.pagina)
        avisoRetomada = m.pagina + 1
        // a página só tem a altura de verdade depois que a imagem carrega: espera por ela (até 8 s)
        val tamanho = withTimeoutOrNull(8000) {
            snapshotFlow { lista.layoutInfo.visibleItemsInfo.firstOrNull { it.index == m.pagina }?.size ?: 0 }
                .first { it > 0 && it != alturaProvisoria }
        } ?: (lista.layoutInfo.visibleItemsInfo.firstOrNull { it.index == m.pagina }?.size ?: 0)
        val desloc = if (m.frac >= 0f && tamanho > 0) (m.frac * tamanho).toInt() else m.desloc
        // só ajusta se a pessoa não rolou nem tocou em "Do início" enquanto carregava
        if (avisoRetomada != null && lista.firstVisibleItemIndex == m.pagina && lista.firstVisibleItemScrollOffset == 0 && desloc > 0) {
            lista.scrollToItem(m.pagina, desloc)
        }
        restaurado = true
        kotlinx.coroutines.delay(4500)
        avisoRetomada = null
    }
    // 2) enquanto lê: guarda a posição (página + quanto dela já passou), quando a rolagem para um pouco
    LaunchedEffect(c?.id) {
        val cc = c ?: return@LaunchedEffect
        snapshotFlow {
            val primeiro = lista.layoutInfo.visibleItemsInfo.firstOrNull()
            Triple(lista.firstVisibleItemIndex, lista.firstVisibleItemScrollOffset, if (primeiro?.index == lista.firstVisibleItemIndex) primeiro.size else 0)
        }.collectLatest { (pag, desl, tam) ->
            kotlinx.coroutines.delay(600)
            if (!restaurado || terminou || pag >= cc.paginas.size) return@collectLatest
            // página ainda carregando: a altura é provisória, então guarda só os pixels
            val frac = if (tam > 0 && tam != alturaProvisoria) (desl.toFloat() / tam).coerceIn(0f, 1f) else -1f
            val item = ItemContinuar(cc.obra_id, vm.obraTitulo, vm.capaObra, cc.id, cc.numero, cc.titulo, pag, desl, cc.paginas.size, System.currentTimeMillis(), frac, cc.paginas.getOrNull(pag))
            Continuar.marcar(item)
            com.motiscan.app.dados.FotoParou.salvar(ctxFoto, item, telaProp, agora = false)
        }
    }
    // ===== tempo de leitura (gemas por leitura) =====
    // só conta enquanto o app está aberto na tela E a pessoa mexeu na página nos últimos 45 s
    // (celular largado com o capítulo aberto não vira gema)
    val donoCiclo = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(Unit) { GemasLeitura.atualizarEstado() }
    LaunchedEffect(c?.id) {
        if (c == null) return@LaunchedEffect
        snapshotFlow { lista.firstVisibleItemIndex * 100_000 + lista.firstVisibleItemScrollOffset }.collect { ultimaAcao[0] = System.currentTimeMillis() }
    }
    LaunchedEffect(c?.id) {
        val cc = c ?: return@LaunchedEffect
        snapshotFlow { lista.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { i -> tempo[1] = maxOf(tempo[1], minOf(i + 1, cc.paginas.size)) }
    }
    LaunchedEffect(c?.id) {
        if (c == null) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(1000)
            val aberto = donoCiclo.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            if (aberto && System.currentTimeMillis() - ultimaAcao[0] < 45_000) tempo[0]++
        }
    }

    // 3) ao sair: manda o progresso para a conta (aparece em outros aparelhos)
    DisposableEffect(c?.id) {
        onDispose {
            c?.let { enviarTempo(it, tempo, terminou) }
            val cc = c
            // grava o ponto exato na hora de sair (a gravação durante a leitura espera a rolagem parar)
            if (cc != null && restaurado && !terminou && lista.firstVisibleItemIndex < cc.paginas.size) {
                val pag = lista.firstVisibleItemIndex
                val desl = lista.firstVisibleItemScrollOffset
                val tam = lista.layoutInfo.visibleItemsInfo.firstOrNull { it.index == pag }?.size ?: 0
                val frac = if (tam > 0 && tam != alturaProvisoria) (desl.toFloat() / tam).coerceIn(0f, 1f) else -1f
                if (pag > 0 || desl > 0) {
                    val item = ItemContinuar(cc.obra_id, vm.obraTitulo, vm.capaObra, cc.id, cc.numero, cc.titulo, pag, desl, cc.paginas.size, System.currentTimeMillis(), frac, cc.paginas.getOrNull(pag))
                    Continuar.marcar(item)
                    // foto do ponto exato onde parou, para o cartão do "Continuar lendo"
                    com.motiscan.app.dados.FotoParou.salvar(ctxFoto, item, telaProp, agora = true)
                }
            }
            if (cc != null && !terminou && cc.paginas.isNotEmpty()) {
                Estado.salvarLeitura(cc, terminou = false, progresso = (lista.firstVisibleItemIndex + 1f) / cc.paginas.size)
            }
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
                if (pedidas.add(j)) com.motiscan.app.ImagensPaginas.de(ctxLeitor).enqueue(pedidoPagina(ctxLeitor, c.paginas[j], larguraTela))
            }
        }
    }
    // perto do fim: já busca o próximo capítulo e as primeiras páginas dele (abre na hora)
    LaunchedEffect(lista, c, proximo) {
        val cc = c ?: return@LaunchedEffect
        val prox = proximo ?: return@LaunchedEffect
        if (vm.offline || Estado.bloqueado(prox)) return@LaunchedEffect
        snapshotFlow { (lista.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= cc.paginas.size - 3 }.first { it }
        val pc = runCatching { Repo.capitulo(prox.id) }.getOrNull() ?: return@LaunchedEffect
        pc.paginas.take(3).forEach { com.motiscan.app.ImagensPaginas.de(ctxLeitor).enqueue(pedidoPagina(ctxLeitor, it, larguraTela)) }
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
                modifier = Modifier.fillMaxSize().imePadding()
                    .zoomDePinca(zoom) { vista.width.toFloat() }
                    .graphicsLayer { scaleX = zoom.escala; scaleY = zoom.escala; translationX = zoom.deslocX }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                ultimaAcao[0] = System.currentTimeMillis()
                                if (rolando) rolando = false else if (!tecladoAberto) barras = !barras
                            },
                            onDoubleTap = { if (AjustesLeitor.toqueDuplo) { if (zoom.escala > 1.05f) zoom.reset() else zoom.escala = 2f } },
                        )
                    },
            ) {
                items(c.paginas.size) { i ->
                    val p = c.paginas[i]
                    PaginaImagem(if (p.startsWith("/")) File(p) else p)
                }
                item { FimCapitulo(c, anterior, proximo, vm.promo, nav, aoAnterior = { anterior?.let(irPara) }, aoProximo = { proximo?.let(irPara) }, aoVoltar = { nav.popBackStack() }) }
            }
            vm.travado != null -> TelaTravada(vm.travado!!, vm.obraTitulo, vm.capa) { folhaGemas = vm.travado }
            vm.erro != null -> Vazio(Icons.Outlined.WifiOff, vm.erro ?: "", "Baixe capítulos para ler sem conexão.", Modifier.align(Alignment.Center), botao = "Meus downloads") {
                nav.navigate("minhas?aba=downloads")
            }
            else -> Carregando(Modifier.align(Alignment.Center))
        }

        // modo noturno: escurece as páginas (não bloqueia o toque)
        if (AjustesLeitor.escurecer > 0.01f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = AjustesLeitor.escurecer)))

        // linha de progresso
        Box(Modifier.fillMaxWidth(progresso).height(3.dp).background(Rosa).align(Alignment.TopStart))

        // comemoração: ganhou gemas lendo
        val premio = GemasLeitura.premio
        LaunchedEffect(premio) { if (premio != null) { kotlinx.coroutines.delay(3800); GemasLeitura.premio = null } }
        AnimatedVisibility(premio != null, Modifier.align(Alignment.Center), enter = fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.7f), exit = fadeOut()) {
            Column(
                Modifier.padding(32.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xF2221A21))
                    .border(1.5.dp, Rosa2, RoundedCornerShape(24.dp)).toque { GemasLeitura.premio = null }.padding(horizontal = 28.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Gema(44.dp)
                Text("+${premio ?: 0} gemas!", Modifier.padding(top = 10.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Presente por ler com carinho 🌸", Modifier.padding(top = 4.dp), fontSize = 13.sp, color = MudoClaro, textAlign = TextAlign.Center)
            }
        }

        // aviso "Continuando da página X" com opção de voltar ao começo
        val retomada = avisoRetomada
        AnimatedVisibility(retomada != null, Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color(0xF0221A21)).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("🌸 Continuando da página ${retomada ?: 1}", fontSize = 13.sp, color = Color.White)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Do início",
                    Modifier.clip(RoundedCornerShape(50)).background(Rosa).toque { avisoRetomada = null; escopoLeitor.launch { lista.scrollToItem(0) } }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                )
            }
        }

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
                // rolagem automática
                Box(Modifier.size(40.dp).toque { if (c != null) rolando = !rolando }, contentAlignment = Alignment.Center) {
                    Icon(if (rolando) Icons.Outlined.PauseCircle else Icons.Outlined.PlayCircle, "Rolagem automática", Modifier.size(24.dp))
                }
                // ajustes de leitura
                Box(Modifier.size(40.dp).toque { ajustes = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Tune, "Ajustes de leitura", Modifier.size(22.dp))
                }
                Box(Modifier.size(40.dp).toque { if (c != null && Estado.exigirLogin("Entre para enviar uma denúncia.")) denuncia = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Flag, "Denunciar", Modifier.size(21.dp))
                }
            }
        }
        AnimatedVisibility(barras && !tecladoAberto, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            Column(Modifier.fillMaxWidth().background(Color(0xF20B0509)).barraNavegacao()) {
            // pular para a página
            if (c != null) PularPagina(lista.firstVisibleItemIndex.coerceAtMost(c.paginas.size - 1), c.paginas.size) { p ->
                escopoLeitor.launch { zoom.reset(); lista.scrollToItem(p) }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 10.dp),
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
    }
    if (ajustes) FolhaAjustesLeitor { ajustes = false }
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
private fun FimCapitulo(
    c: Capitulo, anterior: Capitulo?, proximo: Capitulo?, promo: Promo?, nav: NavController,
    aoAnterior: () -> Unit, aoProximo: () -> Unit, aoVoltar: () -> Unit,
) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxWidth().background(Fundo).padding(start = 16.dp, end = 16.dp, top = 36.dp, bottom = 120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MochiLogo(Modifier.size(80.dp), piscando = false)
        Spacer(Modifier.height(6.dp))
        Text("Fim do capítulo ${num(c.numero)}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        ProgressoGemas()
        Spacer(Modifier.height(18.dp))
        // Anterior | Próximo (como no modelo)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1B20))
                    .apertar(0.96f) { if (anterior != null) aoAnterior() },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                val cor = if (anterior != null) Color.White else Color(0x59FFFFFF)
                Icon(Icons.Outlined.ChevronLeft, null, Modifier.size(22.dp), tint = cor)
                Text(" Anterior", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = cor)
            }
            Row(
                Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (proximo != null) GradienteHorizontal else androidx.compose.ui.graphics.SolidColor(Color(0xFF1C1B20)))
                    .apertar(0.96f) { if (proximo != null) aoProximo() },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                val cor = if (proximo != null) Color.White else Color(0x59FFFFFF)
                Text("Próximo ", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = cor)
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(22.dp), tint = cor)
            }
        }
        if (proximo == null) Text(
            "Você está em dia! Ative o sino da obra para saber do próximo.", Modifier.padding(top = 10.dp),
            fontSize = 12.5.sp, color = Mudo, textAlign = TextAlign.Center,
        )
        Text("Voltar para a obra", Modifier.padding(top = 14.dp).toque(aoVoltar).padding(8.dp), fontSize = 14.sp, color = Color(0xFFB9B4BC))
        if (promo != null) {
            Spacer(Modifier.height(14.dp))
            LaunchedEffect(promo) { Repo.registrarAnuncio(promo.anuncio, "ver") }
            FaixaPromo(promo, 0) { Repo.registrarAnuncio(promo.anuncio, "clique"); abrirLink(ctx, nav, promo.link) }
        }
        // reações e comentários do capítulo
        ReacoesCapitulo(c.id)
        SecaoComentarios(c)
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


/** Manda para o banco o tempo lido desde o último envio (roda fora da tela: não se perde ao sair). */
private fun enviarTempo(c: Capitulo, tempo: IntArray, terminou: Boolean) {
    val seg = tempo[0]
    if (seg <= 0 && !terminou) return
    tempo[0] = 0
    val vistas = tempo[1]
    Estado.lancar { GemasLeitura.registrar(c.id, seg, vistas, terminou) }
}

/** "Faltam 2 capítulos para ganhar 3 💎" com bolinhas de progresso. */
@Composable
private fun ProgressoGemas() {
    val e = GemasLeitura.estado ?: return
    if (!e.ativo || e.meta <= 0) return
    val feitos = (e.meta - e.faltam).coerceIn(0, e.meta)
    Row(
        Modifier.padding(top = 12.dp).clip(RoundedCornerShape(50)).background(Color(0xFF1C1520)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(e.meta) { i ->
            Box(Modifier.padding(end = 4.dp).size(9.dp).clip(CircleShape).background(if (i < feitos) Rosa else Color(0xFF3A3540)))
        }
        Spacer(Modifier.width(6.dp))
        Text(
            if (e.faltam <= 0) "Prêmio liberado! 💎" else "Faltam ${e.faltam} cap. para ganhar ${e.qtd}",
            fontSize = 12.sp, color = MudoClaro,
        )
        Spacer(Modifier.width(4.dp))
        Gema(13.dp)
    }
}
