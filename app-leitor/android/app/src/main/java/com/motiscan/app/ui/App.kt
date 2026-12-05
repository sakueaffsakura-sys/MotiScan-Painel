package com.motiscan.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.wrapContentWidth
import com.motiscan.app.R
import androidx.compose.foundation.Image
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.motiscan.app.dados.Anuncio
import com.motiscan.app.dados.Api
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Prefs
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.msgErro
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Muda de aba sem empilhar telas (como a barra de baixo do modelo). */
/**
 * Troca de aba: volta até o Início e abre a aba pedida (uma só por vez).
 * Antes salvava/restaurava a pilha de cada aba; quando outra tela abria "Minhas Obras" com um filtro
 * (ex.: Continuar lendo), a restauração trazia a tela errada e parecia que o botão não respondia.
 */
fun NavController.aba(rota: String) {
    val atual = currentBackStackEntry?.destination?.route?.substringBefore('?')
    val destino = rota.substringBefore('?')
    if (atual == destino && !rota.contains('?')) return
    navigate(rota) {
        popUpTo(graph.findStartDestination().id)
        launchSingleTop = true
    }
}

/** Abas da barra de baixo: ícones desenhados em res/drawable (iguais aos do modelo) e nomes em res/values/strings.xml. */
private data class Aba(val rota: String, val nome: Int, val vazio: Int, val cheio: Int)

private val ABAS = listOf(
    Aba("inicio", R.string.aba_inicio, R.drawable.ic_nav_inicio, R.drawable.ic_nav_inicio_cheio),
    Aba("busca", R.string.aba_busca, R.drawable.ic_nav_busca, R.drawable.ic_nav_busca_cheio),
    Aba("destaques", R.string.aba_destaques, R.drawable.ic_nav_ofertas, R.drawable.ic_nav_ofertas_cheio),
    Aba("minhas", R.string.aba_minhas, R.drawable.ic_nav_minhas, R.drawable.ic_nav_minhas_cheio),
    Aba("mais", R.string.aba_mais, R.drawable.ic_nav_mais, R.drawable.ic_nav_mais_cheio),
)

