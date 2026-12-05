package com.motiscan.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.motiscan.app.R
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.NOME_TIPO
import com.motiscan.app.dados.ItemVitrine
import com.motiscan.app.dados.Obra
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.Promo
import com.motiscan.app.dados.recente
import kotlinx.coroutines.delay

/** Clique sem o efeito de onda (como no app de referência). */
fun Modifier.toque(onClick: () -> Unit): Modifier = composed {
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}

@Composable
fun Imagem(
    modelo: Any?,
    modifier: Modifier = Modifier,
    escala: ContentScale = ContentScale.Crop,
    alinhamento: Alignment = Alignment.Center,
) {
    AsyncImage(
        model = modelo ?: R.drawable.moti,
        contentDescription = null,
        modifier = modifier,
        contentScale = escala,
        alignment = alinhamento,
        error = painterResource(R.drawable.moti),
    )
}

val sombraTexto = Shadow(Color(0x99000000), blurRadius = 12f)

/** Selo pequeno sobre as capas ("N", "18"). */
@Composable
fun Selo(texto: String, cor: Color) {
    Box(
        Modifier.height(19.dp).background(cor, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) { Text(texto, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color.White) }
}

/** Selo de texto da vitrine (como "EVENT" / "20% OFF" do modelo). */
@Composable
fun SeloVitrine(texto: String, fundo: Color = VerdeSeloFundo, cor: Color = VerdeSelo) {
    Box(Modifier.padding(end = 4.dp).height(15.dp).background(fundo, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
        Text(texto, fontSize = 9.5.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = cor, letterSpacing = 0.3.sp)
    }
}

/** Selo quadradinho no canto da capa (N vermelho, relógio índigo). */
@Composable
private fun SeloQuadrado(fundo: Color, conteudo: @Composable () -> Unit) {
    Box(Modifier.size(15.dp).background(fundo, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) { conteudo() }
}

/** Capa da grade de 3 colunas (igual ao modelo). */
@Composable
fun CartaoCapa(o: Obra, mostrarRodape: Boolean = true, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().apertar(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clip(RoundedCornerShape(3.dp)).background(Color(0xFF1A1619))) {
            Imagem(o.capa_url, Modifier.fillMaxSize())
            Row(Modifier.padding(5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (recente(o.ultimo_cap_em)) SeloQuadrado(VermelhoSelo) {
                    Text("N", fontSize = 9.5.sp, lineHeight = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
                if (o.status == "em_andamento" && recente(o.ultimo_cap_em, 14)) SeloQuadrado(Indigo) {
                    Icon(Icons.Outlined.Schedule, null, Modifier.size(11.dp), tint = Color.White)
                }
                if (o.classificacao == "18") SeloQuadrado(Color(0xCC000000)) {
                    Text("18", fontSize = 7.5.sp, lineHeight = 8.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }
            if (o.status == "completo") {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(16.dp)
                        .background(Indigo, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)),
                    contentAlignment = Alignment.Center,
                ) { Text("Completo", fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, color = Color.White) }
            }
            if (o.visualizacoes >= 100) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(end = 5.dp, bottom = if (o.status == "completo") 21.dp else 5.dp)
                        .size(15.dp).background(Color(0x73000000), RoundedCornerShape(3.dp)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.LocalFireDepartment, null, Modifier.size(11.dp), tint = Color.White) }
            }
        }
        Row(Modifier.padding(top = 5.dp)) {
            if (recente(o.ultimo_cap_em, 1)) {
                Box(Modifier.padding(top = 1.dp, end = 5.dp).height(15.dp).background(VerdeSeloFundo, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                    Text("UP", fontSize = 9.5.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = VerdeSelo)
                }
            }
            Text(o.titulo, fontSize = 13.5.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
        }
        val nl = if (mostrarRodape) Estado.naoLidos(o) else 0
        if (!mostrarRodape) Unit
        else if (nl > 0) Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color(0xFFCFC9D1))) { append("+$nl") }
                withStyle(SpanStyle(color = Color(0xFF8A858C))) { append(" Não lidos") }
            },
            Modifier.padding(top = 1.dp), fontSize = 11.sp, lineHeight = 14.sp,
        )
        else Text("Pra você", Modifier.padding(top = 1.dp), fontSize = 11.sp, lineHeight = 14.sp, color = IndigoTexto)
    }
}

/** Carrossel grande de destaques com contador "1 / 10". */
@Composable
fun Vitrine(obras: List<ItemVitrine>, modifier: Modifier = Modifier, onClick: (Long) -> Unit) {
    if (obras.isEmpty()) {
        Box(modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).brilho())
        return
    }
    val pager = rememberPagerState { obras.size }
    LaunchedEffect(pager, obras.size) {
        while (true) {
            delay(5000)
            if (!pager.isScrollInProgress && obras.size > 1) pager.animateScrollToPage((pager.currentPage + 1) % obras.size)
        }
    }
    Box(modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF151215))) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { p ->
            val item = obras[p]
            val o = item.obra
            Box(Modifier.fillMaxSize().toque { onClick(o.id) }) {
                Imagem(item.imagem ?: o.banner_url ?: o.capa_url, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 0.78f to Color(0x66000000), 1f to Color(0xD9000000))))
                Column(Modifier.align(Alignment.BottomStart).padding(start = 15.dp, end = 15.dp, bottom = 16.dp)) {
                    // título em PNG enviado no painel (como os títulos desenhados do modelo); sem PNG, texto com serifa
                    if (item.tituloPng != null) {
                        Imagem(
                            item.tituloPng, Modifier.fillMaxWidth(0.82f).height(104.dp),
                            escala = androidx.compose.ui.layout.ContentScale.Fit, alinhamento = Alignment.BottomStart,
                        )
                    } else Text(
                        o.titulo, fontFamily = Serifa, fontSize = 31.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold,
                        color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(shadow = sombraTexto),
                    )
                    val desc = item.subtitulo ?: o.descricao?.lineSequence()?.firstOrNull { it.isNotBlank() }
                    if (desc != null) Text(desc, Modifier.padding(top = 6.dp), fontSize = 12.5.sp, lineHeight = 16.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (item.selos.isNotEmpty()) Row(Modifier.padding(top = 8.dp)) { item.selos.take(3).forEach { SeloVitrine(it.uppercase()) } }
                    else Row(Modifier.padding(top = 8.dp)) {
                        if (o.destaque) SeloVitrine("DESTAQUE")
                        if (recente(o.ultimo_cap_em)) SeloVitrine("NOVO CAP")
                        if (o.status == "completo") SeloVitrine("COMPLETO")
                        if (!o.destaque && !recente(o.ultimo_cap_em) && o.status != "completo") SeloVitrine((NOME_TIPO[o.tipo] ?: o.tipo).uppercase())
                    }
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 7.dp).height(15.dp).background(Color(0x8C000000), RoundedCornerShape(20.dp)).padding(horizontal = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("${pager.currentPage + 1}") }
                    withStyle(SpanStyle(color = Color(0xFFB9B4BC))) { append(" / ${obras.size}") }
                },
                fontSize = 10.5.sp, lineHeight = 11.sp, color = Color.White,
            )
        }
    }
}

