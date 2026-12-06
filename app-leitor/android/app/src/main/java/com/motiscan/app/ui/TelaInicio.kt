package com.motiscan.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import com.motiscan.app.R
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.NOME_TIPO
import com.motiscan.app.dados.Continuar
import com.motiscan.app.dados.num
import androidx.compose.ui.text.style.TextOverflow
import com.motiscan.app.dados.ItemContinuar
import com.motiscan.app.dados.filtroTipo
import com.motiscan.app.dados.ItemVitrine
import com.motiscan.app.dados.Obra
import com.motiscan.app.dados.POR_PAG
import com.motiscan.app.dados.Prefs
import com.motiscan.app.dados.Promo
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.TIPOS
import com.motiscan.app.dados.msgErro
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Lista paginada de obras (Início, Novos, Completos, Em alta, Gênero). */
open class GradeVM(private val consulta: suspend (de: Int) -> List<Obra>) : ViewModel() {
    val obras = mutableStateListOf<Obra>()
    var carregando by mutableStateOf(false); private set
    var acabou by mutableStateOf(false); private set
    var erro by mutableStateOf<String?>(null); private set
    private var geracao = 0

    init { mais() }

    fun reiniciar() { geracao++; obras.clear(); acabou = false; carregando = false; erro = null; mais() }

    fun mais() {
        if (carregando || acabou) return
        carregando = true
        val g = geracao
        viewModelScope.launch {
            try {
                val novas = consulta(obras.size)
                if (g != geracao) return@launch
                obras.addAll(novas)
                if (novas.size < POR_PAG) acabou = true
                erro = null
            } catch (e: Exception) {
                if (g == geracao) erro = msgErro(e)
            } finally {
                if (g == geracao) carregando = false
            }
        }
    }
}

class InicioVM : ViewModel() {
    var tipo by mutableStateOf(Estado.tipo); private set
    var destaques by mutableStateOf<List<ItemVitrine>>(emptyList()); private set
    var promos by mutableStateOf<List<Promo>>(emptyList()); private set
    var maisLidas by mutableStateOf<List<Obra>>(emptyList()); private set
    var paraVoce by mutableStateOf<List<Pair<Obra, String>>>(emptyList()); private set
    /** círculos de obras (com pontinho de capítulo novo) + faixa do dia, montados pelo algoritmo de gosto */
    var inicio by mutableStateOf(com.motiscan.app.dados.InicioParaVoce()); private set
    private var perfilDasRecomendacoes: String? = null
    val grade = GradeVM { de -> Repo.obras(*filtroTipo(tipo), ordem = "ultimo_cap_em.desc.nullslast,id.desc", de = de) }

    init { carregarTopo() }

    private fun carregarTopo() {
        viewModelScope.launch { destaques = runCatching { Repo.vitrine(tipo) }.getOrDefault(emptyList()) }
        viewModelScope.launch { promos = Repo.promos("topo") }
        viewModelScope.launch {
            // "O que todo mundo está lendo": em alta agora (atividade recente); sem dados ainda, as mais vistas
            maisLidas = runCatching { Repo.emAlta(tipo, 12) }.getOrNull()?.takeIf { it.size >= 4 }
                ?: runCatching { Repo.obras(*filtroTipo(tipo), ordem = "visualizacoes.desc,ultimo_cap_em.desc.nullslast", qtd = 12) }.getOrDefault(emptyList())
        }
        carregarParaVoce()
    }

    /** "Feito para você" do perfil atual (some para quem não entrou na conta). */
    fun carregarParaVoce() {
        perfilDasRecomendacoes = Estado.perfilAtual?.id
        if (!Estado.logado) { paraVoce = emptyList(); inicio = com.motiscan.app.dados.InicioParaVoce(); return }
        viewModelScope.launch { paraVoce = runCatching { Repo.recomendados(tipo, 12) }.getOrDefault(emptyList()) }
        viewModelScope.launch { runCatching { Repo.inicioParaVoce(tipo) }.getOrNull()?.let { inicio = it } }
    }
    /** "Não me interessa": tira da fileira na hora e avisa o banco (a próxima recomendação já leva em conta). */
    fun ocultar(id: Long) {
        paraVoce = paraVoce.filterNot { it.first.id == id }
        viewModelScope.launch { runCatching { Repo.naoMeInteressa(id) } }
    }
    fun perfilMudou() { if (perfilDasRecomendacoes != Estado.perfilAtual?.id) carregarParaVoce() }

