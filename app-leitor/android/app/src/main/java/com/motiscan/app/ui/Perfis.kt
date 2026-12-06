package com.motiscan.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.motiscan.app.dados.Avatar
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.PerfilLeitor
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.msgErro
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Cores do mochi para perfis sem foto. */
val CORES_PERFIL: List<Pair<String, List<Color>>> = listOf(
    "rosa" to listOf(Color(0xFFFF9AD5), Color(0xFFC08CFF)),
    "lilas" to listOf(Color(0xFFD8B4FF), Color(0xFF8E6BFF)),
    "azul" to listOf(Color(0xFF9FD6FF), Color(0xFF5E7BFF)),
    "menta" to listOf(Color(0xFF8FF0CF), Color(0xFF3FB8A0)),
    "pessego" to listOf(Color(0xFFFFC49A), Color(0xFFFF7FA8)),
    "sol" to listOf(Color(0xFFFFE08A), Color(0xFFFF9A6B)),
)
private fun coresDe(cor: String?) = CORES_PERFIL.firstOrNull { it.first == cor }?.second ?: CORES_PERFIL[0].second

/** Foto do perfil em círculo: a imagem escolhida ou o mochi na cor do perfil. */
@Composable
fun AvatarPerfil(url: String?, cor: String?, tamanho: Dp, modifier: Modifier = Modifier, borda: Dp = 0.dp, corBorda: Color = Color.White) {
    Box(
        modifier.size(tamanho).clip(CircleShape)
            .then(if (borda > 0.dp) Modifier.border(borda, corBorda, CircleShape) else Modifier)
            .background(Brush.linearGradient(coresDe(cor))),
        contentAlignment = Alignment.Center,
    ) {
        if (!url.isNullOrBlank()) Imagem(url, Modifier.fillMaxSize())
        else MochiLogo(Modifier.size(tamanho * 0.74f), piscando = false)
    }
}

@Composable
fun AvatarPerfil(p: PerfilLeitor?, tamanho: Dp, modifier: Modifier = Modifier, borda: Dp = 0.dp) =
    AvatarPerfil(p?.avatar_url, p?.cor, tamanho, modifier, borda)

/**
 * Mural de capas que desliza devagar atrás da tela "Quem vai ler hoje?".
 * As capas vêm do banco (populares + capítulo novo + da lista dos perfis + sorteio do dia);
 * aqui elas são espalhadas em 3 colunas que correm em sentidos e velocidades diferentes.
 */
