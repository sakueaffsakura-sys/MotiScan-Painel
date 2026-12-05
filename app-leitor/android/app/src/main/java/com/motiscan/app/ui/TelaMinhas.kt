package com.motiscan.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.ViewQuilt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.motiscan.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.motiscan.app.dados.Baixado
import com.motiscan.app.dados.Downloads
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.NOME_TIPO
import com.motiscan.app.dados.Obra
import com.motiscan.app.dados.Prefs
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.TIPOS
import com.motiscan.app.dados.atras
import com.motiscan.app.dados.instante
import com.motiscan.app.dados.num
import com.motiscan.app.dados.recente
import kotlinx.coroutines.launch

private val ABAS_MINHAS = listOf(
    "salvas" to "Salvas", "notificacoes" to "Notificações", "desbloqueadas" to "Desbloqueadas",
    "lendo" to "Lendo agora", "downloads" to "Downloads",
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TelaMinhas(nav: NavController, abaInicial: String) {
    var atualizando by remember { mutableStateOf(false) }
    var aba by rememberSaveable { mutableStateOf(if (ABAS_MINHAS.any { it.first == abaInicial }) abaInicial else "salvas") }
    // aberta de novo com outra aba pedida (ex.: "Continuar lendo" estando já em Minhas Obras): troca para ela
    LaunchedEffect(abaInicial) { if (ABAS_MINHAS.any { it.first == abaInicial }) aba = abaInicial }
    var filtro by rememberSaveable { mutableStateOf("") }
    var ordem by rememberSaveable { mutableStateOf("atualizadas") }
    var editar by remember { mutableStateOf(false) }
    var obras by remember { mutableStateOf<List<Obra>?>(null) }
    var sugestoes by remember { mutableStateOf<List<Obra>>(emptyList()) }
    val escopo = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (Estado.logado) {
            Estado.carregarBiblioteca()
            Prefs.vistoAlertas = System.currentTimeMillis()
            Estado.novidade = false
        }
    }
    // obras com capítulo desbloqueado por gemas
    var idsDesbloqueadas by remember { mutableStateOf<List<Long>>(emptyList()) }
    LaunchedEffect(aba, Estado.desbloqueados.size) {
        if (aba == "desbloqueadas" && Estado.desbloqueados.isNotEmpty()) {
            idsDesbloqueadas = runCatching { Repo.obrasDosCapitulos(Estado.desbloqueados.keys.toList()) }.getOrDefault(emptyList())
        }
    }
    val ids: List<Long> = when (aba) {
        "desbloqueadas" -> idsDesbloqueadas
        "lendo" -> Estado.leituras.keys.toList()
        "notificacoes" -> Estado.favoritos.filterValues { it.alertas }.keys.toList()
        else -> Estado.favoritos.keys.toList()
    }
    val chaveIds = ids.sorted().joinToString(",")
    LaunchedEffect(aba, filtro, chaveIds, Estado.logado) {
        if (aba == "downloads" || !Estado.logado) return@LaunchedEffect
        obras = null
        val lista = runCatching { Repo.obrasPorIds(ids, filtro.ifBlank { null }) }.getOrDefault(emptyList())
        obras = lista
        sugestoes = if ((aba == "salvas" || aba == "lendo") && filtro.isBlank() && lista.isNotEmpty()) {
            runCatching { Repo.recomendados(null, 6, ids).map { it.first } }.getOrNull()?.takeIf { it.isNotEmpty() }
                ?: runCatching { Repo.sugestoes(lista.flatMap { it.categoria_ids }.distinct().take(6), ids) }.getOrDefault(emptyList())
        } else emptyList()
    }

    Column(Modifier.fillMaxSize().background(Fundo).barraStatus()) {
        Row(Modifier.fillMaxWidth().padding(start = 15.dp, end = 12.dp, top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.minhas_titulo), Modifier.weight(1f), fontSize = 19.5.sp, fontWeight = FontWeight.SemiBold)
            val perfilAtual = Estado.perfilAtual
            if (Estado.logado && perfilAtual != null) Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF1C1520)).toque { Estado.escolherPerfil = true }.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AvatarPerfil(perfilAtual, 26.dp)
                Text(perfilAtual.nome, Modifier.padding(start = 7.dp).widthIn(max = 120.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 15.dp)) {
            ABAS_MINHAS.forEach { (k, n) ->
                val sel = aba == k
                Text(
                    n,
                    Modifier.padding(end = 20.dp).toque { aba = k; editar = false }
                        .drawBehind { if (sel) drawRect(Color.White, Offset(0f, size.height - 2.5.dp.toPx()), Size(size.width, 2.5.dp.toPx())) }
                        .padding(bottom = 10.dp),
                    fontSize = 16.sp, color = if (sel) Color.White else Color(0xFF6E6B72),
                )
            }
        }
        HorizontalDivider(color = Linha)
        // Todos | Manhwa | Mangá | Manhua        Atualizadas ⌄ / Editar
        Row(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // os tipos rolam para o lado; antes empurravam "Atualizadas" até ela virar uma letra por linha
            Row(Modifier.weight(1f).horizontalScroll(androidx.compose.foundation.rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                (listOf("" to "Todos") + TIPOS).forEachIndexed { i, (k, n) ->
                    if (i > 0) Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(11.dp).background(Color(0xFF5A575E)))
                    Text(n, Modifier.toque { filtro = k }, fontSize = 13.5.sp, color = if (filtro == k) Color.White else Color(0xFF6E6B72), maxLines = 1, softWrap = false)
                }
            }
            Spacer(Modifier.width(10.dp))
            if (aba == "lendo" || aba == "downloads") {
                Text(if (editar) "Pronto" else "Editar", Modifier.toque { editar = !editar }, fontSize = 14.sp, maxLines = 1, softWrap = false)
            } else {
                Row(Modifier.toque { ordem = mapOf("atualizadas" to "adicionadas", "adicionadas" to "az", "az" to "atualizadas")[ordem] ?: "atualizadas" }, verticalAlignment = Alignment.CenterVertically) {
                    Text(mapOf("atualizadas" to "Atualizadas", "adicionadas" to "Adicionadas", "az" to "A–Z")[ordem] ?: "", fontSize = 13.5.sp, maxLines = 1, softWrap = false)
                    Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp))
                }
            }
        }

        when {
            aba == "downloads" -> AbaDownloads(nav, filtro, editar)
            !Estado.logado -> Vazio(
                if (aba == "notificacoes") Icons.Outlined.NotificationsNone else Icons.Outlined.AddCircleOutline,
                "Entre para montar sua lista", "Salve obras, receba notificações e continue de onde parou.",
                botao = "Entrar",
            ) { Estado.pedirLogin("entrar") }
            ids.isEmpty() -> VazioAba(aba)
            obras == null -> Carregando()
            else -> {
                val lista = ordenar(obras ?: emptyList(), aba, ordem)
                if (lista.isEmpty()) VazioAba(aba)
                // puxar para baixo atualiza a lista
                else androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                    isRefreshing = atualizando,
                    onRefresh = { atualizando = true; escopo.launch { runCatching { Estado.carregarBiblioteca() }; atualizando = false } },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
                        if (sugestoes.isNotEmpty()) item { Inspirado(sugestoes, lista) { nav.navigate("obra/$it") } }
                        items(lista, key = { it.id }) { o ->
                            if (aba == "lendo") LinhaLendo(o, editar, nav) {
                                escopo.launch { runCatching { Repo.removerLeitura(o.id) }; Estado.leituras.remove(o.id) }
                            } else LinhaObra(o, aba) { nav.navigate("obra/${o.id}") }
                        }
                    }
                }
            }
        }
    }
}

