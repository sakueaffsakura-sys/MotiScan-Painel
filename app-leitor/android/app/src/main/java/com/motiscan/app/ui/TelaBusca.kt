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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import com.motiscan.app.dados.TIPOS
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.lazy.LazyRow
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
import com.motiscan.app.dados.ItemVitrine
import com.motiscan.app.dados.Obra
import com.motiscan.app.dados.Prefs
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
    var tipo by mutableStateOf("")
    var resultados by mutableStateOf<List<Obra>?>(null); private set
    var top by mutableStateOf<List<Obra>>(emptyList()); private set
    private var tarefa: Job? = null
    var recentes by mutableStateOf(Prefs.buscasRecentes); private set
    /** termos que muita gente buscou esta semana */
    var emAltaBuscas by mutableStateOf<List<String>>(emptyList()); private set
    /** "você quis dizer" quando a busca não acha nada: texto e (se for obra) o id */
    var sugestao by mutableStateOf<Repo.SugestaoBusca?>(null); private set
    private var registro: Job? = null
    var generos by mutableStateOf<List<com.motiscan.app.dados.GeneroDestaque>>(emptyList()); private set
    fun carregarGeneros() {
        if (Estado.categorias.isEmpty()) return
        viewModelScope.launch { runCatching { Repo.generosPopulares() }.getOrNull()?.let { generos = it } }
    }

    /** Guarda o termo em "Pesquisas recentes" (o mais novo primeiro, até 10). */
    fun lembrar(t: String = termo, achou: Int? = null) {
        val x = t.trim()
        if (x.length < 2) return
        // conta a busca uma vez só, com o número certo de resultados (espera a busca em andamento terminar)
        registro?.cancel()
        val pendente = tarefa
        viewModelScope.launch {
            if (achou == null) pendente?.join()
            Repo.registrarBusca(x, achou ?: resultados?.size ?: 0)
        }
        recentes = (listOf(x) + recentes.filterNot { it.equals(x, ignoreCase = true) }).take(10)
        Prefs.buscasRecentes = recentes
    }
    fun esquecer(t: String?) {
        recentes = if (t == null) emptyList() else recentes - t
        Prefs.buscasRecentes = recentes
    }

    init {
        viewModelScope.launch { top = runCatching { Repo.topVistas() }.getOrDefault(emptyList()) }
        viewModelScope.launch { emAltaBuscas = runCatching { Repo.buscasEmAlta() }.getOrDefault(emptyList()) }
    }

    fun mudar(t: String) {
        termo = t
        tarefa?.cancel()
        registro?.cancel()
        sugestao = null
        if (t.isBlank()) { resultados = null; return }
        tarefa = viewModelScope.launch {
            delay(350)
            val r = runCatching { Repo.busca(t) }.getOrDefault(emptyList())
            resultados = r
            if (r.isEmpty()) {
                sugestao = runCatching { Repo.sugerirBusca(t) }.getOrNull()
                // parou de digitar e não achou nada: anota (a equipe vê o que as leitoras procuram e não temos)
                registro = viewModelScope.launch { delay(1500); if (termo == t) Repo.registrarBusca(t, 0) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelaBusca(nav: NavController) {
    val vm: BuscaVM = viewModel()
    var todosGeneros by remember { mutableStateOf(false) }
    LaunchedEffect(Estado.categorias.size, Estado.versaoFiltro) { vm.carregarGeneros() }
    if (todosGeneros) FolhaGeneros(nav) { todosGeneros = false }
    Column(Modifier.fillMaxSize().background(Fundo).barraStatus()) {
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
                    keyboardActions = KeyboardActions(onSearch = { vm.lembrar() }),
                )
            }
            // ⊗ branco como no modelo
            if (vm.termo.isNotEmpty()) Box(
                Modifier.size(22.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White).toque { vm.mudar("") },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Close, "Limpar", Modifier.size(15.dp), tint = Color(0xFF1C1B20)) }
        }
        val res = vm.resultados
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (vm.termo.isBlank()) {
                if (vm.recentes.isNotEmpty()) item {
                    BuscasRecentes(vm.recentes, aoTocar = { vm.mudar(it) }, aoRemover = { vm.esquecer(it) }, aoLimpar = { vm.esquecer(null) })
                }
                if (vm.emAltaBuscas.isNotEmpty()) item { BuscasEmAlta(vm.emAltaBuscas) { vm.mudar(it); vm.lembrar(it, achou = 1) } }
                item {
                    // no lugar do paredão de categorias: 8 cartões dos gêneros mais lidos + "Ver todos" (lista com busca)
                    Row(Modifier.fillMaxWidth().padding(start = 15.dp, end = 11.dp, top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Explorar gêneros", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("Ver todos ›", Modifier.toque { todosGeneros = true }.padding(4.dp), fontSize = 13.5.sp, color = Rosa)
                    }
                    CartoesGeneros(vm.generos, aoAbrir = { nav.navigate("genero/$it") }, aoVerTodos = { todosGeneros = true })
                    Text(stringResource(R.string.em_alta_buscas), Modifier.padding(start = 15.dp, top = 30.dp, bottom = 8.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                itemsIndexed(vm.top) { i, o -> LinhaRanking(i + 1, o) { nav.navigate("obra/${o.id}") } }
            } else {
                // Palavras relacionadas: gêneros com o termo + os gêneros mais comuns nos resultados
                val termoL = vm.termo.trim().lowercase()
                val relacionadas = (
                    Estado.categorias.filter { it.nome.lowercase().contains(termoL) } +
                        (res ?: emptyList()).flatMap { it.categoria_ids }.groupingBy { it }.eachCount().entries
                            .sortedByDescending { it.value }.mapNotNull { e -> Estado.categorias.firstOrNull { it.id == e.key } }
                    ).distinctBy { it.id }.filterNot { it.nome.equals("teste", true) }.take(12)
                if (relacionadas.isNotEmpty()) item {
                    Text("Palavras relacionadas", Modifier.padding(start = 15.dp, top = 10.dp, bottom = 10.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(contentPadding = PaddingValues(horizontal = 15.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(relacionadas, key = { it.id }) { c -> Chip(c.nome, tamanho = 15.sp) { nav.navigate("genero/${c.id}") } }
                    }
                }
                item { AbasTipoBusca(vm.tipo) { vm.tipo = it } }
                val lista = res?.filter { vm.tipo.isBlank() || it.combina(vm.tipo) }
                when {
                    lista == null -> item { Carregando() }
                    lista.isEmpty() -> item {
                        Column {
                            vm.sugestao?.let { s ->
                                // "você quis dizer": corrige erro de digitação
                                Row(
                                    Modifier.padding(start = 15.dp, end = 15.dp, top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF1C1B20)).toque {
                                            when {
                                                s.obraId != null -> { vm.lembrar(s.texto, achou = 1); nav.navigate("obra/${s.obraId}") }
                                                s.categoriaId != null -> nav.navigate("genero/${s.categoriaId}")
                                                else -> vm.mudar(s.texto)
                                            }
                                        }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Você quis dizer ", fontSize = 14.sp, color = Mudo)
                                    Text(s.texto, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Rosa2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("›", fontSize = 18.sp, color = Rosa2)
                                }
                            }
                            Vazio(Icons.Outlined.SearchOff, "Nada encontrado", "Tente outro nome ou procure pelas categorias. A equipe vê o que você procurou 💌")
                        }
                    }
                    else -> {
                        item {
                            Text(
                                "${lista.size} ${if (lista.size == 1) "resultado" else "resultados"}",
                                Modifier.padding(start = 15.dp, top = 18.dp, bottom = 22.dp), fontSize = 14.sp, color = Color(0xFF8E8A93),
                            )
                        }
                        items(lista, key = { it.id }) { o -> LinhaResultado(o) { vm.lembrar(); nav.navigate("obra/${o.id}") } }
                    }
                }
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
    var vitrine by mutableStateOf<List<ItemVitrine>>(emptyList()); private set
    var filtro by mutableStateOf("novos"); private set
    var cartoes by mutableStateOf<List<Obra>?>(null); private set

    init {
        viewModelScope.launch { promos = Repo.promos("lateral") }
        viewModelScope.launch {
            vitrine = runCatching {
                Repo.vitrine(null).ifEmpty { Repo.obras(ordem = "ultimo_cap_em.desc.nullslast", qtd = 10).map { ItemVitrine(it) } }
            }.getOrDefault(emptyList())
        }
        trocar("novos")
    }

    fun trocar(f: String) {
        filtro = f; cartoes = null
        viewModelScope.launch {
            cartoes = runCatching {
                when (f) {
                    "alta" -> runCatching { Repo.emAlta(null, 8) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: Repo.obras(ordem = "visualizacoes.desc", qtd = 8)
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
    LazyColumn(Modifier.fillMaxSize().background(Fundo).barraStatus(), contentPadding = PaddingValues(bottom = 24.dp)) {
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

/** Todos | Manhwa | Mangá | Manhua, com o traço embaixo da escolhida (como "All Comic Manga Novel"). */
@Composable
private fun AbasTipoBusca(tipo: String, aoTrocar: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 36.dp)) {
        Row {
            (listOf("" to "Todos") + TIPOS.map { (k, _) -> k to (NOME_TIPO[k] ?: k) }).forEach { (k, n) ->
                val sel = tipo == k
                Text(
                    n,
                    Modifier.padding(end = 16.dp).toque { aoTrocar(k) }
                        .drawBehind { if (sel) drawRect(Color.White, androidx.compose.ui.geometry.Offset(0f, size.height - 2.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 2.dp.toPx())) }
                        .padding(bottom = 12.dp),
                    fontSize = 16.sp, color = if (sel) Color.White else Color(0xFF8E8A93),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF3A3940)))
    }
}

/** Linha de resultado da busca igual ao modelo: capa, título, gêneros e "Tipo · N capítulos · Situação". */
@Composable
private fun LinhaResultado(o: Obra, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().toque(onClick).padding(start = 15.dp, end = 15.dp, bottom = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(70.dp).height(99.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF1A1619))) { Imagem(o.capa_url, Modifier.fillMaxSize()) }
        Column(Modifier.weight(1f).padding(start = 15.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                if (o.visualizacoes >= 100) Box(
                    Modifier.padding(top = 3.dp, end = 5.dp).size(13.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF3A3A40)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.LocalFireDepartment, null, Modifier.size(10.dp), tint = Color.White) }
                Text(o.titulo, fontSize = 16.5.sp, lineHeight = 20.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val generos = o.categoria_ids.mapNotNull { Estado.nomeCat(it) }.take(2)
            if (generos.isNotEmpty()) Text(generos.joinToString(" · "), Modifier.padding(top = 1.dp), fontSize = 12.sp, color = Color(0xFFB6B2BA), maxLines = 1)
            Spacer(Modifier.height(10.dp))
            val situacao = mapOf("em_andamento" to "Em andamento", "completo" to "Completo", "hiato" to "Em hiato")[o.status] ?: ""
            Text(
                listOf(NOME_TIPO[o.tipo] ?: o.tipo, "${o.totalCaps} ${if (o.totalCaps == 1L) "capítulo" else "capítulos"}", situacao).filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 12.sp, color = Color(0xFFB6B2BA), maxLines = 1,
            )
        }
    }
}
