package com.motiscan.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import com.motiscan.app.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.NOME_TIPO
import com.motiscan.app.dados.Obra
import com.motiscan.app.dados.Promo
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.num
import com.motiscan.app.dados.recente
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ================= BUSCA =================
class BuscaVM : ViewModel() {
    var termo by mutableStateOf(""); private set
    var resultados by mutableStateOf<List<Obra>?>(null); private set
    var top by mutableStateOf<List<Obra>>(emptyList()); private set
    private var tarefa: Job? = null

    init { viewModelScope.launch { top = runCatching { Repo.topVistas() }.getOrDefault(emptyList()) } }

    fun mudar(t: String) {
        termo = t
        tarefa?.cancel()
        if (t.isBlank()) { resultados = null; return }
        tarefa = viewModelScope.launch { delay(350); resultados = runCatching { Repo.busca(t) }.getOrDefault(emptyList()) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelaBusca(nav: NavController) {
    val vm: BuscaVM = viewModel()
    Column(Modifier.fillMaxSize().background(Fundo).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 10.dp, bottom = 6.dp).height(48.dp)
                .clip(RoundedCornerShape(24.dp)).background(Color(0xFF1C1B20)).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_nav_busca), null, Modifier.size(23.dp), tint = Color(0xFFCFCBD3))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (vm.termo.isEmpty()) Text(stringResource(R.string.buscar_dica), color = Color(0xFF8E8A93), fontSize = 15.5.sp, maxLines = 1)
                BasicTextField(
                    vm.termo, vm::mudar, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = Texto, fontSize = 15.5.sp, fontFamily = Poppins),
                    cursorBrush = SolidColor(Rosa), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
            }
            if (vm.termo.isNotEmpty()) Icon(Icons.Outlined.Close, null, Modifier.size(20.dp).toque { vm.mudar("") }, tint = Mudo)
        }
        val res = vm.resultados
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (vm.termo.isBlank()) {
                item {
                    Text(stringResource(R.string.categorias), Modifier.padding(start = 15.dp, top = 10.dp, bottom = 10.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        Modifier.padding(horizontal = 15.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) { Estado.categorias.forEach { c -> Chip(c.nome) { nav.navigate("genero/${c.id}") } } }
                    Text(stringResource(R.string.em_alta_buscas), Modifier.padding(start = 15.dp, top = 30.dp, bottom = 8.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                itemsIndexed(vm.top) { i, o -> LinhaRanking(i + 1, o) { nav.navigate("obra/${o.id}") } }
            } else if (res == null) {
                item { Carregando() }
            } else if (res.isEmpty()) {
                item { Vazio(Icons.Outlined.SearchOff, "Nada encontrado", "Tente outro nome ou procure pelas categorias.") }
            } else {
                items(res) { o -> LinhaRanking(null, o) { nav.navigate("obra/${o.id}") } }
            }
        }
    }
}

@Composable
private fun LinhaRanking(pos: Int?, o: Obra, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().toque(onClick).padding(horizontal = 15.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(56.dp).height(80.dp).clip(RoundedCornerShape(2.dp))) { Imagem(o.capa_url, Modifier.fillMaxSize()) }
        if (pos != null) Text("$pos", Modifier.width(42.dp), fontSize = 18.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        else Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(o.titulo, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val cat = o.categoria_ids.firstOrNull()?.let { Estado.nomeCat(it) }
            val extra = if (pos == null && o.ultimo_cap_num != null) " · Cap. ${num(o.ultimo_cap_num)}" else ""
            Text(listOfNotNull(NOME_TIPO[o.tipo], cat).joinToString(" · ") + extra, fontSize = 11.5.sp, color = Mudo)
        }
    }
}

// ================= DESTAQUES (como "Today's Offer") =================
class DestaquesVM : ViewModel() {
    var promos by mutableStateOf<List<Promo>>(emptyList()); private set
    var vitrine by mutableStateOf<List<Obra>>(emptyList()); private set
    var filtro by mutableStateOf("novos"); private set
    var cartoes by mutableStateOf<List<Obra>?>(null); private set

    init {
        viewModelScope.launch { promos = Repo.promos("lateral") }
        viewModelScope.launch {
            vitrine = runCatching {
                Repo.obras("destaque" to "eq.true", ordem = "visualizacoes.desc", qtd = 10)
                    .ifEmpty { Repo.obras(ordem = "ultimo_cap_em.desc.nullslast", qtd = 10) }
            }.getOrDefault(emptyList())
        }
        trocar("novos")
    }

    fun trocar(f: String) {
        filtro = f; cartoes = null
        viewModelScope.launch {
            cartoes = runCatching {
                when (f) {
                    "alta" -> Repo.obras(ordem = "visualizacoes.desc", qtd = 8)
                    "completos" -> Repo.obras("status" to "eq.completo", ordem = "visualizacoes.desc", qtd = 8)
                    else -> Repo.obras(ordem = "ultimo_cap_em.desc.nullslast", qtd = 8)
                }
            }.getOrDefault(emptyList())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TelaDestaques(nav: NavController) {
    val vm: DestaquesVM = viewModel()
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().background(Fundo).statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Text(stringResource(R.string.destaques_titulo), Modifier.padding(start = 15.dp, top = 12.dp, bottom = 18.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
        if (vm.promos.isNotEmpty()) item { CarrosselPromo(vm.promos) { p -> abrirLink(ctx, nav, p.link) } }
        item { Vitrine(vm.vitrine, Modifier.padding(start = 15.dp, end = 15.dp, top = 16.dp)) { nav.navigate("obra/$it") } }
        item {
            Text("Destaques da semana! Explore agora", Modifier.padding(start = 15.dp, top = 26.dp, bottom = 14.dp), fontSize = 17.5.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.padding(horizontal = 15.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                listOf("novos" to "Novos capítulos", "alta" to "Mais lidas", "completos" to "Completas").forEach { (k, n) ->
                    val sel = vm.filtro == k
                    Text(
                        n, Modifier.clip(RoundedCornerShape(30.dp)).border(1.dp, if (sel) Color(0xFF8E8A93) else Color(0xFF2E2D33), RoundedCornerShape(30.dp))
                            .toque { vm.trocar(k) }.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontSize = 13.5.sp, color = if (sel) Color.White else Color(0xFF8E8A93),
                    )
                }
            }
        }
        val cartoes = vm.cartoes
        if (cartoes == null) item { Carregando() }
        else items(cartoes) { o -> CartaoGrande(o) { nav.navigate("obra/${o.id}") } }
    }
}

@Composable
private fun CartaoGrande(o: Obra, onClick: () -> Unit) {
    Column(Modifier.padding(horizontal = 15.dp).padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color(0xFF1E1D23))) {
        Box(Modifier.fillMaxWidth().height(300.dp)) {
            Imagem(o.banner_url ?: o.capa_url, Modifier.fillMaxSize(), alinhamento = Alignment.TopCenter)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xFF1E1D23))))
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 15.dp, vertical = 6.dp)) {
                Text((NOME_TIPO[o.tipo] ?: "").uppercase(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(o.titulo.uppercase(), fontSize = 26.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!o.descricao.isNullOrBlank()) Text(o.descricao, Modifier.padding(top = 4.dp), fontSize = 12.5.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 8.dp)) {
                    if (o.ultimo_cap_num != null) SeloVitrine("CAP. ${num(o.ultimo_cap_num)}", Color(0xFF241F25), Color.White)
                    if (o.status == "completo") SeloVitrine("COMPLETO", Color(0xFF241F25), Color.White)
                    if (recente(o.ultimo_cap_em)) SeloVitrine("NOVO", Color(0xFF241F25), Verde)
                }
            }
        }
        Row(
            Modifier.padding(15.dp).fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF5A5A60)).toque(onClick),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("VER MAIS", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(24.dp))
        }
    }
}