@Composable
fun MuralCapas(capas: List<String>, modifier: Modifier = Modifier) {
    val anim = rememberInfiniteTransition(label = "mural-perfis")
    val duracoes = intArrayOf(70_000, 52_000, 84_000)
    val t = duracoes.mapIndexed { i, d ->
        anim.animateFloat(0f, 1f, infiniteRepeatable(tween(d, easing = LinearEasing), RepeatMode.Restart), label = "col$i")
    }
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val gap = 10.dp
        val larguraCol = (maxWidth * 1.3f - gap * 2) / 3
        val alturaCartao = larguraCol * 1.42f
        val passoPx = with(LocalDensity.current) { (alturaCartao + gap).toPx() }
        Row(
            Modifier.fillMaxSize().graphicsLayer { rotationZ = -9f; scaleX = 1.3f; scaleY = 1.3f },
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            for (col in 0..2) {
                // cada coluna pega capas alternadas, começando em pontos diferentes para não repetir lado a lado
                val daColuna = if (capas.isEmpty()) List(6) { null } else capas.filterIndexed { i, _ -> i % 3 == col }.ifEmpty { capas }
                val ciclo = daColuna.size * passoPx
                val prog = t[col]
                val subindo = col != 1
                Column(
                    Modifier.weight(1f).fillMaxHeight().wrapContentHeight(Alignment.Top, unbounded = true)
                        .graphicsLayer { translationY = if (subindo) -prog.value * ciclo else (prog.value - 1f) * ciclo },
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    repeat(3) {
                        daColuna.forEach { url ->
                            Box(
                                Modifier.fillMaxWidth().height(alturaCartao).clip(RoundedCornerShape(12.dp)).background(Color(0xFF241628)),
                            ) { if (url != null) Imagem(url, Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        }
    }
}

/** Tela "Quem vai ler hoje?": escolher, criar e editar perfis. */
@Composable
fun TelaPerfis() {
    // começa com o mural da última vez (já guardado no aparelho) e troca quando o banco responder
    var capas by remember { mutableStateOf(Repo.muralGuardado("perfis")) }
    var editando by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<PerfilLeitor?>(null) }
    var criando by remember { mutableStateOf(false) }
    var confirmarSair by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val novas = runCatching { Repo.muralPerfis() }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: runCatching { Repo.capasMural() }.getOrDefault(emptyList())
        if (novas.isNotEmpty()) {
            // o mural já está desenhado com as capas guardadas: só troca se mudou, e guarda para a próxima abertura
            if (novas != capas) capas = novas
            Repo.guardarMural("perfis", novas)
        }
        if (Estado.perfis.isEmpty()) Estado.carregarPerfis()
    }
    // voltar: fecha se já tem um perfil escolhido
    BackHandler(enabled = editor == null && !criando) {
        if (editando) editando = false else if (Estado.perfilAtual != null || Estado.perfis.isEmpty()) Estado.escolherPerfil = false
    }

    Box(Modifier.fillMaxSize().background(Fundo).toque { }) {
        MuralCapas(capas)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0xD90B0509), 0.35f to Color(0xC70B0509), 0.75f to Color(0xEB0B0509), 1f to Color(0xFA0B0509)),
            ),
        )
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0x33FF6FB5), Color.Transparent), radius = 900f)))

        Column(
            Modifier.fillMaxSize().barraStatus().barraNavegacao().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(34.dp))
            Text(
                if (editando) "Gerenciar perfis" else "Quem vai ler hoje?",
                fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center,
            )
            Text(
                if (editando) "Toque em um perfil para mudar o nome ou a foto" else "Cada perfil tem a própria lista, favoritos e “continuar lendo”",
                Modifier.padding(top = 6.dp), fontSize = 13.sp, color = MudoClaro, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(30.dp))

            val itens: List<PerfilLeitor?> = Estado.perfis.toList() + if (Estado.perfis.size < 5) listOf(null) else emptyList()
            itens.chunked(2).forEachIndexed { linha, par ->
                Row(Modifier.fillMaxWidth().padding(bottom = 22.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    par.forEachIndexed { i, p ->
                        val ordem = linha * 2 + i
                        if (p != null) ItemPerfil(p, ordem, editando, atual = p.id == Estado.perfilAtual?.id) {
                            if (editando) editor = p else Estado.trocarPerfil(p)
                        } else ItemNovoPerfil(ordem) { criando = true }
                    }
                    if (par.size == 1) Spacer(Modifier.width(120.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().widthIn(max = 420.dp).height(50.dp).clip(RoundedCornerShape(50))
                    .border(2.dp, Color.White, RoundedCornerShape(50)).toque { editando = !editando },
                contentAlignment = Alignment.Center,
            ) { Text(if (editando) "Pronto" else "Gerenciar perfis", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
            Text(
                "Sair da conta", Modifier.padding(top = 18.dp, bottom = 30.dp).toque { confirmarSair = true },
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            )
        }

        if (criando) EditorPerfil(null) { criando = false }
        editor?.let { p -> EditorPerfil(p) { editor = null } }
        if (confirmarSair) Confirmar(
            "Sair da conta?", "Você vai precisar entrar de novo para ver os perfis.", "Sair",
            aoConfirmar = { confirmarSair = false; Estado.sair() }, aoCancelar = { confirmarSair = false },
        )
    }
}

@Composable
private fun ItemPerfil(p: PerfilLeitor, ordem: Int, editando: Boolean, atual: Boolean, onClick: () -> Unit) {
    val entrada = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(60L * ordem); entrada.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)) }
    Column(
        Modifier.width(132.dp).graphicsLayer { scaleX = 0.6f + 0.4f * entrada.value; scaleY = scaleX; alpha = entrada.value.coerceIn(0f, 1f) }.toque(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            AvatarPerfil(p, 118.dp, borda = 3.dp)
            if (editando) {
                Box(Modifier.size(118.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Edit, "Editar", Modifier.size(34.dp), tint = Color.White)
                }
            } else if (atual) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(28.dp).clip(CircleShape).background(Gradiente).border(2.dp, Color(0xFF0B0509), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = Color.White) }
            }
        }
        Text(
            p.nome, Modifier.padding(top = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val resumo = listOfNotNull(p.salvas.takeIf { it > 0 }?.let { "$it salvas" }, p.lendo.takeIf { it > 0 }?.let { "$it lendo" }).joinToString(" · ")
        if (resumo.isNotEmpty()) Text(resumo, fontSize = 11.sp, color = Mudo, maxLines = 1)
    }
}