@Composable
fun AppMoti() {
    var pronto by remember { mutableStateOf(false) }
    var mostrarEntrada by remember { mutableStateOf(!Estado.logado && !Prefs.explorou) }
    val nav = rememberNavController()

    LaunchedEffect(Unit) {
        val inicio = System.currentTimeMillis()
        Estado.carregarTudo()
        val falta = 1200 - (System.currentTimeMillis() - inicio)
        if (falta > 0) delay(falta)
        pronto = true
    }
    LaunchedEffect(Estado.sessao) { if (Estado.sessao != null) mostrarEntrada = false }
    LaunchedEffect(Estado.abrirTela, pronto) {
        val t = Estado.abrirTela
        if (pronto && t != null) { Estado.abrirTela = null; mostrarEntrada = false; nav.navigate(t) { launchSingleTop = true } }
    }
    LaunchedEffect(Estado.abrirObra, pronto) {
        val id = Estado.abrirObra
        if (pronto && id != null) { Estado.abrirObra = null; mostrarEntrada = false; nav.navigate("obra/$id") }
    }

    Box(Modifier.fillMaxSize().background(Fundo)) {
        val entrada by nav.currentBackStackEntryAsState()
        val rota = entrada?.destination?.route?.substringBefore('?')?.substringBefore('/')
        Column(Modifier.fillMaxSize()) {
            val curta = integerResource(R.integer.anim_curta)
            val media = integerResource(R.integer.anim_media)
            NavHost(
                nav, startDestination = "inicio", modifier = Modifier.weight(1f),
                enterTransition = { fadeIn(tween(curta)) }, exitTransition = { fadeOut(tween(curta)) },
                popEnterTransition = { fadeIn(tween(curta)) }, popExitTransition = { fadeOut(tween(curta)) },
            ) {
                composable("inicio") { TelaInicio(nav) }
                composable("busca") { TelaBusca(nav) }
                composable("destaques") { TelaDestaques(nav) }
                composable(
                    "minhas?aba={aba}",
                    arguments = listOf(navArgument("aba") { type = NavType.StringType; defaultValue = "salvas" }),
                ) { e -> TelaMinhas(nav, e.arguments?.getString("aba") ?: "salvas") }
                composable("mais") { TelaMais(nav) }
                composable(
                    "conquistas",
                    enterTransition = { slideInHorizontally(tween(media)) { it } + fadeIn(tween(curta)) },
                    popExitTransition = { slideOutHorizontally(tween(media)) { it } + fadeOut(tween(media)) },
                ) { TelaConquistas(nav) }
                composable(
                    "checkin",
                    enterTransition = { scaleIn(tween(media), initialScale = 0.92f) + fadeIn(tween(media)) },
                    popExitTransition = { scaleOut(tween(curta), targetScale = 0.92f) + fadeOut(tween(curta)) },
                ) { TelaCheckin(nav) }
                composable(
                    "obra/{id}?aba={aba}",
                    enterTransition = { slideInHorizontally(tween(media)) { it } + fadeIn(tween(curta)) },
                    popExitTransition = { slideOutHorizontally(tween(media)) { it } + fadeOut(tween(media)) },
                    arguments = listOf(
                        navArgument("id") { type = NavType.LongType },
                        navArgument("aba") { type = NavType.StringType; defaultValue = "capitulos" },
                    ),
                ) { e -> TelaObra(nav, e.arguments?.getLong("id") ?: 0L, e.arguments?.getString("aba") ?: "capitulos") }
                composable(
                    "ler/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType }),
                    enterTransition = { slideInVertically(tween(media)) { it / 6 } + fadeIn(tween(media)) },
                    popExitTransition = { fadeOut(tween(curta)) },
                ) { e ->
                    TelaLeitor(nav, e.arguments?.getLong("id") ?: 0L)
                }
                composable("lista/{qual}") { e -> TelaLista(nav, e.arguments?.getString("qual") ?: "novos") }
                composable("genero/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    TelaGenero(nav, e.arguments?.getLong("id") ?: 0L)
                }
            }
            if (rota in setOf("inicio", "busca", "destaques", "minhas", "mais")) BarraBaixo(rota, nav)
        }

        if (mostrarEntrada) TelaEntrada(aoExplorar = { Prefs.explorou = true; mostrarEntrada = false })
        // "Quem vai ler hoje?" (contas com 2+ perfis, ao abrir o app, ou quando a pessoa pede para trocar)
        AnimatedVisibility(pronto && Estado.logado && Estado.escolherPerfil, enter = fadeIn(tween(300)), exit = fadeOut(tween(250))) { TelaPerfis() }
        // versão nova publicada e atualização obrigatória: bloqueia até instalar
        val versaoNova = if (pronto && atualizacaoObrigatoria()) versaoParaAtualizar(LocalContext.current) else null
        var maior by remember { mutableStateOf(Prefs.maiorIdade) }
        val versaoOpcional = if (pronto && pedidoAtualizar) versaoParaAtualizar(LocalContext.current) else null
        if (versaoNova != null) TelaAtualizacaoObrigatoria(versaoNova)
        else if (versaoOpcional != null) TelaAtualizacao(versaoOpcional, obrigatoria = false) { pedidoAtualizar = false }
        else if (pronto && !maior) TelaMaiorIdade { Prefs.maiorIdade = true; maior = true }
        else if (pronto && emManutencao()) TelaManutencao()
        else if (pronto && !mostrarEntrada && !Estado.escolherPerfil) Popups(nav)
        FolhaLoginHost()
        AvisoHost()
        AnimatedVisibility(!pronto, exit = fadeOut(tween(450)) + scaleOut(targetScale = 1.08f, animationSpec = tween(450))) { Abertura() }
    }
}

