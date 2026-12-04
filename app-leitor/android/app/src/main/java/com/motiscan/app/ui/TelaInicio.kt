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
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.motiscan.app.dados.Obra
import com.motiscan.app.dados.POR_PAG
import com.motiscan.app.dados.Prefs
import com.motiscan.app.dados.Promo
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.TIPOS
import com.motiscan.app.dados.msgErro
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
    var destaques by mutableStateOf<List<Obra>>(emptyList()); private set
    var promos by mutableStateOf<List<Promo>>(emptyList()); private set
    val grade = GradeVM { de -> Repo.obras("tipo" to "eq.$tipo", ordem = "ultimo_cap_em.desc.nullslast,id.desc", de = de) }

    init { carregarTopo() }

    private fun carregarTopo() {
        viewModelScope.launch { destaques = runCatching { Repo.destaques(tipo) }.getOrDefault(emptyList()) }
        viewModelScope.launch { promos = Repo.promos("topo") }
    }

    fun trocarTipo(t: String) {
        if (t == tipo) return
        tipo = t; Estado.tipo = t; Prefs.tipo = t
        destaques = emptyList()
        carregarTopo(); grade.reiniciar()
    }

    fun recarregar() { carregarTopo(); grade.reiniciar() }
}

private sealed interface ItemGrade {
    data class O(val obra: Obra) : ItemGrade
    data class P(val promo: Promo, val n: Int) : ItemGrade
}

private fun montar(obras: List<Obra>, promos: List<Promo>): List<ItemGrade> {
    val lista = mutableListOf<ItemGrade>()
    obras.forEachIndexed { i, o ->
        lista += ItemGrade.O(o)
        if (i == 2 && promos.isNotEmpty()) lista += ItemGrade.P(promos[0], 0)
        if (i == 14 && promos.size > 1) lista += ItemGrade.P(promos[1], 1)
    }
    return lista
}

@Composable
fun TelaInicio(nav: NavController) {
    val vm: InicioVM = viewModel()
    val estadoGrade = rememberLazyGridState()
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(Fundo).statusBarsPadding()) {
        // COMIC MANGA NOVEL -> MANHWA MANGÁ MANHUA
        Row(Modifier.fillMaxWidth().padding(start = 15.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TIPOS.forEach { (k, n) ->
                Text(
                    n.uppercase(), Modifier.padding(end = 15.dp).toque { vm.trocarTipo(k); escopo.launch { estadoGrade.scrollToItem(0) } },
                    fontSize = 21.sp, fontWeight = FontWeight.Bold, color = if (k == vm.tipo) Color.White else Inativo,
                )
            }
            Spacer(Modifier.weight(1f))
            MochiLogo(Modifier.size(40.dp))
        }
        // Gêneros | Novos N  Completos  Em alta
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.toque { nav.aba("busca") }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Explore, null, Modifier.size(20.dp))
                Text(" Gêneros", fontSize = 15.5.sp)
            }
            Box(Modifier.padding(horizontal = 11.dp).width(1.dp).height(14.dp).background(Color(0xFF5C4F59)))
            Row(Modifier.toque { nav.navigate("lista/novos") }) {
                Text("Novos", fontSize = 15.5.sp)
                Text("N", Modifier.padding(start = 2.dp), color = Color(0xFFFF4F7D), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.width(20.dp))
            Text("Completos", Modifier.toque { nav.navigate("lista/completos") }, fontSize = 15.5.sp)
            Spacer(Modifier.width(20.dp))
            Text("Em alta", Modifier.toque { nav.navigate("lista/alta") }, fontSize = 15.5.sp)
        }
        FaixaAvisoPainel(Modifier.padding(start = 15.dp, end = 15.dp, bottom = 10.dp))
        val itens = montar(vm.grade.obras, vm.promos)
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = estadoGrade,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 15.dp, end = 15.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { Vitrine(vm.destaques) { nav.navigate("obra/$it") } }
            item(span = { GridItemSpan(maxLineSpan) }) { Atalhos(nav) }
            items(itens.size, span = { i -> if (itens[i] is ItemGrade.P) GridItemSpan(maxLineSpan) else GridItemSpan(1) }) { i ->
                when (val item = itens[i]) {
                    is ItemGrade.O -> CartaoCapa(item.obra) { nav.navigate("obra/${item.obra.id}") }
                    is ItemGrade.P -> FaixaPromo(item.promo, item.n) { abrirLink(ctx, nav, item.promo.link) }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { RodapeGrade(vm.grade, vazio = "Nenhuma obra de ${NOME_TIPO[vm.tipo]} ainda 🌸") }
        }
    }
    CarregarAoRolar(estadoGrade) { vm.grade.mais() }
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

private data class Atalho(val nome: String, val icone: ImageVector?, val letra: String?, val fundo: Color, val cor: Color, val acao: () -> Unit)

/** Círculos de atalho (como "Move your bookshelf", "Unlimited", "Current reads"...). */
@Composable
private fun Atalhos(nav: NavController) {
    val escopo = rememberCoroutineScope()
    val lista = listOf(
        Atalho("Continuar lendo", Icons.Outlined.MenuBook, null, Color(0xFFFF4FAE), Color.White) { nav.navigate("minhas?aba=lendo") { launchSingleTop = true } },
        Atalho("Minha lista", Icons.Outlined.Bookmarks, null, Color(0xFF241B3A), Color(0xFFB48CFF)) { nav.aba("minhas") },
        Atalho("Novos capítulos", null, "N", Color(0xFF0F2A1E), Verde) { nav.navigate("lista/novos") },
        Atalho("Em alta", Icons.Outlined.EmojiEvents, null, Color(0xFF2E1F0C), Color(0xFFFFB547)) { nav.navigate("lista/alta") },
        Atalho("Completos", Icons.Outlined.TaskAlt, null, Color(0xFF0E2230), Color(0xFF7FD4FF)) { nav.navigate("lista/completos") },
        Atalho("Obra surpresa", Icons.Outlined.Shuffle, null, Color(0xFF2E0F1C), Color(0xFFFF7FA8)) {
            escopo.launch { runCatching { Repo.aleatoria(Estado.tipo) }.getOrNull()?.let { nav.navigate("obra/$it") } ?: Estado.avisar("Nenhuma obra ainda.") }
        },
    )
    LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(lista) { a ->
            Column(Modifier.width(66.dp).toque(a.acao), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(54.dp).background(a.fundo, CircleShape), contentAlignment = Alignment.Center) {
                    if (a.icone != null) Icon(a.icone, null, Modifier.size(28.dp), tint = a.cor)
                    else Text(a.letra ?: "", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = a.cor)
                    if (a.nome == "Continuar lendo" && Estado.leituras.isNotEmpty()) {
                        Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(Vermelho, CircleShape))
                    }
                }
                Text(a.nome, Modifier.padding(top = 5.dp), fontSize = 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}

// ================= Listas: Novos, Completos, Em alta =================
@Composable
fun TelaLista(nav: NavController, qual: String) {
    val tipo = Estado.tipo
    val (titulo, filtros, ordem) = when (qual) {
        "completos" -> Triple("Completos", arrayOf("tipo" to "eq.$tipo", "status" to "eq.completo"), "visualizacoes.desc")
        "alta" -> Triple("Em alta", arrayOf("tipo" to "eq.$tipo"), "visualizacoes.desc")
        else -> Triple("Novos capítulos", arrayOf("tipo" to "eq.$tipo"), "ultimo_cap_em.desc.nullslast,id.desc")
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