private fun ordenar(obras: List<Obra>, aba: String, ordem: String): List<Obra> = when {
    aba == "lendo" -> obras.sortedByDescending { instante(Estado.leituras[it.id]?.atualizado_em) }
    ordem == "az" -> obras.sortedBy { it.titulo.lowercase() }
    ordem == "adicionadas" -> obras.sortedByDescending { instante(Estado.favoritos[it.id]?.created_at) }
    else -> obras.sortedByDescending { instante(it.ultimo_cap_em) }
}

@Composable
private fun VazioAba(aba: String) {
    when (aba) {
        "notificacoes" -> Vazio(R.drawable.ic_vazio_notificacoes, stringResource(R.string.vazio_notificacoes), stringResource(R.string.vazio_notificacoes_txt))
        "desbloqueadas" -> Vazio(R.drawable.ic_vazio_desbloqueadas, stringResource(R.string.vazio_desbloqueadas), stringResource(R.string.vazio_desbloqueadas_txt))
        "lendo" -> Vazio(R.drawable.ic_vazio_lendo, stringResource(R.string.vazio_lendo), stringResource(R.string.vazio_lendo_txt))
        else -> Vazio(R.drawable.ic_vazio_salvas, stringResource(R.string.vazio_salvas), stringResource(R.string.vazio_salvas_txt))
    }
}

