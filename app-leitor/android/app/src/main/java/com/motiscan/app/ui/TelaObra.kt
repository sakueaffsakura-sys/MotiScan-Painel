package com.motiscan.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.motiscan.app.R
import com.motiscan.app.dados.Capitulo
import com.motiscan.app.dados.Downloads
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.LINK_WEB
import com.motiscan.app.dados.NOME_TIPO
import com.motiscan.app.dados.Obra
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.atras
import com.motiscan.app.dados.dataCurta
import com.motiscan.app.dados.msgErro
import com.motiscan.app.dados.num
import com.motiscan.app.dados.recente
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class ObraVM(val id: Long) : ViewModel() {
    var obra by mutableStateOf<Obra?>(null); private set
    var caps by mutableStateOf<List<Capitulo>>(emptyList()); private set
    var voto by mutableStateOf(0)
    var erro by mutableStateOf<String?>(null); private set
    var carregando by mutableStateOf(true); private set
    var previa by mutableStateOf<List<String>?>(null); private set
    var parecidas by mutableStateOf<List<Obra>>(emptyList()); private set

    init { carregar() }

    fun carregar() {
        carregando = true
        viewModelScope.launch {
            try {
                coroutineScope {
                    val o = async { Repo.obra(id) }
                    val c = async { Repo.capitulos(id) }
                    obra = o.await(); caps = c.await()
                }
                erro = if (obra == null) "Obra não encontrada" else null
                obra?.let { ob -> if (parecidas.isEmpty()) launch { parecidas = runCatching { Repo.parecidas(ob) }.getOrDefault(emptyList()) } }
                if (Estado.logado) voto = runCatching { Repo.meuVoto(id) }.getOrDefault(0)
                Repo.contarVisualizacao(id)
            } catch (e: Exception) {
                erro = msgErro(e)
            } finally {
                carregando = false
            }
        }
    }

    private var buscandoPrevia = false
    fun carregarPrevia() {
        if (previa != null || caps.isEmpty() || buscandoPrevia) return
        buscandoPrevia = true
        viewModelScope.launch { previa = runCatching { Repo.capitulo(caps.first().id)?.paginas?.take(8) ?: emptyList() }.getOrDefault(emptyList()) }
    }
}