/** Faixa colorida de anúncio no meio das listas. */
@Composable
fun FaixaPromo(p: Promo, indice: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cores = listOf(Color(0xFFFF3E9A), Color(0xFF5B4FE8), Color(0xFF4CC86A), Color(0xFF3F6DF0))
    Row(
        modifier.fillMaxWidth().height(65.dp).clip(RoundedCornerShape(6.dp)).background(cores[indice % cores.size]).toque(onClick).padding(start = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(p.titulo.uppercase(), fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = 0.3.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.sub != null) Text(p.sub, fontSize = 12.sp, lineHeight = 15.sp, color = Color.White.copy(alpha = 0.88f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Imagem(p.imagem ?: R.drawable.moti, Modifier.size(width = 82.dp, height = 65.dp), escala = if (p.imagem == null) ContentScale.Fit else ContentScale.Crop)
    }
}

/** Tela vazia com ícone, título e texto (igual às do modelo). */
@Composable
fun Vazio(icone: ImageVector, titulo: String, texto: String, modifier: Modifier = Modifier, botao: String? = null, aoBotao: () -> Unit = {}) {
    VazioBase({ Icon(icone, null, Modifier.size(40.dp), tint = Color.White) }, titulo, texto, modifier, botao, aoBotao)
}

/** Estado vazio com ícone desenhado (res/drawable), como as telas vazias do modelo. */
@Composable
fun Vazio(icone: Int, titulo: String, texto: String, modifier: Modifier = Modifier, botao: String? = null, aoBotao: () -> Unit = {}) {
    VazioBase({ Icon(androidx.compose.ui.res.painterResource(icone), null, Modifier.size(46.dp), tint = Color.White) }, titulo, texto, modifier, botao, aoBotao)
}

@Composable
private fun VazioBase(icone: @Composable () -> Unit, titulo: String, texto: String, modifier: Modifier, botao: String?, aoBotao: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 66.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        icone()
        Spacer(Modifier.height(18.dp))
        Text(titulo, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Color.White)
        Spacer(Modifier.height(10.dp))
        Text(texto, fontSize = 13.5.sp, color = Color(0xFFE2DEE5), textAlign = TextAlign.Center, lineHeight = 18.sp)
        if (botao != null) {
            Spacer(Modifier.height(22.dp))
            BotaoGradiente(botao, Modifier.width(220.dp), onClick = aoBotao)
        }
    }
}

@Composable
fun Carregando(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Rosa, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun BotaoGradiente(texto: String, modifier: Modifier = Modifier, altura: Dp = 48.dp, ativo: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().height(altura).clip(RoundedCornerShape(8.dp)).background(if (ativo) Gradiente else SolidColor(CinzaBotao))
            .toque { if (ativo) onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(texto, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White) }
}

@Composable
fun BotaoCinza(texto: String, modifier: Modifier = Modifier, altura: Dp = 48.dp, icone: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.height(altura).clip(RoundedCornerShape(8.dp)).background(CinzaBotao).toque(onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icone != null) { Icon(icone, null, Modifier.size(20.dp).padding(end = 2.dp), tint = Rosa2); Spacer(Modifier.width(8.dp)) }
        Text(texto, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

/** "———— OU ————" */
@Composable
fun Ou(texto: String = "OU") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(Color(0xFF3A3440)))
        Text(texto, Modifier.padding(horizontal = 14.dp), fontSize = 12.sp, color = MudoClaro, fontWeight = FontWeight.Medium)
        Box(Modifier.weight(1f).height(1.dp).background(Color(0xFF3A3440)))
    }
}

/** Título de tela com botão voltar. */
@Composable
fun TopoVoltar(titulo: String, aoVoltar: () -> Unit, direita: String? = null) {
    Row(Modifier.fillMaxWidth().barraStatus().padding(start = 6.dp, end = 15.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).toque(aoVoltar), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ChevronLeft, null, Modifier.size(32.dp)) }
        Text(titulo, Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (direita != null) Text(direita, fontSize = 13.sp, color = Mudo)
    }
}

/** Campo de texto escuro com ícone. */
@Composable
fun CampoTexto(
    valor: String,
    aoMudar: (String) -> Unit,
    dica: String,
    icone: ImageVector,
    senha: Boolean = false,
    teclado: KeyboardType = KeyboardType.Text,
) {
    var ver by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF261D25))
            .border(1.dp, Color(0xFF3A2D38), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icone, null, Modifier.size(20.dp), tint = Mudo)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (valor.isEmpty()) Text(dica, color = Mudo, fontSize = 15.sp)
            BasicTextField(
                value = valor, onValueChange = aoMudar, singleLine = true,
                textStyle = TextStyle(color = Texto, fontSize = 15.sp, fontFamily = Poppins),
                cursorBrush = SolidColor(Rosa),
                visualTransformation = if (senha && !ver) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (senha) KeyboardType.Password else teclado),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (senha) {
            Icon(if (ver) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, null, Modifier.size(20.dp).toque { ver = !ver }, tint = MudoClaro)
        }
    }
}