@Composable
private fun BarraBaixo(rota: String?, nav: NavController) {
    Column(Modifier.fillMaxWidth().background(Fundo)) {
        Row(Modifier.fillMaxWidth().height(dimensionResource(R.dimen.altura_barra_baixo))) {
            ABAS.forEach { a ->
                val sel = rota == a.rota
                val cor by androidx.compose.animation.animateColorAsState(
                    if (sel) colorResource(R.color.texto) else colorResource(R.color.aba_barra), androidx.compose.animation.core.tween(220), label = "aba",
                )
                val nome = stringResource(a.nome)
                Column(
                    Modifier.weight(1f).fillMaxHeight().toque { nav.aba(a.rota) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    // ícone dá um pulinho quando a aba é escolhida
                    val pulo = remember { androidx.compose.animation.core.Animatable(1f) }
                    LaunchedEffect(sel) {
                        if (sel) { pulo.snapTo(0.78f); pulo.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 520f)) }
                    }
                    Box(Modifier.graphicsLayer { scaleX = pulo.value; scaleY = pulo.value }) {
                        // ícone cheio tem detalhes recortados em preto: sem tingir (tingir pintava tudo de branco, virando uma bolinha)
                        Icon(painterResource(if (sel) a.cheio else a.vazio), nome, Modifier.size(dimensionResource(R.dimen.icone_barra_baixo)), tint = if (sel) Color.Unspecified else cor)
                        if (a.rota == "minhas" && Estado.novidade) {
                            Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(Vermelho, CircleShape))
                        }
                    }
                    Text(nome, Modifier.padding(top = 3.dp).wrapContentWidth(unbounded = true), fontSize = 10.sp, lineHeight = 12.sp, letterSpacing = (-0.1).sp, color = cor, maxLines = 1, softWrap = false)
                }
            }
        }
        Spacer(Modifier.barraNavegacao())
    }
}

/** Abertura: degradê rosa/roxo com o mochi pulando. */
@Composable
private fun Abertura() {
    val anim = rememberInfiniteTransition(label = "abertura")
    val pulo by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulo")
    Box(
        Modifier.fillMaxSize().background(
            Brush.linearGradient(listOf(colorResource(R.color.abertura_topo), colorResource(R.color.abertura_baixo)), start = Offset.Zero, end = Offset(0f, Float.POSITIVE_INFINITY)),
        ),
        contentAlignment = Alignment.Center,
    ) {
        MochiLogo(
            Modifier.size(132.dp).graphicsLayer {
                translationY = -18f * pulo
                scaleX = 1f + 0.04f * pulo
                scaleY = 1f - 0.04f * pulo
            },
            piscando = false,
        )
    }
}