    fun trocarTipo(t: String) {
        if (t == tipo) return
        tipo = t; Estado.tipo = t; Prefs.tipo = t
        destaques = emptyList()
        carregarTopo(); grade.reiniciar()
    }

    fun recarregar() { carregarTopo(); grade.reiniciar() }
    var filtroVisto = Estado.versaoFiltro
}

private sealed interface ItemGrade {
    data class O(val obra: Obra) : ItemGrade
    data class P(val promo: Promo, val n: Int) : ItemGrade
    data object Lendo : ItemGrade
    data object ParaVoce : ItemGrade
}

private fun montar(obras: List<Obra>, promos: List<Promo>, comLendo: Boolean, comParaVoce: Boolean = false): List<ItemGrade> {
    val lista = mutableListOf<ItemGrade>()
    // sem obra repetida (a mesma obra em duas páginas da lista derrubaria a grade)
    obras.distinctBy { it.id }.forEachIndexed { i, o ->
        lista += ItemGrade.O(o)
        if (i == 5 && comLendo) lista += ItemGrade.Lendo
        if (i == 11 && comParaVoce) lista += ItemGrade.ParaVoce
        if (i == 2 && promos.isNotEmpty()) lista += ItemGrade.P(promos[0], 0)
    }
    return lista
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TelaInicio(nav: NavController) {
    val vm: InicioVM = viewModel()
    // ligou/desligou as obras +18 em Mais: a tela inicial recarrega
    LaunchedEffect(Estado.versaoFiltro) { if (vm.filtroVisto != Estado.versaoFiltro) { vm.filtroVisto = Estado.versaoFiltro; vm.recarregar() } }
    var atualizando by remember { mutableStateOf(false) }
    val estadoPuxar = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    // trocou de perfil (ou entrou na conta): recomendações do perfil novo
    LaunchedEffect(Estado.perfilAtual?.id, Estado.logado) { vm.perfilMudou() }
    val estadoGrade = rememberLazyGridState()
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var generos by remember { mutableStateOf(false) }
    var gostos by remember { mutableStateOf(false) }
    val idPerfil = Estado.perfilAtual?.id
    var conviteFechado by remember(idPerfil) { mutableStateOf(idPerfil == null || Prefs.texto("gostos_feito_$idPerfil") != null) }
    Column(Modifier.fillMaxSize().background(Fundo).barraStatus()) {
        // MANHWA MANGÁ MANHUA YAOI + foto do perfil. As 4 abas cabem inteiras (antes o logo cortava "MANHUA" e escondia "YAOI");
        // em tela muito estreita a fileira rola e some num degradê, sem corte seco.
        Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val rolagemAbas = androidx.compose.foundation.rememberScrollState()
            LaunchedEffect(vm.tipo) {
                val i = TIPOS.indexOfFirst { it.first == vm.tipo }
                if (i >= 2) rolagemAbas.animateScrollTo(rolagemAbas.maxValue) else if (i >= 0) rolagemAbas.animateScrollTo(0)
            }
            Row(
                Modifier.weight(1f)
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (rolagemAbas.canScrollForward) drawRect(
                            Brush.horizontalGradient(0f to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                        )
                    }
                    .horizontalScroll(rolagemAbas),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // abas grandes como no modelo (COMIC  MANGA  NOVEL): a escolhida em branco forte, as outras em cinza;
                // a cor muda com uma transição curta
                TIPOS.forEachIndexed { i, (k, n) ->
                    val sel = k == vm.tipo
                    val cor by androidx.compose.animation.animateColorAsState(
                        if (sel) (if (k == "yaoi") Color(0xFFB9E0FF) else Color.White) else Color(0xFF8E8A94), tween(220), label = "aba",
                    )
                    Text(
                        n.uppercase(),
                        Modifier.padding(end = if (i < TIPOS.lastIndex) 16.dp else 4.dp).toque { vm.trocarTipo(k); escopo.launch { estadoGrade.scrollToItem(0) } },
                        fontSize = 19.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium, letterSpacing = 0.6.sp,
                        maxLines = 1, softWrap = false, color = cor,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            // com conta: a foto do perfil (toque troca de perfil); sem conta: o planetinha com anel do modelo
            val perfilAtual = Estado.perfilAtual
            if (Estado.logado && perfilAtual != null) Box(Modifier.size(34.dp).toque { Estado.escolherPerfil = true }, contentAlignment = Alignment.Center) {
                AvatarPerfil(perfilAtual, 30.dp, borda = 1.5.dp)
            } else Box(Modifier.size(34.dp).toque { nav.aba("mais") }, contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFF9A9A9E), Color(0xFF3A393D), Color(0xFF151417)), center = androidx.compose.ui.geometry.Offset(22f, 18f)))
                        .border(0.8.dp, Color(0xCCFFFFFF), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { MochiLogo(Modifier.size(19.dp), piscando = false) }
                androidx.compose.foundation.Canvas(Modifier.size(34.dp)) {
                    rotate(-28f) {
                        drawOval(
                            Color(0xE6FFFFFF), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height * 0.36f),
                            size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.28f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()),
                        )
                    }
                }
            }
        }
        // puxar para baixo atualiza tudo (vitrine, listas, gemas e check-in)
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = atualizando,
            onRefresh = {
                atualizando = true
                escopo.launch {
                    vm.recarregar()
                    if (Estado.logado) launch { runCatching { Estado.carregarBiblioteca() } }
                    kotlinx.coroutines.delay(700)
                    snapshotFlow { vm.grade.carregando }.first { !it }
                    atualizando = false
                }
            },
            modifier = Modifier.fillMaxSize(),
            state = estadoPuxar,
            indicator = {
                androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                    state = estadoPuxar, isRefreshing = atualizando,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 30.dp),
                    containerColor = Color(0xFF1C1B20), color = Rosa,
                )
            },
        ) {
        Box(Modifier.fillMaxSize()) {
            val itens = montar(vm.grade.obras, vm.promos, vm.maisLidas.isNotEmpty(), vm.paraVoce.size >= 3)
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = estadoGrade,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 15.dp, end = 15.dp, top = 52.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(7.5.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        FaixaAvisoPainel(Modifier.padding(bottom = 10.dp))
                        // faixa pessoal: primeiro o convite "conte do que você gosta"; depois, a frase do dia
                        if (Estado.logado) {
                            if (!vm.inicio.tem_gostos && !conviteFechado) FaixaGostos(
                                abrir = { gostos = true },
                                fechar = { idPerfil?.let { Prefs.texto("gostos_feito_$it", "fechou") }; conviteFechado = true },
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                            else vm.inicio.aviso?.let { FaixaDoDia(it, nav, Modifier.padding(bottom = 10.dp)) }
                        }
                        Vitrine(vm.destaques) { nav.navigate("obra/$it") }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { Atalhos(nav, vm.inicio.historias) }
                item(span = { GridItemSpan(maxLineSpan) }) { ContinuarLendo(nav) }
                items(
                    itens.size,
                    key = { i -> when (val it2 = itens[i]) { is ItemGrade.O -> "o${it2.obra.id}"; is ItemGrade.P -> "promo"; ItemGrade.Lendo -> "lendo"; ItemGrade.ParaVoce -> "paravoce" } },
                    contentType = { i -> if (itens[i] is ItemGrade.O) "capa" else "faixa" },
                    span = { i -> if (itens[i] is ItemGrade.O) GridItemSpan(1) else GridItemSpan(maxLineSpan) },
                ) { i ->
                    when (val item = itens[i]) {
                        // capas novas entram com um fade suave
                        is ItemGrade.O -> Box(Modifier.animateItem(fadeInSpec = tween(380), placementSpec = null, fadeOutSpec = null)) {
                            CartaoCapa(item.obra) { nav.navigate("obra/${item.obra.id}") }
                        }
                        is ItemGrade.P -> CarrosselPromo(
                            vm.promos,
                            Modifier.padding(vertical = 14.dp).layout { medida, c ->
                                val extra = 30.dp.roundToPx()
                                val pl = medida.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
                                layout(c.maxWidth, pl.height) { pl.place(-extra / 2, 0) }
                            },
                        ) { p -> abrirLink(ctx, nav, p.link) }
                        ItemGrade.Lendo -> TodoMundoLendo(vm.maisLidas, nav)
                        ItemGrade.ParaVoce -> FeitoParaVoce(vm.paraVoce, nav, aoAjustar = { gostos = true }) { id -> vm.ocultar(id); Estado.avisar("Certo! Não vamos mais sugerir essa obra.") }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { RodapeGrade(vm.grade, vazio = "Nenhuma obra de ${NOME_TIPO[vm.tipo]} ainda 🌸") }
            }
            // Gêneros | Novos N  Completos  Em alta — fica parada no topo, por cima das capas
            // fileira de atalhos como no modelo (Genres | Daily N  Completed  Trending): parada no topo;
            // quando a tela rola, o fundo fica sólido para o texto não se misturar com as capas
            val rolou by remember { derivedStateOf { estadoGrade.firstVisibleItemIndex > 0 || estadoGrade.firstVisibleItemScrollOffset > 24 } }
            val fundoTopo by androidx.compose.animation.core.animateFloatAsState(if (rolou) 1f else 0f, tween(250), label = "fundoTopo")
            Row(
                Modifier.fillMaxWidth().height(44.dp)
                    .background(Brush.verticalGradient(0f to Fundo, 0.55f to Fundo.copy(alpha = 0.55f + 0.45f * fundoTopo), 1f to Fundo.copy(alpha = 0.9f * fundoTopo)))
                    .horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val sombra = TextStyle(shadow = Shadow(Color(0xCC000000), blurRadius = 6f))
                Row(Modifier.clip(RoundedCornerShape(50)).toque { generos = true }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_bussola), null, Modifier.size(21.dp), tint = Color.White)
                    Text("  Gêneros", fontSize = 16.5.sp, color = Color.White, style = sombra)
                }
                Box(Modifier.padding(start = 12.dp, end = 4.dp).width(1.5.dp).height(14.dp).background(Color(0xFF9A95A0)))
                Row(Modifier.padding(start = 14.dp).toque { nav.navigate("lista/novos") }.padding(vertical = 6.dp)) {
                    Text("Novos", fontSize = 16.5.sp, color = Color.White, style = sombra)
                    Text("N", Modifier.padding(start = 4.dp, top = 1.dp), color = VermelhoSelo, fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(22.dp))
                Text("Completos", Modifier.toque { nav.navigate("lista/completos") }.padding(vertical = 6.dp), fontSize = 16.5.sp, color = Color.White, style = sombra)
                Spacer(Modifier.width(22.dp))
                Text("Em alta", Modifier.toque { nav.navigate("lista/alta") }.padding(vertical = 6.dp), fontSize = 16.5.sp, color = Color.White, style = sombra)
                Spacer(Modifier.width(22.dp))
                Text("Aleatória", Modifier.toque {
                    escopo.launch { runCatching { Repo.aleatoria(Estado.tipo) }.getOrNull()?.let { nav.navigate("obra/$it") } ?: Estado.avisar("Nenhuma obra ainda.") }
                }.padding(vertical = 6.dp), fontSize = 16.5.sp, color = Color.White, style = sombra)
            }
            BotaoTopo(estadoGrade, Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp))
        }
        }
    }
    CarregarAoRolar(estadoGrade) { vm.grade.mais() }
    if (generos) FolhaGeneros(nav) { generos = false }
    if (gostos) FolhaGostos { salvou ->
        gostos = false
        if (salvou) { conviteFechado = true; vm.carregarParaVoce() }
    }
}