/** Chip de categoria (Busca, Obra). */
@Composable
fun Chip(texto: String, ativo: Boolean = false, tamanho: TextUnit = 14.sp, onClick: () -> Unit) {
    Text(
        texto, fontSize = tamanho, lineHeight = tamanho * 1.25f, color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (ativo) Gradiente else SolidColor(Color(0xFF2A2930)))
            .toque(onClick).padding(horizontal = 7.dp, vertical = 4.dp),
    )
}

@Composable
fun BolinhaAvatar(letra: String, tamanho: Dp) {
    Box(Modifier.size(tamanho).clip(CircleShape).background(Gradiente), contentAlignment = Alignment.Center) {
        Text(letra.uppercase(), fontSize = (tamanho.value * 0.42f).sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
fun MochiLogo(modifier: Modifier = Modifier, piscando: Boolean = true) {
    Image(painterResource(if (piscando) R.drawable.moti_piscando else R.drawable.moti), null, modifier)
}

// ---------- ações do sistema ----------
fun abrirExterno(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

fun compartilhar(ctx: Context, texto: String) {
    val envio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto)
    runCatching { ctx.startActivity(Intent.createChooser(envio, "Compartilhar").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Links internos do painel ("#obra/12", "#lista/novos") abrem telas do app; o resto abre fora. */
fun abrirLink(ctx: Context, nav: NavController, link: String?) {
    if (link.isNullOrBlank()) return
    if (link.startsWith("#")) {
        val rota = link.removePrefix("#")
        runCatching { nav.navigate(rota) }
    } else abrirExterno(ctx, link)
}

val PaddingTela = PaddingValues(horizontal = 15.dp)

/** Carrossel de faixas (como "MOVE YOUR BOOKSHELF" / "DIVE INTO NOVELS"): a próxima aparece na borda. */
@Composable
fun CarrosselPromo(promos: List<Promo>, modifier: Modifier = Modifier, aoTocar: (Promo) -> Unit) {
    if (promos.isEmpty()) return
    val pager = androidx.compose.foundation.pager.rememberPagerState { promos.size }
    LaunchedEffect(pager, promos.size) {
        while (promos.size > 1) {
            delay(4500)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % promos.size)
        }
    }
    androidx.compose.foundation.pager.HorizontalPager(
        pager, modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 15.dp, end = 23.dp), pageSpacing = 8.dp,
    ) { i -> FaixaPromo(promos[i], i) { Repo.registrarAnuncio(promos[i].anuncio, "clique"); aoTocar(promos[i]) } }
    // conta a visualização do anúncio que está na tela
    LaunchedEffect(pager.currentPage, promos) { promos.getOrNull(pager.currentPage)?.let { Repo.registrarAnuncio(it.anuncio, "ver") } }
}

/**
 * O app fica em tela cheia (barras do sistema escondidas), mas o conteúdo continua começando
 * abaixo de onde ficaria a barra de status — igual aos prints, sem colar no topo nem na câmera.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun Modifier.barraStatus(): Modifier = composed {
    windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBarsIgnoringVisibility)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun Modifier.barraNavegacao(): Modifier = composed {
    windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBarsIgnoringVisibility)
}


/** Toque com "apertão": o item encolhe um pouco enquanto o dedo está em cima e volta com efeito de mola. */
fun Modifier.apertar(escala: Float = 0.95f, onClick: () -> Unit): Modifier = composed {
    val fonte = remember { MutableInteractionSource() }
    val apertado by fonte.collectIsPressedAsState()
    val s by androidx.compose.animation.core.animateFloatAsState(
        if (apertado) escala else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 600f), label = "apertar",
    )
    graphicsLayer { scaleX = s; scaleY = s }.clickable(interactionSource = fonte, indication = null, onClick = onClick)
}

/** Brilho que passa por cima do espaço enquanto a imagem/lista carrega (esqueleto). */
fun Modifier.brilho(): Modifier = composed {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "brilho")
    val x by t.animateFloat(
        -1f, 2f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1300, easing = androidx.compose.animation.core.LinearEasing)),
        label = "x",
    )
    drawBehind {
        val w = size.width
        drawRect(
            Brush.linearGradient(
                listOf(Color(0xFF151318), Color(0xFF2A2630), Color(0xFF151318)),
                start = androidx.compose.ui.geometry.Offset(w * x - w * 0.6f, 0f),
                end = androidx.compose.ui.geometry.Offset(w * x + w * 0.6f, size.height),
            ),
        )
    }
}

/** Esqueleto da grade de capas (3 colunas) enquanto a primeira página carrega. */
@Composable
fun EsqueletoGrade(linhas: Int = 2) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        repeat(linhas) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.5.dp)) {
                repeat(3) {
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clip(RoundedCornerShape(3.dp)).brilho())
                        Box(Modifier.padding(top = 6.dp).fillMaxWidth(0.9f).height(11.dp).clip(RoundedCornerShape(3.dp)).brilho())
                        Box(Modifier.padding(top = 4.dp).fillMaxWidth(0.55f).height(9.dp).clip(RoundedCornerShape(3.dp)).brilho())
                    }
                }
            }
        }
    }
}