@Composable
private fun Chama() {
    Box(Modifier.padding(end = 7.dp).size(22.dp).background(Color(0xFF3B373D), RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.LocalFireDepartment, null, Modifier.size(14.dp), tint = Color.White)
    }
}

@Composable
private fun CapaLista(url: String?) {
    Box(Modifier.width(56.dp).height(80.dp).clip(RoundedCornerShape(2.dp))) { Imagem(url, Modifier.fillMaxSize()) }
}

@Composable
private fun LinhaObra(o: Obra, aba: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().toque(onClick).padding(horizontal = 15.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CapaLista(o.capa_url)
        Column(Modifier.weight(1f).padding(start = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (o.visualizacoes > 1000) Chama()
                Text(o.titulo, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
            }
            Text(NOME_TIPO[o.tipo] ?: "", fontSize = 12.sp, color = Mudo)
            val nl = Estado.naoLidos(o)
            // "+63 Não lidos": número em índigo e o resto em cinza, como no modelo
            Text(
                buildAnnotatedString {
                    when {
                        nl > 0 -> { withStyle(SpanStyle(color = Lilas)) { append("+$nl") }; withStyle(SpanStyle(color = Mudo)) { append(" Não lidos") } }
                        aba == "notificacoes" && recente(o.ultimo_cap_em, 7) -> {
                            withStyle(SpanStyle(color = Lilas)) { append("Cap. ${num(o.ultimo_cap_num)}") }
                            withStyle(SpanStyle(color = Mudo)) { append(" · ${atras(o.ultimo_cap_em)}") }
                        }
                        else -> {}
                    }
                },
                Modifier.padding(top = 10.dp), fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun LinhaLendo(o: Obra, editar: Boolean, nav: NavController, aoRemover: () -> Unit) {
    val l = Estado.leituras[o.id] ?: return
    val total = o.ultimo_cap_num ?: 0.0
    val p = if (total > 0) ((l.numero ?: 0.0) / total).toFloat().coerceIn(0f, 1f) else 0f
    val temNovo = total > (l.numero ?: 0.0)
    Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.toque { nav.navigate("obra/${o.id}") }) { CapaLista(o.capa_url) }
        Column(Modifier.weight(1f).padding(start = 11.dp).toque { nav.navigate("obra/${o.id}") }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (o.visualizacoes > 1000) Chama()
                Text(o.titulo, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
            }
            Text(NOME_TIPO[o.tipo] ?: "", fontSize = 12.sp, color = Mudo)
            Text(
                buildAnnotatedString {
                    if (temNovo) { withStyle(SpanStyle(color = Lilas)) { append("Novo disponível") }; append(" · ") }
                    append(atras(l.atualizado_em))
                },
                Modifier.padding(top = 10.dp), fontSize = 12.sp, color = Mudo,
            )
        }
        if (editar) {
            Icon(Icons.Outlined.Delete, "Remover", Modifier.size(42.dp).padding(9.dp).toque(aoRemover), tint = Color(0xFFFF6F8F))
        } else {
            Column(Modifier.width(72.dp).toque { l.capitulo_id?.let { nav.navigate("ler/$it") } ?: nav.navigate("obra/${o.id}") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Capítulo ${num(l.numero)}", Modifier.weight(1f), fontSize = 12.5.sp, color = Color(0xFFDAD7DE), maxLines = 1)
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = Color(0xFFDAD7DE))
                }
                Spacer(Modifier.height(8.dp))
                // barra de progresso índigo, como no modelo
                Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF2E2D33))) {
                    Box(Modifier.fillMaxWidth(p).height(3.dp).background(Color(0xFF5B54E8)))
                }
            }
        }
    }
}