@Composable
private fun ItemNovoPerfil(ordem: Int, onClick: () -> Unit) {
    val entrada = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(60L * ordem); entrada.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow)) }
    Column(
        Modifier.width(132.dp).graphicsLayer { scaleX = 0.6f + 0.4f * entrada.value; scaleY = scaleX; alpha = entrada.value.coerceIn(0f, 1f) }.toque(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(118.dp).clip(CircleShape).background(Color(0xE6050307)).border(3.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Add, "Adicionar perfil", Modifier.size(46.dp), tint = Color.White) }
        Text("Adicionar perfil", Modifier.padding(top = 10.dp).wrapContentWidth(unbounded = true), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
    }
}

/** Criar (p = null) ou editar um perfil: nome, foto ou cor do mochi, e apagar. */
@Composable
fun EditorPerfil(p: PerfilLeitor?, fechar: () -> Unit) {
    var nome by remember { mutableStateOf(p?.nome ?: "") }
    var avatarId by remember { mutableStateOf(p?.avatar_id) }
    var avatarUrl by remember { mutableStateOf(p?.avatar_url) }
    var cor by remember { mutableStateOf(p?.cor ?: CORES_PERFIL[(Estado.perfis.size) % CORES_PERFIL.size].first) }
    var escolherFoto by remember { mutableStateOf(false) }
    var apagar by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf(false) }
    val escopo = rememberCoroutineScope()

    Dialog(onDismissRequest = { if (!ocupado) fechar() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Fundo)) {
            Column(Modifier.fillMaxSize().barraStatus().imePadding()) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Cancelar", Modifier.toque { if (!ocupado) fechar() }.padding(10.dp), fontSize = 15.sp, color = MudoClaro)
                    Text(
                        if (p == null) "Novo perfil" else "Editar perfil", Modifier.weight(1f), fontSize = 17.sp,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = Color.White,
                    )
                    val pode = nome.isNotBlank() && !ocupado
                    Text(
                        if (ocupado) "…" else "Salvar",
                        Modifier.toque {
                            if (!pode) return@toque
                            ocupado = true
                            escopo.launch {
                                runCatching {
                                    if (p == null) Repo.criarPerfil(nome, avatarId, cor) else Repo.editarPerfil(p.id, nome, avatarId, cor)
                                    Estado.recarregarPerfis()
                                }.onSuccess { Estado.avisar(if (p == null) "Perfil criado! 🌸" else "Perfil salvo ✨"); fechar() }
                                    .onFailure { Estado.avisar(msgErro(it)) }
                                ocupado = false
                            }
                        }.padding(10.dp),
                        fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (pode) Rosa2 else Mudo,
                    )
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(20.dp))
                    Box(Modifier.toque { escolherFoto = true }) {
                        AvatarPerfil(avatarUrl, cor, 140.dp, borda = 3.dp)
                        Box(
                            Modifier.align(Alignment.BottomEnd).size(42.dp).clip(CircleShape).background(Gradiente).border(3.dp, Fundo, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Outlined.Edit, "Trocar foto", Modifier.size(20.dp), tint = Color.White) }
                    }
                    Text("Trocar foto", Modifier.padding(top = 10.dp).toque { escolherFoto = true }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Rosa2)
                    Spacer(Modifier.height(26.dp))
                    Text("Nome do perfil", Modifier.fillMaxWidth().padding(bottom = 8.dp), fontSize = 13.sp, color = MudoClaro)
                    CampoTexto(nome, { if (it.length <= 20) nome = it }, "Ex.: Ana, Irmã, Mãe…", Icons.Outlined.Person)
                    Text("${nome.length}/20", Modifier.fillMaxWidth().padding(top = 6.dp), fontSize = 11.sp, color = Mudo, textAlign = TextAlign.End)
                    if (avatarUrl == null) {
                        Text("Cor do mochi", Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp), fontSize = 13.sp, color = MudoClaro)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            CORES_PERFIL.forEach { (k, _) ->
                                AvatarPerfil(null, k, 44.dp, Modifier.toque { cor = k }, borda = if (cor == k) 3.dp else 0.dp)
                            }
                        }
                    }
                    if (p != null && !p.principal) {
                        Spacer(Modifier.height(40.dp))
                        Text("Apagar perfil", Modifier.toque { apagar = true }.padding(12.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFF6F8F))
                        Text("A lista e os favoritos deste perfil também somem.", fontSize = 12.sp, color = Mudo, textAlign = TextAlign.Center)
                    } else if (p?.principal == true) {
                        Spacer(Modifier.height(36.dp))
                        Text("Este é o perfil principal da conta e não pode ser apagado.", fontSize = 12.sp, color = Mudo, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(40.dp))
                }
            }
            AnimatedVisibility(escolherFoto, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                EscolherFoto(avatarId, cor, aoFechar = { escolherFoto = false }) { a, novaCor ->
                    avatarId = a?.id; avatarUrl = a?.url; if (novaCor != null) cor = novaCor; escolherFoto = false
                }
            }
            if (apagar && p != null) Confirmar(
                "Apagar “${p.nome}”?", "A lista, os favoritos e o histórico deste perfil vão ser apagados.", "Apagar",
                aoConfirmar = {
                    apagar = false; ocupado = true
                    escopo.launch {
                        runCatching { Repo.apagarPerfil(p.id); Estado.recarregarPerfis() }
                            .onSuccess { Estado.avisar("Perfil apagado"); fechar() }
                            .onFailure { Estado.avisar(msgErro(it)) }
                        ocupado = false
                    }
                },
                aoCancelar = { apagar = false },
            )
        }
    }
}