@Composable
fun CarregarAoRolar(estado: LazyGridState, aoChegar: () -> Unit) {
    LaunchedEffect(estado) {
        snapshotFlow { estado.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { ultimo -> if (ultimo >= estado.layoutInfo.totalItemsCount - 8) aoChegar() }
    }
}

@Composable
fun RodapeGrade(vm: GradeVM, vazio: String) {
    when {
        vm.carregando && vm.obras.isEmpty() -> EsqueletoGrade()
        vm.carregando -> Carregando()
        vm.erro != null -> Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(vm.erro ?: "", color = Mudo, fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            BotaoCinza("Tentar de novo", altura = 40.dp) { vm.reiniciar() }
        }
        vm.acabou && vm.obras.isEmpty() -> Text(vazio, Modifier.fillMaxWidth().padding(30.dp), color = Mudo, textAlign = TextAlign.Center)
        else -> Spacer(Modifier.height(10.dp))
    }
}

private data class Atalho(
    val nome: String, val fundo: Brush, val ponto: Boolean = false,
    val desenho: @Composable () -> Unit, val acao: () -> Unit,
)

/** Círculos de atalho (como "MoveYour Bookshelf", "Unlimited Library", "Current Reads"...). */
@Composable
private fun Atalhos(nav: NavController, historias: List<com.motiscan.app.dados.HistoriaObra> = emptyList()) {
    val escopo = rememberCoroutineScope()
    fun cor(vararg c: Long) = if (c.size == 1) Brush.linearGradient(listOf(Color(c[0]), Color(c[0]))) else Brush.linearGradient(c.map { Color(it) })
    val ck = Estado.checkin
    val lista = listOf(
        Atalho("Check-in diário", cor(0xFFB463E8, 0xFF6E2DB8), ponto = ck?.pode == true && ck.ativo, desenho = {
            Imagem(com.motiscan.app.R.drawable.mochi_almofada, Modifier.size(46.dp), escala = androidx.compose.ui.layout.ContentScale.Fit)
        }) { nav.navigate("checkin") },
        Atalho("Continuar lendo", cor(0xFFFF5BC0, 0xFFF0379A), ponto = Estado.leituras.isNotEmpty(), desenho = {
            Icon(Icons.Outlined.MenuBook, null, Modifier.size(30.dp), tint = Color.White)
        }) { nav.aba("minhas?aba=lendo") },
        Atalho("Minha lista", cor(0xFF7FD0FF, 0xFF3FA3F2), ponto = Estado.novidade, desenho = {
            Text("MINHA\nLISTA", fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFFF27A), textAlign = TextAlign.Center,
                style = TextStyle(shadow = Shadow(Color(0xFF1F4F9E), Offset(1.5f, 1.5f), 0f)))
        }) { nav.aba("minhas") },
        Atalho("Obras completas", cor(0xFF14123A), desenho = {
            Icon(Icons.Outlined.AllInclusive, null, Modifier.size(32.dp), tint = Color(0xFF8E7BFF))
        }) { nav.navigate("lista/completos") },
        Atalho("Capítulos novos", cor(0xFF1C0F1E), desenho = {
            Text("UP", fontSize = 25.sp, fontWeight = FontWeight.ExtraBold,
                style = TextStyle(brush = Brush.verticalGradient(listOf(Color(0xFFD78BFF), Color(0xFF8A3FE0)))))
        }) { nav.navigate("lista/novos") },
        Atalho("Em alta", cor(0xFF0D1A36), desenho = {
            Icon(Icons.Outlined.LocalFireDepartment, null, Modifier.size(32.dp), tint = Color(0xFF3D8BFF))
        }) { nav.navigate("lista/alta") },
        Atalho("Obra surpresa", cor(0xFF0C2418), desenho = {
            Text("N", fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF3EE08B))
        }) {
            escopo.launch { runCatching { Repo.aleatoria(Estado.tipo) }.getOrNull()?.let { nav.navigate("obra/$it") } ?: Estado.avisar("Nenhuma obra ainda.") }
        },
    )
    // a fileira vai até a borda da tela (sai da margem da grade), como no modelo
    LazyRow(
        Modifier.padding(top = 6.dp, bottom = 26.dp).layout { medida, c ->
            val extra = 30.dp.roundToPx()
            val p = medida.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
            layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
        },
        contentPadding = PaddingValues(horizontal = 9.dp),
    ) {
        // primeiro as obras: as que a pessoa acompanha (anel rosa + pontinho quando saiu capítulo) e as sugestões do dia
        items(historias.take(2), key = { "h${it.id}" }) { h ->  // só 2 obras: as que mais importam agora
            Column(Modifier.width(64.dp).apertar(0.88f) { nav.navigate("obra/${h.id}") }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(52.dp)) {
                    Box(
                        Modifier.fillMaxSize().clip(CircleShape)
                            .then(if (h.novo) Modifier.border(2.dp, Brush.linearGradient(listOf(Color(0xFFFF5BC0), Color(0xFFB463E8))), CircleShape).padding(3.dp).clip(CircleShape) else Modifier)
                            .background(Color(0xFF1A1619)),
                    ) { Imagem(h.capa, Modifier.fillMaxSize()) }
                    if (h.novo) Box(Modifier.align(Alignment.TopEnd).padding(top = 1.dp).size(7.dp).background(VermelhoSelo, CircleShape))
                }
                Text(
                    h.titulo, Modifier.padding(top = 4.dp), fontSize = 10.5.sp, lineHeight = 12.5.sp, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color(0xFFD2CCD4),
                )
            }
        }
        items(lista) { a ->
            Column(Modifier.width(64.dp).apertar(0.88f, a.acao), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(52.dp)) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(a.fundo), contentAlignment = Alignment.Center) { a.desenho() }
                    if (a.ponto) Box(Modifier.align(Alignment.TopEnd).padding(top = 1.dp).size(5.dp).background(VermelhoSelo, CircleShape))
                }
                Text(
                    a.nome, Modifier.padding(top = 4.dp), fontSize = 10.5.sp, lineHeight = 12.5.sp, textAlign = TextAlign.Center,
                    maxLines = 2, color = Color(0xFFD2CCD4),
                )
            }
        }
    }
}