@Composable
fun TelaObra(nav: NavController, id: Long, abaInicial: String) {
    val vm: ObraVM = viewModel(key = "obra-$id") { ObraVM(id) }
    val o = vm.obra
    if (o == null) {
        Box(Modifier.fillMaxSize().background(Fundo)) {
            if (vm.carregando) Carregando(Modifier.align(Alignment.Center))
            else Vazio(
                if (vm.erro?.contains("conexão") == true) Icons.Outlined.WifiOff else Icons.Outlined.MenuBook,
                vm.erro ?: "Obra não encontrada", "Verifique sua internet. Capítulos baixados abrem em Minhas Obras › Downloads.",
                Modifier.align(Alignment.Center), botao = "Tentar de novo",
            ) { vm.carregar() }
            Box(Modifier.barraStatus().padding(6.dp).size(44.dp).toque { nav.popBackStack() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.ChevronLeft, null, Modifier.size(34.dp))
            }
        }
        return
    }
    ConteudoObra(nav, vm, o, abaInicial)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConteudoObra(nav: NavController, vm: ObraVM, o: Obra, abaInicial: String) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var aba by rememberSaveable { mutableStateOf(if (abaInicial == "previa") "previa" else "capitulos") }
    var crescente by rememberSaveable { mutableStateOf(true) }
    var folha by remember { mutableStateOf<String?>(null) } // sinopse | download | denuncia
    var folhaGemas by remember { mutableStateOf<Capitulo?>(null) }
    // capítulo pago e não desbloqueado abre a folha de gemas
    val abrirCap: (Capitulo) -> Unit = { c -> if (Estado.bloqueado(c)) folhaGemas = c else nav.navigate("ler/${c.id}") }
    val lista = rememberLazyListState()
    val densidade = LocalDensity.current
    val larguraTela = LocalConfiguration.current.screenWidthDp.dp
    val alturaCapa = larguraTela * 0.95f
    val solida by remember { derivedStateOf { lista.firstVisibleItemIndex > 0 || lista.firstVisibleItemScrollOffset > with(densidade) { (alturaCapa - 140.dp).toPx() } } }
    val abasPresas by remember { derivedStateOf { lista.firstVisibleItemIndex >= 2 } }
    val generos = o.categoria_ids.mapNotNull { Estado.nomeCat(it) }
    val fav = Estado.favoritos[o.id]
    val leitura = Estado.leituras[o.id]
    val lidos = leitura?.lidos?.toSet() ?: emptySet()
    // onde parou: primeiro o que está no aparelho (sabe até a página), depois o que está na conta
    val noAparelho = remember(o.id, com.motiscan.app.dados.Continuar.itens.size) { com.motiscan.app.dados.Continuar.daObra(o.id) }
    val continuar = (noAparelho?.cap_id ?: leitura?.capitulo_id)?.let { cid -> vm.caps.firstOrNull { it.id == cid } }
    val paginaParou = noAparelho?.takeIf { it.cap_id == continuar?.id && it.pagina > 0 && it.total > 0 }?.pagina
    val caps = if (crescente) vm.caps else vm.caps.reversed()
    val trocarAba: (String) -> Unit = { nova -> aba = nova; if (nova == "previa") vm.carregarPrevia() }
    androidx.compose.runtime.LaunchedEffect(aba, vm.caps.size) { if (aba == "previa") vm.carregarPrevia() }
    // obra +18: confirma a idade na primeira vez
    var pedir18 by remember(o.id) { mutableStateOf(o.classificacao == "18" && !com.motiscan.app.dados.Prefs.confirmou18) }
    if (pedir18) Aviso18(aoConfirmar = { com.motiscan.app.dados.Prefs.confirmou18 = true; pedir18 = false }, aoVoltar = { pedir18 = false; nav.popBackStack() })

    Box(Modifier.fillMaxSize().background(Fundo)) {
        LazyColumn(state = lista, modifier = Modifier.fillMaxSize()) {
            // 0: capa + informações
            item { Cabecalho(o, generos, alturaCapa, vm.voto, rolagem = { if (lista.firstVisibleItemIndex == 0) lista.firstVisibleItemScrollOffset.toFloat() else 0f }, aoVotar = { v ->
                if (Estado.exigirLogin("Entre para avaliar a obra.")) {
                    val novo = if (vm.voto == v) 0 else v
                    vm.voto = novo
                    escopo.launch { runCatching { Repo.votar(o.id, novo) } }
                }
            }, aoSinopse = { folha = "sinopse" }) }
            // 1: abas
            item { AbasObra(aba, vm.caps.size, trocarAba) }
            // previsão do próximo capítulo (pelo ritmo de lançamento da obra)
            if (aba != "previa" && o.status == "em_andamento") previsaoCapitulo(vm.caps)?.let { pv -> item(key = "previsao") { CartaoPrevisao(pv) } }

            if (aba == "previa") {
                item {
                    var aberta by remember { mutableStateOf(false) }
                    Box(
                        Modifier.padding(start = 15.dp, end = 15.dp, top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF26232B)).border(1.dp, Color(0xFF3A3540), RoundedCornerShape(14.dp)).toque { aberta = !aberta }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Column(Modifier.padding(end = 26.dp)) {
                            Text(generos.ifEmpty { listOfNotNull(NOME_TIPO[o.tipo]) }.joinToString(" • "), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(10.dp))
                            Text(o.descricao ?: "Sem sinopse.", fontSize = 13.5.sp, color = Color(0xFFDDD2DA), maxLines = if (aberta) 100 else 3, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
                        }
                        Icon(if (aberta) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, Modifier.align(Alignment.BottomEnd).size(22.dp))
                    }
                    Spacer(Modifier.height(26.dp))
                }
                val pags = vm.previa
                if (pags == null) item { Carregando() }
                else {
                    items(pags) { p -> PaginaImagem(p) }
                    if (vm.caps.isNotEmpty()) item {
                        Box(Modifier.padding(15.dp)) {
                            BotaoGradiente("Continuar lendo o Capítulo ${num(vm.caps.first().numero)}") { abrirCap(vm.caps.first()) }
                        }
                    }
                }
            } else {
                item {
                    Row(Modifier.padding(start = 9.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        BotaoAcao(if (fav != null) R.drawable.ic_check_fino else R.drawable.ic_adicionar, fav != null) {
                            if (!Estado.exigirLogin("Entre para salvar obras na sua lista.")) return@BotaoAcao
                            escopo.launch {
                                try {
                                    if (fav != null) { Repo.desfavoritar(o.id); Estado.favoritos.remove(o.id); Estado.avisar("Removida da sua lista") }
                                    else { Estado.favoritos[o.id] = Repo.favoritar(o.id, false); Estado.avisar("Salva na sua lista 💗") }
                                } catch (e: Exception) { Estado.avisar(msgErro(e)) }
                            }
                        }
                        BotaoAcao(if (fav?.alertas == true) R.drawable.ic_sino_cheio else R.drawable.ic_sino, fav?.alertas == true) {
                            if (!Estado.exigirLogin("Entre para receber notificações de capítulos novos.")) return@BotaoAcao
                            escopo.launch {
                                try {
                                    if (fav == null) Estado.favoritos[o.id] = Repo.favoritar(o.id, true)
                                    else { Repo.mudarAlertas(o.id, !fav.alertas); Estado.favoritos[o.id] = fav.copy(alertas = !fav.alertas) }
                                    Estado.avisar(if (Estado.favoritos[o.id]?.alertas == true) "Notificações ativadas 🔔" else "Notificações desativadas")
                                } catch (e: Exception) { Estado.avisar(msgErro(e)) }
                            }
                        }
                        BotaoAcao(R.drawable.ic_baixar, false) { folha = "download" }
                        // 4º ícone do modelo (galeria): abre a prévia; segurar denuncia
                        BotaoAcao(R.drawable.ic_galeria, false, aoSegurar = { if (Estado.exigirLogin("Entre para enviar uma denúncia.")) folha = "denuncia" }) { trocarAba("previa") }
                    }
                }
                item {
                    val ritmo = when {
                        o.status == "completo" -> "Completo"
                        o.status == "hiato" -> "Em hiato"
                        o.ultimo_cap_em != null -> "Novo capítulo ${atras(o.ultimo_cap_em)}"
                        else -> "Em andamento"
                    }
                    Text(ritmo, Modifier.padding(start = 15.dp, top = 12.dp), fontSize = 13.5.sp, color = Verde)
                    if (o.classificacao == "18") Row(Modifier.padding(start = 15.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Conteúdo ", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("+18", Modifier.clip(RoundedCornerShape(6.dp)).background(Gradiente).padding(horizontal = 10.dp, vertical = 3.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        val alvo = continuar ?: vm.caps.firstOrNull()
                        // como o "Unlock all" do modelo: se houver capítulo pago, desbloqueia todos
                        val primeiroPago = vm.caps.firstOrNull { Estado.bloqueado(it) }
                        Box(
                            Modifier.height(30.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF4A4950))
                                .toque { if (primeiroPago != null) folhaGemas = primeiroPago else alvo?.let(abrirCap) }.padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                when {
                                    primeiroPago != null -> "Desbloquear tudo"
                                    continuar != null -> "Continuar · Cap. ${num(continuar.numero)}" + (paginaParou?.let { " · pág. ${it + 1}" } ?: "")
                                    vm.caps.isNotEmpty() -> "Ler do começo"
                                    else -> "Em breve"
                                },
                                fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.toque { crescente = !crescente }, verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_ordenar), null, Modifier.size(17.dp))
                            Text("Ordenar", fontSize = 14.sp)
                        }
                    }
                }
                if (caps.isEmpty()) item { Vazio(Icons.Outlined.HourglassEmpty, "Capítulos em breve", "Ative as notificações para saber quando sair.") }
                itemsIndexed(caps, key = { _, c -> c.id }) { i, c ->
                    if (i == 2) {
                        val discord = Estado.config["discord"]
                        if (!discord.isNullOrBlank()) FaixaDiscord { abrirExterno(ctx, discord) }
                    }
                    LinhaCapitulo(o, c, lido = c.numero in lidos, atual = continuar?.id == c.id) { abrirCap(c) }
                }
            }
            if (vm.parecidas.isNotEmpty()) item(key = "parecidas") { ObrasParecidas(vm.parecidas) { id ->
                // abre a outra obra NO LUGAR desta: o "voltar" vai para onde você estava antes (ex.: Início), não para a obra anterior
                nav.navigate("obra/$id") { popUpTo("obra/{id}?aba={aba}") { inclusive = true }; launchSingleTop = true }
            } }
            item { Spacer(Modifier.height(40.dp)); Spacer(Modifier.barraNavegacao()) }
        }

        // barra do topo: transparente sobre a capa, escura depois de rolar (e mostra as abas)
        Column(Modifier.fillMaxWidth().background(if (solida) Fundo else Color.Transparent)) {
            Row(Modifier.fillMaxWidth().barraStatus().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).toque { nav.popBackStack() }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_voltar), "Voltar", Modifier.size(30.dp), tint = Color.White)
                }
                Text(if (solida) o.titulo else "", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.size(46.dp).toque { compartilhar(ctx, "Leia ${o.titulo} na MotiScan 🌸 $LINK_WEB${o.id}") }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_compartilhar), "Compartilhar", Modifier.size(28.dp), tint = Color.White)
                }
            }
            if (abasPresas) AbasObra(aba, vm.caps.size, trocarAba)
        }
    }

    when (folha) {
        "sinopse" -> ModalBottomSheet(onDismissRequest = { folha = null }, containerColor = Fundo2) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 26.dp).barraNavegacao()) {
                Text(o.titulo, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(generos.joinToString(" · "), Modifier.padding(top = 2.dp, bottom = 14.dp), fontSize = 13.sp, color = Mudo)
                Text(o.descricao ?: "Sem sinopse.", fontSize = 14.sp, color = Color(0xFFDDD0D8), lineHeight = 20.sp)
                if (generos.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Generos(o, nav) { folha = null }
                }
            }
        }
        "download" -> FolhaDownload(o, vm.caps.filter { !Estado.bloqueado(it) }, lidos) { folha = null }
        "denuncia" -> FolhaDenuncia(o.id, null, o.titulo) { folha = null }
    }
    folhaGemas?.let { c -> FolhaGemas(c, vm.caps, o.capa_url, { folhaGemas = null }) { lib -> nav.navigate("ler/${lib.id}") } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Generos(o: Obra, nav: NavController, aoAbrir: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        o.categoria_ids.forEach { id -> Estado.nomeCat(id)?.let { n -> Chip(n) { aoAbrir(); nav.navigate("genero/$id") } } }
    }
}