/** Pedido de notificações (1ª vez) e anúncio pop-up do dia. */
@Composable
private fun Popups(nav: NavController) {
    val ctx = LocalContext.current
    var sino by remember { mutableStateOf(!Prefs.sinoPerguntado) }
    var promo by remember { mutableStateOf<Anuncio?>(null) }
    var atualizar by remember { mutableStateOf<Long?>(null) }
    val pedirPermissao = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        Prefs.alertas = ok
        Estado.avisar(if (ok) "Notificações ativadas 🔔" else "Notificações desativadas")
    }
    LaunchedEffect(sino) {
        if (!sino) {
            delay(700)
            val hoje = LocalDate.now().toString()
            // o painel mandou avisar de uma versão nova (1x por dia)
            val nova = versaoParaAtualizar(ctx)
            if (nova != null && Prefs.texto("atualizar_$nova") != hoje) {
                Prefs.texto("atualizar_$nova", hoje)
                atualizar = nova
                return@LaunchedEffect
            }
            // check-in diário: aparece sozinho quando as 24h passam (visitante vê 1x por dia, com "Entrar para coletar")
            if (!Estado.logado && Prefs.texto("checkin_visita") != hoje) {
                Prefs.texto("checkin_visita", hoje)
                Estado.atualizarCheckin()
                if (Estado.checkin?.ativo != false) { nav.navigate("checkin"); return@LaunchedEffect }
            }
            if (Estado.logado) {
                Estado.atualizarCheckin()
                val ck = Estado.checkin
                if (ck != null && ck.ativo && ck.pode) {
                    val marca = ck.ultimo_em ?: "primeiro"
                    if (Prefs.texto("checkin_mostrado") != marca) {
                        Prefs.texto("checkin_mostrado", marca)
                        nav.navigate("checkin")
                        return@LaunchedEffect
                    }
                }
            }
            // o banco já respeita o limite por dia; aqui segura 1 pop-up por dia no aparelho
            promo = runCatching { Repo.anuncios(listOf("popup")).firstOrNull() }.getOrNull()
                ?.takeIf { Prefs.texto("popup_${it.id}") != hoje }
                ?.also { Prefs.texto("popup_${it.id}", hoje); Repo.registrarAnuncio(it.id, "ver") }
        }
    }
    if (sino) {
        Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF2A292E)).padding(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(painterResource(R.drawable.ilustracao_sino), null, Modifier.size(width = 64.dp, height = 60.dp))
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.notif_titulo), fontSize = 19.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.notif_texto), fontSize = 13.5.sp, color = Color(0xFFD4D2D8), textAlign = TextAlign.Center, lineHeight = 18.sp)
                    Spacer(Modifier.height(18.dp))
                    Box(
                        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(colorResource(R.color.indigo_botao)).toque {
                            Prefs.sinoPerguntado = true; sino = false
                            if (Build.VERSION.SDK_INT >= 33) pedirPermissao.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else { Prefs.alertas = true; Estado.avisar("Notificações ativadas 🔔") }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Text(stringResource(R.string.notif_sim), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
                }
                Text(stringResource(R.string.talvez_depois), Modifier.padding(top = 24.dp).toque { Prefs.sinoPerguntado = true; Prefs.alertas = false; sino = false }, fontSize = 15.sp, color = Color.White)
            }
        }
    }
    atualizar?.let { v -> DialogoAtualizar(v) { atualizar = null } }
    promo?.let { p ->
        Dialog(onDismissRequest = { promo = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF1A0F18))) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.82f)) {
                        Imagem(p.imagem_url, Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xFF1A0F18))))
                        Text(
                            p.titulo, Modifier.align(Alignment.BottomCenter).padding(16.dp), fontFamily = Serifa, fontSize = 30.sp,
                            fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, lineHeight = 32.sp,
                            style = TextStyle(shadow = sombraTexto),
                        )
                    }
                    if (!p.link.isNullOrBlank()) {
                        Box(
                            Modifier.fillMaxWidth().height(46.dp).background(Color(0xFFDE7AA6)).toque { promo = null; Repo.registrarAnuncio(p.id, "clique"); abrirLink(ctx, nav, p.link) },
                            contentAlignment = Alignment.Center,
                        ) { Text(stringResource(R.string.ler_agora), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
                    }
                }
                Text(stringResource(R.string.fechar), Modifier.padding(top = 18.dp).toque { promo = null }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }
    }
}