// ================= Listas: Novos, Completos, Em alta =================
@Composable
fun TelaLista(nav: NavController, qual: String) {
    val tipo = Estado.tipo
    val (titulo, filtros, ordem) = when (qual) {
        "completos" -> Triple("Completos", arrayOf(*filtroTipo(tipo), "status" to "eq.completo"), "visualizacoes.desc")
        "alta" -> Triple("Em alta", filtroTipo(tipo), "visualizacoes.desc")
        else -> Triple("Novos capítulos", filtroTipo(tipo), "ultimo_cap_em.desc.nullslast,id.desc")
    }
    val vm: GradeVM = viewModel(key = "lista-$qual-$tipo") { GradeVM { de -> Repo.obras(*filtros, ordem = ordem, de = de) } }
    TelaGradeSimples(nav, titulo, NOME_TIPO[tipo], vm)
}

@Composable
fun TelaGenero(nav: NavController, id: Long) {
    val vm: GradeVM = viewModel(key = "genero-$id") { GradeVM { de -> Repo.obras("categoria_ids" to "cs.{$id}", ordem = "visualizacoes.desc", de = de) } }
    TelaGradeSimples(nav, Estado.nomeCat(id) ?: "Gênero", null, vm)
}

@Composable
private fun TelaGradeSimples(nav: NavController, titulo: String, direita: String?, vm: GradeVM) {
    val estado = rememberLazyGridState()
    Column(Modifier.fillMaxSize().background(Fundo)) {
        TopoVoltar(titulo, { nav.popBackStack() }, direita)
        LazyVerticalGrid(
            GridCells.Fixed(3), state = estado, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 15.dp, end = 15.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(vm.obras.size) { i -> val o = vm.obras[i]; CartaoCapa(o) { nav.navigate("obra/${o.id}") } }
            item(span = { GridItemSpan(maxLineSpan) }) { RodapeGrade(vm, "Nenhuma obra por aqui ainda 🌸") }
        }
    }
    CarregarAoRolar(estado) { vm.mais() }
}