@Composable
private fun Cabecalho(o: Obra, generos: List<String>, alturaCapa: Dp, voto: Int, rolagem: () -> Float = { 0f }, aoVotar: (Int) -> Unit, aoSinopse: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        // capa com efeito parallax: rola mais devagar que a página e aproxima de leve
        Box(Modifier.fillMaxWidth().height(alturaCapa).clipToBounds()) {
            Imagem(
                o.capa_url ?: o.banner_url,
                Modifier.fillMaxSize().graphicsLayer {
                    val r = rolagem()
                    translationY = r * 0.45f
                    val z = 1f + (r / size.height.coerceAtLeast(1f)) * 0.08f
                    scaleX = z; scaleY = z
                },
                alinhamento = Alignment.TopCenter,
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.42f to Color.Transparent, 0.72f to Color(0xB30B0509), 1f to Fundo)))
        }
        Column(Modifier.padding(top = alturaCapa - 118.dp).padding(horizontal = 15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (o.classificacao != "livre") {
                    Text(
                        "${o.classificacao}+", Modifier.border(1.dp, Color(0xFFD8CDD4), RoundedCornerShape(3.dp)).padding(horizontal = 3.dp),
                        fontSize = 9.5.sp, fontWeight = FontWeight.Bold, lineHeight = 13.sp,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(listOfNotNull(generos.firstOrNull(), NOME_TIPO[o.tipo]).joinToString(" · "), fontSize = 13.sp)
            }
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.Top) {
                Text(o.titulo, Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp)
                Spacer(Modifier.width(10.dp))
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BotaoVoto(R.drawable.ic_curtir, voto == 1) { aoVotar(1) }
                    BotaoVoto(R.drawable.ic_nao_curtir, voto == -1) { aoVotar(-1) }
                }
            }
            val autores = listOfNotNull(o.autor, o.artista).distinct().joinToString(", ")
            if (autores.isNotBlank()) Text("Por $autores", Modifier.padding(top = 4.dp), fontSize = 12.5.sp, color = Color(0xFF9A8F97), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).toque(aoSinopse), verticalAlignment = Alignment.CenterVertically) {
                Text(o.descricao ?: "Sem sinopse.", Modifier.weight(1f), fontSize = 13.sp, color = Color(0xFFE9DFE6), maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun BotaoVoto(icone: Int, ativo: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(CircleShape).background(if (ativo) Color(0xFF3A1830) else Color(0xFF2A2629)).toque(onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icone), null, Modifier.size(17.dp), tint = if (ativo) Rosa else Color.White)
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun BotaoAcao(icone: Int, ativo: Boolean, aoSegurar: (() -> Unit)? = null, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).combinedClickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null,
            onLongClick = aoSegurar, onClick = onClick,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icone), null, Modifier.size(28.dp), tint = if (ativo) Rosa else Color.White)
    }
}