/** Escolher a foto: os mochis coloridos e as coleções enviadas pela equipe (uma fileira por coleção). */
@Composable
private fun EscolherFoto(atualId: Long?, corAtual: String, aoFechar: () -> Unit, aoEscolher: (Avatar?, String?) -> Unit) {
    var avatares by remember { mutableStateOf<List<Avatar>?>(null) }
    LaunchedEffect(Unit) { avatares = runCatching { Repo.avatares() }.getOrDefault(emptyList()) }
    BackHandler { aoFechar() }
    Column(Modifier.fillMaxSize().background(Fundo).barraStatus()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).toque(aoFechar), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ChevronLeft, "Voltar", Modifier.size(30.dp)) }
            Text("Escolha uma foto", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 40.dp)) {
            item {
                TituloFileira("Mochi")
                LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(CORES_PERFIL) { (k, _) ->
                        val sel = atualId == null && corAtual == k
                        Box(Modifier.toque { aoEscolher(null, k) }) {
                            AvatarPerfil(null, k, 86.dp, borda = 3.dp, corBorda = if (sel) Rosa else Color.White)
                            if (sel) SeloEscolhido(Modifier.align(Alignment.BottomEnd))
                        }
                    }
                }
            }
            val lista = avatares
            if (lista == null) item { Carregando(Modifier.fillMaxWidth().padding(30.dp)) }
            else {
                lista.groupBy { it.colecao }.forEach { (colecao, fotos) ->
                    item(key = colecao) {
                        TituloFileira(colecao)
                        LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(fotos, key = { it.id }) { a ->
                                val sel = a.id == atualId
                                Box(Modifier.toque { aoEscolher(a, null) }) {
                                    AvatarPerfil(a.url, null, 86.dp, borda = 3.dp, corBorda = if (sel) Rosa else Color.White)
                                    if (sel) SeloEscolhido(Modifier.align(Alignment.BottomEnd))
                                }
                            }
                        }
                    }
                }
                if (lista.isEmpty()) item {
                    Text(
                        "Em breve a equipe vai colocar fotos de personagens aqui 🌸", Modifier.fillMaxWidth().padding(28.dp),
                        fontSize = 13.sp, color = Mudo, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeloEscolhido(modifier: Modifier) {
    Box(
        modifier.size(28.dp).clip(CircleShape).background(Gradiente).border(2.dp, Fundo, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = Color.White) }
}

@Composable
private fun TituloFileira(texto: String) {
    Text(
        texto, Modifier.padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 12.dp),
        fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** Caixinha de confirmação simples. */
@Composable
fun Confirmar(titulo: String, texto: String, botao: String, aoConfirmar: () -> Unit, aoCancelar: () -> Unit) {
    Dialog(onDismissRequest = aoCancelar) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF23202A)).padding(22.dp)) {
            Text(titulo, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(texto, Modifier.padding(top = 8.dp, bottom = 20.dp), fontSize = 14.sp, color = MudoClaro, lineHeight = 20.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Text("Cancelar", Modifier.toque(aoCancelar).padding(horizontal = 14.dp, vertical = 10.dp), fontSize = 15.sp, color = MudoClaro)
                Text(
                    botao, Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFE0446F)).toque(aoConfirmar).padding(horizontal = 18.dp, vertical = 10.dp),
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White,
                )
            }
        }
    }
}