/** "What Everyone's Reading" do modelo: faixa roxa pontilhada com capas que rolam para o lado. */
@Composable
private fun TodoMundoLendo(obras: List<Obra>, nav: NavController) {
    Box(
        Modifier.padding(top = 22.dp, bottom = 20.dp).layout { medida, c ->
            val extra = 30.dp.roundToPx()
            val p = medida.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
            layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
        }.clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF16103E), Color(0xFF221A62), Color(0xFF1B1452)))),
    ) {
        // pontinhos (meio-tom) mais fortes à esquerda, como no modelo
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val passo = 6.dp.toPx()
            var y = passo / 2
            while (y < size.height) {
                var x = passo / 2
                while (x < size.width) {
                    val forca = (1f - x / size.width).coerceIn(0f, 1f) * (0.35f + 0.65f * (y / size.height))
                    if (forca > 0.12f) drawCircle(Color(0xFF7D6BFF).copy(alpha = 0.10f + 0.22f * forca), radius = 0.6.dp.toPx() + 1.3.dp.toPx() * forca, center = Offset(x, y))
                    x += passo
                }
                y += passo
            }
        }
        Column(Modifier.padding(top = 16.dp, bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(2.5.dp).height(40.dp).background(Color(0xFF8E8899)))
                Column(Modifier.weight(1f).padding(start = 13.dp)) {
                    Text("O que todo mundo está lendo", fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                    Text("Em alta agora na MotiScan", fontSize = 12.sp, lineHeight = 15.sp, color = Color(0xFFA9A3C0), maxLines = 1)
                }
                Row(Modifier.toque { nav.navigate("lista/alta") }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Mais", fontSize = 13.sp, color = Color(0xFFE6E3EE))
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(22.dp), tint = Color.White)
                }
            }
            LazyRow(
                Modifier.padding(top = 16.dp),
                contentPadding = PaddingValues(horizontal = 23.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                items(obras, key = { it.id }) { o ->
                    Box(Modifier.width(90.dp)) { CartaoCapa(o, mostrarRodape = false) { nav.navigate("obra/${o.id}") } }
                }
            }
        }
    }
}