@Composable
private fun AbasObra(aba: String, total: Int, aoTrocar: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Fundo)) {
        Row(Modifier.padding(start = 15.dp, top = 18.dp)) {
            listOf("previa", "capitulos").forEach { k ->
                val sel = aba == k
                Text(
                    buildAnnotatedString {
                        if (k == "previa") append("Prévia") else { append("Capítulos "); withStyle(SpanStyle(color = Lilas)) { append("$total") } }
                    },
                    Modifier.padding(end = 26.dp).toque { aoTrocar(k) }
                        .drawBehind { if (sel) drawRect(Color.White, Offset(0f, size.height - 2.5.dp.toPx()), Size(size.width, 2.5.dp.toPx())) }
                        .padding(bottom = 9.dp),
                    fontSize = 16.5.sp, color = if (sel) Color.White else Color(0xFF8D8290),
                )
            }
        }
        HorizontalDivider(color = Color(0xFF2A2530))
    }
}

@Composable
private fun LinhaCapitulo(o: Obra, c: Capitulo, lido: Boolean, atual: Boolean, onClick: () -> Unit) {
    val baixado = Downloads.itens.containsKey(c.id)
    val prog = Downloads.progresso[c.id]
    Row(
        Modifier.fillMaxWidth().background(if (atual) Rosa.copy(alpha = 0.07f) else Color.Transparent).toque(onClick).padding(horizontal = 15.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(75.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF1E171D))) {
            // capa inteligente: o melhor pedaço do capítulo (calculada uma vez e guardada no banco para todo mundo)
            val mini = Miniaturas.prontas[c.id] ?: c.capitulo_miniaturas
            val ctxMini = LocalContext.current
            if (mini == null && !Estado.bloqueado(c)) androidx.compose.runtime.LaunchedEffect(c.id) {
                Miniaturas.calcular(ctxMini, c, picante = o.classificacao == "18")
            }
            when {
                // com rosto: aproxima no rosto (zoom em volta do ponto do rosto); sem rosto: só o recorte
                mini != null -> Imagem(
                    mini.url,
                    Modifier.fillMaxSize().graphicsLayer {
                        val z = 1f / mini.zoom.coerceIn(0.3f, 1f)
                        scaleX = z; scaleY = z
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(mini.fx, mini.fy)
                    },
                    alinhamento = androidx.compose.ui.BiasAlignment(0f, mini.y * 2f - 1f),
                )
                Miniaturas.calculando[c.id] == true -> Box(Modifier.fillMaxSize().brilho())
                else -> Imagem(c.miniatura ?: o.capa_url, Modifier.fillMaxSize(), alinhamento = Alignment.TopCenter)
            }
        }
        Column(Modifier.weight(1f).padding(start = 11.dp)) {
            Text(
                "Capítulo ${num(c.numero)}" + (c.titulo?.let { " — $it" } ?: ""),
                fontSize = 15.sp, color = if (lido) Color(0xFF8A7F88) else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // data + tempo estimado de leitura (páginas × média real de segundos por página)
            val minutos = if (c.qtd_paginas > 0) kotlin.math.max(1, kotlin.math.round(c.qtd_paginas * Estado.segundosPorPagina / 60.0).toInt()) else 0
            Text(dataCurta(c.created_at) + if (minutos > 0) "  ·  ~$minutos min" else "", fontSize = 10.5.sp, color = Color(0xFF8D8290))
            Spacer(Modifier.height(9.dp))
            when {
                else -> SeloPreco(c, lido)
            }
        }
        when {
            prog != null -> Text(prog, fontSize = 11.sp, color = Mudo)
            baixado -> Icon(Icons.Outlined.CheckCircle, "Baixado", Modifier.size(20.dp), tint = Verde)
        }
    }
}