/** Folha de login / cadastro / recuperar senha (abre de qualquer tela). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolhaLoginHost() {
    val pedido = Estado.pedidoLogin ?: return
    ModalBottomSheet(
        onDismissRequest = { Estado.pedidoLogin = null },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Fundo2,
    ) {
        var modo by remember(pedido) { mutableStateOf(pedido.first) }
        var email by remember { mutableStateOf("") }
        var senha by remember { mutableStateOf("") }
        var nome by remember { mutableStateOf("") }
        var maior18 by remember { mutableStateOf(false) }
        var msg by remember(modo) { mutableStateOf(if (modo == pedido.first) pedido.second else "") }
        var ok by remember(modo) { mutableStateOf(false) }
        var ocupado by remember { mutableStateOf(false) }
        val escopo = rememberCoroutineScope()
        val criar = modo == "criar"
        val esqueci = modo == "esqueci"
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).barraNavegacao()) {
            Text(if (criar) "Criar conta" else if (esqueci) "Recuperar senha" else "Entrar", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                if (criar) "Salve suas obras e continue de onde parou." else if (esqueci) "Enviaremos um link para o seu e-mail." else "Bem-vindo(a) de volta!",
                Modifier.padding(top = 2.dp, bottom = 18.dp), fontSize = 14.sp, color = Mudo,
            )
            if (criar) { CampoTexto(nome, { nome = it }, "Nome", Icons.Outlined.Person); Spacer(Modifier.height(10.dp)) }
            CampoTexto(email, { email = it.trim() }, "E-mail", Icons.Outlined.Email, teclado = KeyboardType.Email)
            if (!esqueci) { Spacer(Modifier.height(10.dp)); CampoTexto(senha, { senha = it }, "Senha", Icons.Outlined.Lock, senha = true) }
            if (criar) Row(
                Modifier.padding(top = 12.dp).fillMaxWidth().toque { maior18 = !maior18 },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (maior18) Rosa else Color(0xFF2A2830)),
                    contentAlignment = Alignment.Center,
                ) { if (maior18) Text("✓", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                Text("Confirmo que tenho 18 anos ou mais", Modifier.padding(start = 10.dp), fontSize = 13.5.sp, color = Color.White)
            }
            Text(msg, Modifier.padding(vertical = 10.dp), fontSize = 13.sp, color = if (ok) Verde else Color(0xFFFF8AA8))
            BotaoGradiente(if (ocupado) "Aguarde…" else if (criar) "Criar conta" else if (esqueci) "Enviar link" else "Entrar", ativo = !ocupado) {
                if (criar && !maior18) { ok = false; msg = "A MotiScan é só para maiores de 18 anos. Marque a confirmação para continuar."; return@BotaoGradiente }
                if (email.isBlank() || (!esqueci && senha.length < 6)) { ok = false; msg = if (email.isBlank()) "Digite seu e-mail." else "A senha precisa ter pelo menos 6 caracteres."; return@BotaoGradiente }
                ocupado = true
                escopo.launch {
                    try {
                        when {
                            esqueci -> { Api.recuperarSenha(email); ok = true; msg = "Link enviado! Confira seu e-mail." }
                            criar -> {
                                Api.criarConta(email, senha, nome.trim()); Estado.carregarConta(); Estado.pedidoLogin = null
                                Estado.avisar("Conta criada! 🌸")
                                abrirCheckinSePuder()
                            }
                            else -> {
                                Api.entrar(email, senha); Estado.carregarConta(); Estado.pedidoLogin = null
                                Estado.avisar("Olá, ${Estado.perfil?.nome ?: "leitor(a)"}! 🌸")
                                abrirCheckinSePuder()
                            }
                        }
                    } catch (e: Exception) { ok = false; msg = msgErro(e) }
                    ocupado = false
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.Center) {
                when {
                    criar -> { Text("Já tem conta? ", fontSize = 14.sp, color = Mudo); Text("Entrar", Modifier.toque { modo = "entrar" }, fontSize = 14.sp, color = Rosa2, fontWeight = FontWeight.SemiBold) }
                    esqueci -> Text("Voltar para entrar", Modifier.toque { modo = "entrar" }, fontSize = 14.sp, color = Rosa2, fontWeight = FontWeight.SemiBold)
                    else -> {
                        Text("Esqueceu a senha?", Modifier.toque { modo = "esqueci" }, fontSize = 14.sp, color = Rosa2, fontWeight = FontWeight.SemiBold)
                        Text("  ·  ", fontSize = 14.sp, color = Mudo)
                        Text("Criar conta", Modifier.toque { modo = "criar" }, fontSize = 14.sp, color = Rosa2, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** Aviso rápido na parte de baixo da tela. */
@Composable
private fun AvisoHost() {
    val msg = Estado.aviso
    var ultimo by remember { mutableStateOf("") }
    LaunchedEffect(msg) { if (msg != null) { ultimo = msg; delay(2600); Estado.aviso = null } }
    Box(Modifier.fillMaxSize().barraNavegacao().padding(bottom = 86.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(msg != null, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut()) {
            Text(
                msg ?: ultimo, Modifier.padding(horizontal = 24.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2F2530)).padding(horizontal = 18.dp, vertical = 11.dp),
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            )
        }
    }
}

/** Depois de entrar ou criar conta, abre o check-in se ele estiver liberado. */
private suspend fun abrirCheckinSePuder() {
    Estado.atualizarCheckin()
    val ck = Estado.checkin
    if (ck != null && ck.ativo && ck.pode) {
        Prefs.texto("checkin_mostrado", ck.ultimo_em ?: "primeiro")
        Estado.abrirTela = "checkin"
    }
}