/** "Inspirado na sua lista": cartões que deslizam para o lado. */
@Composable
private fun Inspirado(sugestoes: List<Obra>, minhas: List<Obra>, abrir: (Long) -> Unit) {
    Column(Modifier.padding(bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Inspirado na sua lista", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Icon(painterResource(R.drawable.ic_info), null, Modifier.size(20.dp).toque { Estado.avisar("Sugestões com os mesmos gêneros das suas obras") }, tint = MudoClaro)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 15.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(sugestoes) { s ->
                val par = minhas.firstOrNull { m -> m.categoria_ids.any { it in s.categoria_ids } } ?: minhas.first()
                Row(
                    Modifier.fillParentMaxWidth(0.84f).height(80.dp).clip(RoundedCornerShape(3.dp)).background(CinzaCartao).toque { abrir(s.id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(56.dp).height(80.dp)) { Imagem(s.capa_url, Modifier.fillMaxSize()) }
                    Column(Modifier.padding(horizontal = 11.dp)) {
                        Text(s.titulo, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildAnnotatedString { append("Parecida com "); withStyle(SpanStyle(color = Color(0xFFE8DDE4))) { append(par.titulo) } },
                            fontSize = 12.sp, color = Mudo, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ---------- Downloads ----------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AbaDownloads(nav: NavController, filtro: String, editar: Boolean) {
    var aberta by remember { mutableStateOf<Long?>(null) }
    val grupos: List<List<Baixado>> = Downloads.itens.values
        .filter { filtro.isBlank() || it.tipo == filtro }
        .groupBy { it.obra_id }.values.map { g -> g.sortedBy { it.numero } }
    if (grupos.isEmpty()) {
        Vazio(R.drawable.ic_vazio_downloads, stringResource(R.string.vazio_downloads), stringResource(R.string.vazio_downloads_txt))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            val mb = Downloads.espacoUsado() / 1048576.0
            Text(String.format("%.1f MB usados no aparelho", mb), Modifier.padding(start = 15.dp, top = 4.dp, bottom = 4.dp), fontSize = 12.sp, color = Mudo)
        }
        items(grupos, key = { it.first().obra_id }) { g ->
            val b = g.first()
            Row(
                Modifier.fillMaxWidth().toque { if (!editar) aberta = b.obra_id }.padding(horizontal = 15.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CapaLista(b.capa)
                Column(Modifier.weight(1f).padding(start = 11.dp)) {
                    Text(b.obra_titulo, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(NOME_TIPO[b.tipo] ?: "", fontSize = 12.sp, color = Mudo)
                    Text("${g.size} capítulo(s) baixado(s)", Modifier.padding(top = 10.dp), fontSize = 12.sp, color = Mudo)
                }
                if (editar) Icon(Icons.Outlined.Delete, "Apagar", Modifier.size(42.dp).padding(9.dp).toque {
                    Downloads.apagar(g.map { it.cap_id }); Estado.avisar("Download apagado")
                }, tint = Color(0xFFFF6F8F))
                else Icon(Icons.Outlined.ChevronRight, null, Modifier.size(24.dp), tint = MudoClaro)
            }
        }
    }
    val obraAberta = aberta
    if (obraAberta != null) {
        val caps = Downloads.itens.values.filter { it.obra_id == obraAberta }.sortedBy { it.numero }
        ModalBottomSheet(onDismissRequest = { aberta = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Fundo2) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).barraNavegacao()) {
                Text(caps.firstOrNull()?.obra_titulo ?: "", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Disponível sem internet", Modifier.padding(bottom = 12.dp), fontSize = 13.sp, color = Mudo)
                LazyColumn(Modifier.height(360.dp)) {
                    items(caps, key = { it.cap_id }) { c ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Capítulo ${num(c.numero)}", Modifier.weight(1f).toque { aberta = null; nav.navigate("ler/${c.cap_id}") }.padding(vertical = 10.dp), fontSize = 15.sp)
                            Icon(Icons.Outlined.Delete, "Apagar", Modifier.size(40.dp).padding(8.dp).toque {
                                Downloads.apagar(listOf(c.cap_id)); Estado.avisar("Capítulo apagado")
                                if (Downloads.itens.values.none { it.obra_id == obraAberta }) aberta = null
                            }, tint = Color(0xFFFF6F8F))
                        }
                        HorizontalDivider(color = Linha)
                    }
                }
            }
        }
    }
}

@Suppress("unused")
private val gradienteFaixa = Brush.horizontalGradient(listOf(Rosa, Roxo))