@Composable
private fun FaixaDiscord(onClick: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 15.dp, vertical = 8.dp).fillMaxWidth().height(47.dp).clip(RoundedCornerShape(3.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF0B0E36), Color(0xFF15124A), Color(0xFF1B1259)))).toque(onClick),
    ) {
        // estrelinhas do fundo
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val pts = listOf(0.04f to 0.2f, 0.12f to 0.75f, 0.22f to 0.35f, 0.31f to 0.85f, 0.45f to 0.15f, 0.52f to 0.7f, 0.61f to 0.3f, 0.7f to 0.8f, 0.76f to 0.18f)
            pts.forEachIndexed { i, (x, y) ->
                drawCircle(Color.White.copy(alpha = if (i % 2 == 0) 0.55f else 0.3f), radius = if (i % 3 == 0) 1.3f else 0.9f, center = androidx.compose.ui.geometry.Offset(size.width * x, size.height * y))
            }
        }
        Row(Modifier.align(Alignment.CenterStart).padding(start = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                buildAnnotatedString { append("Leia e converse no "); withStyle(SpanStyle(color = Color(0xFF7C8BFF))) { append("Discord") } },
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            )
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = Color.White)
        }
        // planetinha com anel (o mochi no lugar do "M")
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(58.dp).offset(y = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(46.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Brush.radialGradient(listOf(Color(0xFF6A5CFF), Color(0xFF2A1F8F)))), contentAlignment = Alignment.Center) {
                Imagem(R.drawable.moti, Modifier.size(34.dp), escala = ContentScale.Fit)
            }
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                drawOval(Color(0xCCB7C0FF), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height * 0.38f), size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.26f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            }
        }
    }
}