/** "Feito para você": recomendações do perfil (gosto pelas categorias + quem lê o mesmo também lê). */
@Composable
private fun FeitoParaVoce(itens: List<Pair<Obra, String>>, nav: NavController, aoAjustar: () -> Unit = {}, aoOcultar: (Long) -> Unit) {
    val perfil = Estado.perfilAtual
    Column(Modifier.padding(top = 22.dp, bottom = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (perfil != null) AvatarPerfil(perfil, 34.dp, borda = 1.5.dp)
            Column(Modifier.weight(1f).padding(start = if (perfil != null) 10.dp else 0.dp)) {
                Text(if (perfil != null) "Feito para ${perfil.nome}" else "Feito para você", fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(itens.firstOrNull()?.second?.ifBlank { null } ?: "Escolhidas pelo que você lê", fontSize = 12.sp, lineHeight = 15.sp, color = MudoClaro, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            // abre "Do que você gosta?" para ajustar os gêneros
            Text("Meus gostos", Modifier.clip(RoundedCornerShape(50)).toque(aoAjustar).background(Color(0xFF26242B)).padding(horizontal = 11.dp, vertical = 6.dp),
                fontSize = 12.sp, color = Color(0xFFE4E0E6))
        }
        LazyRow(
            Modifier.padding(top = 14.dp).layout { medida, c ->
                val extra = 30.dp.roundToPx()
                val p = medida.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
                layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
            },
            contentPadding = PaddingValues(horizontal = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            items(itens, key = { it.first.id }) { (o, motivo) ->
                // cada capa mostra o porquê da sugestão; o ✕ é o "não me interessa"
                Column(Modifier.width(104.dp).animateItem()) {
                    Box {
                        CartaoCapa(o, mostrarRodape = false) { nav.navigate("obra/${o.id}") }
                        Box(
                            Modifier.align(Alignment.TopEnd).size(30.dp).toque { aoOcultar(o.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(20.dp).clip(CircleShape).background(Color(0xA6000000)), contentAlignment = Alignment.Center) {
                                Text("×", fontSize = 13.sp, lineHeight = 13.sp, color = Color.White)
                            }
                        }
                    }
                    if (motivo.isNotBlank()) Text(
                        motivo, Modifier.padding(top = 3.dp), fontSize = 10.5.sp, lineHeight = 13.sp, color = IndigoTexto,
                        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * "Continuar lendo" no Início: as obras que a pessoa começou, na ordem da última leitura.
 * Toque abre o capítulo exatamente na página onde parou. Vem do aparelho e, com login, também da conta.
 */
@Composable
private fun ContinuarLendo(nav: NavController) {
    LaunchedEffect(Unit) { Continuar.carregar() }
    val locais = Continuar.itens
    var daConta by remember { mutableStateOf<List<ItemContinuar>>(emptyList()) }
    LaunchedEffect(Estado.leituras.size, locais.size) {
        val faltam = Estado.leituras.values
            .filter { l -> l.capitulo_id != null && l.progresso < 1f && locais.none { it.obra_id == l.obra_id } }
            .sortedByDescending { it.atualizado_em ?: "" }.take(12)
        if (faltam.isEmpty()) { daConta = emptyList(); return@LaunchedEffect }
        val obras = runCatching { Repo.obrasPorIds(faltam.map { it.obra_id }) }.getOrDefault(emptyList()).associateBy { it.id }
        daConta = faltam.mapNotNull { l ->
            val o = obras[l.obra_id] ?: return@mapNotNull null
            val em = runCatching { java.time.OffsetDateTime.parse(l.atualizado_em).toInstant().toEpochMilli() }.getOrDefault(0L)
            ItemContinuar(o.id, o.titulo, o.capa_url, l.capitulo_id!!, l.numero ?: 0.0, null, (l.progresso * 100).toInt(), 0, if (l.progresso > 0f) 100 else 0, em)
        }
    }
    val lista = (locais + daConta).distinctBy { it.obra_id }.filterNot { Continuar.oculto(it.obra_id, it.em) }.sortedByDescending { it.em }.take(15)
    // páginas dos capítulos sem foto guardada (lidos em outro aparelho ou antes desta versão): o cartão mostra o ponto onde parou
    val ctx = LocalContext.current
    var paginasDe by remember { mutableStateOf<Map<Long, List<String>>>(emptyMap()) }
    val semFoto = lista.filter { it.total > 0 && it.pagina_url == null && it.cap_id !in paginasDe && com.motiscan.app.dados.FotoParou.de(ctx, it) == null }
        .map { it.cap_id }.take(8)
    LaunchedEffect(semFoto) {
        if (semFoto.isNotEmpty()) paginasDe = paginasDe + runCatching { Repo.paginasDosCapitulos(semFoto) }.getOrDefault(semFoto.associateWith { emptyList() })
    }
    if (lista.isEmpty()) return
    Column(Modifier.padding(top = 4.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(Rosa))
            Text("Continuar lendo", Modifier.weight(1f).padding(start = 9.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Row(Modifier.toque { nav.aba("minhas?aba=lendo") }, verticalAlignment = Alignment.CenterVertically) {
                Text("Ver tudo", fontSize = 13.sp, color = Color(0xFFE6E3EE))
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = Color.White)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(lista, key = { it.obra_id }) { item -> CartaoContinuar(item, nav, paginasDe[item.cap_id]) }
        }
    }
}

@Composable
private fun CartaoContinuar(item: ItemContinuar, nav: NavController, paginas: List<String>? = null) {
    val ctx = LocalContext.current
    val telaProp = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenHeightDp.toFloat() / it.screenWidthDp.coerceAtLeast(1) }
    // a imagem do ponto onde parou: a foto guardada ao sair do leitor; sem ela, a própria página recortada no ponto
    val foto = remember(item.obra_id, item.cap_id, item.pagina, item.em) { com.motiscan.app.dados.FotoParou.de(ctx, item) }
    val urlPag = item.pagina_url ?: paginas?.takeIf { it.isNotEmpty() }?.let { ps ->
        if (item.total == 100) ps[((item.pagina / 100f) * ps.size).toInt().coerceIn(0, ps.size - 1)] else ps.getOrNull(item.pagina)
    }
    val pedido = remember(urlPag, item.frac, telaProp) {
        urlPag?.let {
            coil.request.ImageRequest.Builder(ctx).data(it)
                .size(coil.size.Size(coil.size.Dimension(360), coil.size.Dimension.Undefined))
                .transformations(com.motiscan.app.dados.RecorteParou(if (item.frac >= 0f) item.frac else 0f, telaProp))
                .crossfade(200).build()
        }
    }
    Column(Modifier.width(108.dp).apertar { nav.navigate("ler/${item.cap_id}") }) {
        Box(Modifier.width(108.dp).height(146.dp).clip(RoundedCornerShape(10.dp)).background(Cartao)) {
            // a capa da obra fica embaixo enquanto a imagem do ponto carrega
            Imagem(item.capa, Modifier.matchParentSize())
            if (item.total > 0 && (foto != null || pedido != null)) {
                coil.compose.AsyncImage(
                    model = foto ?: pedido, contentDescription = null, modifier = Modifier.matchParentSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter,
                )
            }
            // escurece embaixo para o texto aparecer
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xD9000000))))
            Text(
                "Cap. ${num(item.numero)}",
                Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(50)).background(Color(0xE6FF6FB5)).padding(horizontal = 7.dp, vertical = 2.dp),
                fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
            )
            // tirar da lista
            // área de toque maior (34dp) que o círculo, para acertar fácil
            Box(
                Modifier.align(Alignment.TopEnd).size(34.dp).toque { Continuar.remover(item.obra_id); Estado.avisar("Tirada do Continuar lendo") },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                    Text("×", fontSize = 15.sp, lineHeight = 15.sp, color = Color.White)
                }
            }
            val txt = when {
                item.total > 0 && item.total != 100 -> "pág. ${item.pagina + 1} de ${item.total}"
                item.total == 100 -> "${item.pagina}% lido"
                else -> "Começar ▸"
            }
            Text(txt, Modifier.align(Alignment.BottomStart).padding(start = 7.dp, bottom = 9.dp), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            // barrinha de progresso
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF)))
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(if (item.total == 100) item.pagina / 100f else item.fracao).height(3.dp).background(Rosa))
        }
        Text(item.obra_titulo, Modifier.padding(top = 6.dp), fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
    }
}
