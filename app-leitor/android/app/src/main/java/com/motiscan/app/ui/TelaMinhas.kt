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

private val ABAS_MINHAS = listOf("salvas" to "Salvas", "notificacoes" to "Notificações", "lendo" to "Lendo agora", "downloads" to "Downloads")

@Composable
fun TelaMinhas(nav: NavController, abaInicial: String) {
    var aba by rememberSaveable { mutableStateOf(if (ABAS_MINHAS.any { it.first == abaInicial }) abaInicial else "salvas") }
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
    val ids: List<Long> = when (aba) {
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
            runCatching { Repo.sugestoes(lista.flatMap { it.categoria_ids }.distinct().take(6), ids) }.getOrDefault(emptyList())
        } else emptyList()
    }

    Column(Modifier.fillMaxSize().background(Fundo).statusBarsPadding()) {
        Text("Minhas Obras", Modifier.padding(start = 15.dp, top = 14.dp, bottom = 12.dp), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 15.dp)) {
            ABAS_MINHAS.forEach { (k, n) ->
                val sel = aba == k
                Text(
                    n,
                    Modifier.padding(end = 24.dp).toque { aba = k; editar = false }
                        .drawBehind { if (sel) drawRect(Color.White, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx())) }
                        .padding(bottom = 10.dp),
                    fontSize = 16.5.sp, fontWeight = FontWeight.Medium, color = if (sel) Color.White else Inativo,
                )
            }
        }
        HorizontalDivider(color = Linha)
        // Todos | Manhwa | Mangá | Manhua        Atualizadas ⌄ / Editar
        Row(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            (listOf("" to "Todos") + TIPOS).forEachIndexed { i, (k, n) ->
                if (i > 0) Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(12.dp).background(Color(0xFF5C4F59)))
                Text(n, Modifier.toque { filtro = k }, fontSize = 14.sp, color = if (filtro == k) Color.White else Color(0xFF8E8089))
            }
            Spacer(Modifier.weight(1f))
            if (aba == "lendo" || aba == "downloads") {
                Text(if (editar) "Pronto" else "Editar", Modifier.toque { editar = !editar }, fontSize = 14.sp)
            } else {
                Row(Modifier.toque { ordem = mapOf("atualizadas" to "adicionadas", "adicionadas" to "az", "az" to "atualizadas")[ordem] ?: "atualizadas" }, verticalAlignment = Alignment.CenterVertically) {
                    Text(mapOf("atualizadas" to "Atualizadas", "adicionadas" to "Adicionadas", "az" to "A–Z")[ordem] ?: "", fontSize = 14.sp)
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
                else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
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

private fun ordenar(obras: List<Obra>, aba: String, ordem: String): List<Obra> = when {
    aba == "lendo" -> obras.sortedByDescending { instante(Estado.leituras[it.id]?.atualizado_em) }
    ordem == "az" -> obras.sortedBy { it.titulo.lowercase() }
    ordem == "adicionadas" -> obras.sortedByDescending { instante(Estado.favoritos[it.id]?.created_at) }
    else -> obras.sortedByDescending { instante(it.ultimo_cap_em) }
}

@Composable
private fun VazioAba(aba: String) {
    when (aba) {
        "notificacoes" -> Vazio(Icons.Outlined.NotificationsNone, "Nenhuma notificação de obra", "Toque no sino na página da obra para receber avisos de capítulos novos")
        "lendo" -> Vazio(Icons.Outlined.ViewQuilt, "Nenhuma obra sendo lida", "Comece a ler um capítulo e acompanhe tudo por aqui.")
        else -> Vazio(Icons.Outlined.AddCircleOutline, "Nenhuma obra salva", "Salve uma obra tocando no + na página dela")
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
                Text(o.titulo, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(NOME_TIPO[o.tipo] ?: "", fontSize = 12.sp, color = Mudo)
            val nl = Estado.naoLidos(o)
            val sub = when {
                nl > 0 -> "+$nl não lidos"
                aba == "notificacoes" && recente(o.ultimo_cap_em, 7) -> "Cap. ${num(o.ultimo_cap_num)} saiu ${atras(o.ultimo_cap_em)}"
                else -> ""
            }
            Text(sub, Modifier.padding(top = 10.dp), fontSize = 12.sp, color = Lilas)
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
                Text(o.titulo, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    Text("Capítulo ${num(l.numero)}", Modifier.weight(1f), fontSize = 12.5.sp, color = MudoClaro, maxLines = 1)
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = MudoClaro)
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(Color(0xFF2B2730))) {
                    Box(Modifier.fillMaxWidth(p).height(2.dp).background(GradienteHorizontal))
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
            Icon(Icons.Outlined.Info, null, Modifier.size(22.dp).toque { Estado.avisar("Sugestões com os mesmos gêneros das suas obras") }, tint = MudoClaro)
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
        Vazio(Icons.Outlined.Download, "Nenhuma obra baixada", "Baixe capítulos para ler quando e onde quiser, mesmo sem internet")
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
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding()) {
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