/** Escolher capítulos para baixar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolhaDownload(o: Obra, caps: List<Capitulo>, lidos: Set<Double>, fechar: () -> Unit) {
    val marcados = remember { mutableStateListOf<Long>() }
    ModalBottomSheet(onDismissRequest = fechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Fundo2) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).barraNavegacao()) {
            Text("Baixar capítulos", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Leia sem internet. ${caps.size} capítulos disponíveis.", Modifier.padding(top = 2.dp, bottom = 14.dp), fontSize = 13.sp, color = Mudo)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotaoCinza("Marcar todos", altura = 38.dp) { marcados.clear(); marcados.addAll(caps.filter { !Downloads.itens.containsKey(it.id) }.map { it.id }) }
                BotaoCinza("Só não lidos", altura = 38.dp) { marcados.clear(); marcados.addAll(caps.filter { it.numero !in lidos && !Downloads.itens.containsKey(it.id) }.map { it.id }) }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.height(340.dp)) {
                items(caps, key = { it.id }) { c ->
                    val ja = Downloads.itens.containsKey(c.id)
                    Row(Modifier.fillMaxWidth().toque { if (!ja) { if (c.id in marcados) marcados.remove(c.id) else marcados.add(c.id) } }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = ja || c.id in marcados, enabled = !ja,
                            onCheckedChange = { if (it) marcados.add(c.id) else marcados.remove(c.id) },
                            colors = CheckboxDefaults.colors(checkedColor = Rosa, checkmarkColor = Color.White, disabledCheckedColor = Verde),
                        )
                        Text("Capítulo ${num(c.numero)}", Modifier.weight(1f), fontSize = 15.sp)
                        Text(if (ja) "Baixado" else Downloads.progresso[c.id] ?: "", fontSize = 12.sp, color = Mudo)
                    }
                    HorizontalDivider(color = Linha)
                }
            }
            Spacer(Modifier.height(12.dp))
            BotaoGradiente(if (marcados.isEmpty()) "Marque os capítulos" else "Baixar ${marcados.size} capítulo(s)", ativo = marcados.isNotEmpty()) {
                val escolhidos = caps.filter { it.id in marcados }
                Estado.avisar("Baixando ${escolhidos.size} capítulo(s)…")
                Downloads.baixar(o, escolhidos) { ok -> Estado.avisar(if (ok > 0) "$ok capítulo(s) baixado(s) ✔" else "Nada foi baixado.") }
                fechar()
            }
        }
    }
}

/** Denunciar obra ou capítulo (vai para a aba Denúncias do painel). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FolhaDenuncia(obraId: Long, capId: Long?, titulo: String, fechar: () -> Unit) {
    var motivo by remember { mutableStateOf("") }
    var detalhe by remember { mutableStateOf("") }
    val escopo = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = fechar, containerColor = Fundo2) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).barraNavegacao()) {
            Text("Denunciar", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(titulo + if (capId != null) " · este capítulo" else "", Modifier.padding(top = 2.dp, bottom = 14.dp), fontSize = 13.sp, color = Mudo)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Páginas faltando", "Imagens quebradas", "Ordem errada", "Capítulo errado", "Conteúdo impróprio", "Outro").forEach { m ->
                    Chip(m, ativo = motivo == m) { motivo = m }
                }
            }
            Spacer(Modifier.height(14.dp))
            CampoTexto(detalhe, { detalhe = it }, "Detalhes (opcional)", Icons.Outlined.Flag)
            Spacer(Modifier.height(14.dp))
            BotaoGradiente("Enviar denúncia", ativo = motivo.isNotEmpty()) {
                val texto = listOf(motivo, detalhe.trim()).filter { it.isNotEmpty() }.joinToString(" — ")
                escopo.launch {
                    val r = runCatching { Repo.denunciar(obraId, capId, texto) }
                    Estado.avisar(if (r.isSuccess) "Denúncia enviada. Obrigado! 🌸" else msgErro(r.exceptionOrNull()!!))
                    fechar()
                }
            }
        }
    }
}

/** Página de capítulo em largura total (prévia e leitor). */
@Composable
fun PaginaImagem(modelo: Any) {
    val ctx = LocalContext.current
    val largura = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    var pronta by remember(modelo) { mutableStateOf(false) }
    var falhou by remember(modelo) { mutableStateOf(false) }
    var tentativa by remember(modelo) { mutableStateOf(0) }
    if (falhou) {
        // página que não carregou: toque para tentar de novo (antes ficava um quadro preto para sempre)
        Box(
            Modifier.fillMaxWidth().height(260.dp).background(Color(0xFF0D0A0C)).toque { falhou = false; tentativa++ },
            contentAlignment = Alignment.Center,
        ) { Text("Não carregou. Toque para tentar de novo", color = Color(0xFFB9AEB6), fontSize = 13.sp) }
        return
    }
    coil.compose.AsyncImage(
        model = pedidoPagina(ctx, modelo, largura, tentativa),
        contentDescription = null,
        modifier = Modifier.fillMaxWidth().then(if (pronta) Modifier else Modifier.height(420.dp).background(Color(0xFF0D0A0C))),
        contentScale = ContentScale.FillWidth,
        onSuccess = { pronta = true },
        onError = { falhou = true },
    )
}

/** Mesmo pedido usado para mostrar e para pré-carregar a página (assim o pré-carregamento aproveita o cache). */
fun pedidoPagina(ctx: android.content.Context, modelo: Any, largura: Int, tentativa: Int = 0): coil.request.ImageRequest =
    coil.request.ImageRequest.Builder(ctx).data(modelo).allowHardware(false)
        .size(coil.size.Size(coil.size.Dimension(largura), coil.size.Dimension.Undefined))
        .apply { if (tentativa > 0) setParameter("tentativa", tentativa, memoryCacheKey = null) }
        .build()

@Suppress("unused")
private val semUso = PaddingValues(0.dp)
@Suppress("unused")
private fun proporcao(m: Modifier) = m.aspectRatio(1f)
