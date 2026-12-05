package com.motiscan.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.navigation.NavController
import coil.imageLoader
import com.motiscan.app.R
import com.motiscan.app.dados.Downloads
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Prefs

// cores da tela "More" do modelo
private val BarraTopo = Color(0xFF16151A)
private val CartaoMenu = Color(0xFF121117)
private val DivisorMenu = Color(0xFF1E1D23)
private val CinzaSeta = Color(0xFF77737C)
private val AzulMembro = Color(0xFF5B54E8)

@OptIn(coil.annotation.ExperimentalCoilApi::class)
@Composable
fun TelaMais(nav: NavController) {
    val ctx = LocalContext.current
    var alertas by remember { mutableStateOf(Prefs.alertas) }
    var texto by remember { mutableStateOf<Pair<String, String>?>(null) }
    var folhaGemas by remember { mutableStateOf(false) }
    var mostrar18 by remember { mutableStateOf(!Prefs.ocultar18) }
    var perguntar18 by remember { mutableStateOf(false) }
    val trocar18: (Boolean) -> Unit = { v -> mostrar18 = v; Prefs.ocultar18 = !v; Estado.versaoFiltro++ }
    val permissao = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        alertas = ok; Prefs.alertas = ok
    }
    val s = Estado.sessao
    val cfg = Estado.config
    val discord = cfg["discord"]?.takeIf { it.isNotBlank() }
    val instagram = cfg["instagram"]?.takeIf { it.isNotBlank() }
    val apoio = cfg["apoio"]?.takeIf { it.isNotBlank() }
    val versao = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
    val lidos = Estado.leituras.values.sumOf { it.lidos.size }

    Column(Modifier.fillMaxSize().background(Fundo)) {
        // barra "More"
        Box(Modifier.fillMaxWidth().background(BarraTopo).barraStatus().height(53.dp), contentAlignment = Alignment.Center) {
            Text("Mais", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 15.dp)) {
            // perfil
            val perfilAtual = Estado.perfilAtual
            Row(
                Modifier.fillMaxWidth().padding(top = 15.dp, bottom = 23.dp).toque { if (s == null) Estado.pedirLogin("entrar") else Estado.escolherPerfil = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (s != null && perfilAtual != null) AvatarPerfil(perfilAtual, 46.dp, borda = 2.dp)
                else Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFFF3E3EC)), contentAlignment = Alignment.Center) {
                    MochiLogo(Modifier.size(36.dp), piscando = false)
                }
                Column(Modifier.padding(start = 15.dp).weight(1f)) {
                    if (s != null && perfilAtual != null) Text(
                        perfilAtual.nome, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (s != null) s.email ?: Estado.perfil?.nome ?: "" else "Entrar ou criar conta",
                        fontSize = 15.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            s == null -> "Salve sua lista e continue de onde parou"
                            Estado.perfil?.cargo == "admin" -> "Conta MotiScan · Admin"
                            Estado.perfil?.cargo == "moderador" -> "Conta MotiScan · Moderador"
                            else -> "Conta MotiScan"
                        },
                        fontSize = 11.sp, lineHeight = 14.sp, color = Color(0xFF8C8892),
                    )
                }
                if (s != null) Text(
                    if (Estado.perfis.size > 1) "Trocar perfil" else "Perfis",
                    Modifier.clip(RoundedCornerShape(50)).border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                )
            }

            // cartão "Membership"
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).border(1.dp, AzulMembro, RoundedCornerShape(6.dp))
                    .background(Color(0xFF0D0C22)).toque { apoio?.let { abrirExterno(ctx, it) } ?: nav.aba("minhas") },
            ) {
                Row(Modifier.fillMaxWidth().height(35.dp).background(Color(0xFF1D1B3B)).padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MochiLogo(Modifier.size(17.dp), piscando = false)
                    Text(" Membro", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White)
                    Text(
                        if (apoio != null) "  Apoie e ajude a scan a continuar" else "  Ler na MotiScan é sempre grátis",
                        Modifier.weight(1f), fontSize = 9.5.sp, color = Color(0xFFB7B3C9), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = Color.White)
                }
                Row(Modifier.fillMaxWidth().height(79.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(fontSize = 15.sp)) { append("Já li ") }
                                withStyle(SpanStyle(fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)) { append("$lidos") }
                            },
                            color = Color(0xFF6A5CF5), fontWeight = FontWeight.SemiBold, lineHeight = 26.sp,
                        )
                        Text("capítulos na MotiScan", Modifier.padding(top = 2.dp), fontSize = 12.sp, color = Color.White)
                    }
                    Box(Modifier.width(1.dp).height(52.dp).background(Color(0xFF34324C)))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(width = 22.dp, height = 17.dp).background(AzulMembro, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.AllInclusive, null, Modifier.size(14.dp), tint = Color(0xFFD9D6FF))
                        }
                        Text(
                            "Biblioteca liberada\nsem nenhum limite", Modifier.padding(top = 6.dp),
                            fontSize = 12.sp, lineHeight = 15.sp, color = Color.White, textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            // cartão das gemas
            Row(
                Modifier.padding(top = 12.dp).fillMaxWidth().height(55.dp).clip(RoundedCornerShape(6.dp)).background(CartaoMenu)
                    .toque { folhaGemas = true }.padding(start = 21.dp, end = 21.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Gema(17.dp)
                Text("  ${milhar(Estado.gemas)}", Modifier.weight(1f), fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = CinzaSeta)
            }

            // faixa especial
            Box(
                Modifier.padding(top = 12.dp).fillMaxWidth().height(86.dp).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF2A1430), Color(0xFF14091A), Color(0xFF000000))))
                    .toque { (discord ?: instagram)?.let { abrirExterno(ctx, it) } ?: nav.aba("destaques") },
            ) {
                Imagem(R.drawable.moti, Modifier.padding(start = 18.dp).size(38.dp).rotate(-18f), escala = androidx.compose.ui.layout.ContentScale.Fit)
                Imagem(R.drawable.moti_piscando, Modifier.align(Alignment.BottomEnd).padding(end = 18.dp).size(42.dp).rotate(14f), escala = androidx.compose.ui.layout.ContentScale.Fit)
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        buildAnnotatedString {
                            append("Especial para leitoras da ")
                            withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = Color(0xFFFF5CD0))) { append("MOTI") }
                        },
                        fontSize = 12.sp, color = Color(0xFFFF79C9),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (discord != null) "Converse com a gente no Discord!" else "Novos capítulos todo dia!",
                            fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        )
                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = Color.White)
                    }
                }
            }

            // grupo 1
            Grupo(Modifier.padding(top = 12.dp)) {
                val ck = Estado.checkin
                Linha("Check-in diário", valor = if (ck?.pode == true && ck.ativo) "Disponível 💎" else null) { nav.navigate("checkin") }
                val conquistas = listaConquistas()
                Linha("Minhas conquistas", valor = "${conquistas.count { it.feita }}/${conquistas.size} 🏅") { nav.navigate("conquistas") }
                Linha("Continuar lendo") { nav.navigate("minhas?aba=lendo") }
                Linha("Minha lista") { nav.aba("minhas") }
                Linha("Downloads", valor = Downloads.itens.size.takeIf { it > 0 }?.toString()) { nav.navigate("minhas?aba=downloads") }
                Linha("Notificações de capítulos", chave = alertas) {
                    val novo = !alertas
                    if (novo && Build.VERSION.SDK_INT >= 33) permissao.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else { alertas = novo; Prefs.alertas = novo }
                }
                Linha("Mostrar obras +18", chave = mostrar18) {
                    if (!mostrar18 && !Prefs.confirmou18) perguntar18 = true else trocar18(!mostrar18)
                }
                Linha("Limpar imagens guardadas") {
                    ctx.imageLoader.memoryCache?.clear()
                    ctx.imageLoader.diskCache?.clear()
                    Estado.avisar("Pronto! Imagens temporárias apagadas.")
                }
                Linha("Quero ajudar a traduzir", ultima = true) {
                    (discord ?: instagram)?.let { abrirExterno(ctx, it) }
                        ?: run { texto = "Quero ajudar a traduzir" to "Fale com a equipe da MotiScan pelas nossas redes. Em breve teremos um formulário aqui no app 🌸" }
                }
            }

            // grupo 2
            Grupo(Modifier.padding(top = 11.dp)) {
                Linha("Central de ajuda") {
                    discord?.let { abrirExterno(ctx, it) } ?: run {
                        texto = "Central de ajuda" to "• Capítulos baixados ficam em Minhas Obras › Downloads e abrem sem internet.\n• Toque na bandeira de um capítulo para avisar sobre páginas faltando.\n• Ligue o sino de uma obra para receber aviso de capítulo novo."
                    }
                }
                Linha("Avisos") {
                    texto = "Avisos" to (cfg["aviso_global"]?.takeIf { it.isNotBlank() } ?: "Nenhum aviso no momento 🌸")
                }
                Linha("Termos de uso") {
                    texto = "Termos de uso" to "A MotiScan é um projeto de fãs, sem fins lucrativos. As obras pertencem aos seus autores; apoie as versões oficiais quando chegarem ao Brasil. Não compartilhe capítulos em outros sites."
                }
                Linha("Política de privacidade") {
                    texto = "Política de privacidade" to "Guardamos apenas o seu e-mail, as obras que você salva, o que você leu e suas curtidas, para o app funcionar. Nada é vendido ou compartilhado. Para apagar sua conta, fale com a equipe."
                }
                versaoParaAtualizar(ctx)?.let { v ->
                    Linha("Atualizar o app (2.0.$v)", destaque = true) { abrirExterno(ctx, cfg["app_link"]?.takeIf { it.isNotBlank() } ?: LINK_APK) }
                }
                Linha("Versão", valor = versao, seta = false, ultima = true) { }
            }

            // grupo 3
            Grupo(Modifier.padding(top = 11.dp)) {
                if (s != null) Linha("Sair da conta", ultima = true) { Estado.sair(); Estado.avisar("Você saiu da conta") }
                else Linha("Entrar ou criar conta", ultima = true) { Estado.pedirLogin("entrar") }
            }

            // redes
            Row(Modifier.fillMaxWidth().padding(top = 51.dp), horizontalArrangement = Arrangement.Center) {
                if (instagram != null) Rede({ IconeInstagram() }) { abrirExterno(ctx, instagram) }
                if (discord != null) Rede({ Icon(Icons.Filled.SportsEsports, null, Modifier.size(20.dp), tint = Color(0xFFE5E3E8)) }) { abrirExterno(ctx, discord) }
                if (apoio != null) Rede({ Icon(Icons.Filled.Favorite, null, Modifier.size(18.dp), tint = Color(0xFFE5E3E8)) }) { abrirExterno(ctx, apoio) }
                Rede({ Icon(Icons.Filled.Share, null, Modifier.size(18.dp), tint = Color(0xFFE5E3E8)) }) {
                    compartilhar(ctx, "Leia shoujos na MotiScan 🌸 $LINK_APK")
                }
            }
            Text(
                "Siga a MotiScan para mais novidades!", Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 22.dp),
                fontSize = 12.5.sp, color = Color(0xFF5F5C63), textAlign = TextAlign.Center,
            )
        }
    }

    if (perguntar18) Aviso18(aoConfirmar = { Prefs.confirmou18 = true; perguntar18 = false; trocar18(true) }, aoVoltar = { perguntar18 = false })
    if (folhaGemas) FolhaGemas(null, emptyList(), null, { folhaGemas = false }) { }
    texto?.let { (t, corpo) ->
        Dialog(onDismissRequest = { texto = null }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1A21)).padding(22.dp)) {
                Text(t, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(corpo, Modifier.padding(top = 10.dp), fontSize = 13.5.sp, lineHeight = 19.sp, color = Color(0xFFD4D0D8))
                Text(
                    "Fechar", Modifier.align(Alignment.End).padding(top = 18.dp).toque { texto = null },
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Rosa,
                )
            }
        }
    }
}

@Composable
private fun Grupo(modifier: Modifier = Modifier, conteudo: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(CartaoMenu)) { conteudo() }
}

@Composable
private fun Linha(
    texto: String, valor: String? = null, chave: Boolean? = null, seta: Boolean = true,
    ultima: Boolean = false, destaque: Boolean = false, onClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(59.dp).toque(onClick).padding(start = 19.dp, end = 17.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(texto, Modifier.weight(1f), fontSize = 15.sp, color = if (destaque) Rosa else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (valor != null) Text(valor, Modifier.padding(start = 8.dp), fontSize = 13.sp, color = Color(0xFF9A96A0))
        when {
            chave != null -> Box(
                Modifier.width(40.dp).height(23.dp).clip(RoundedCornerShape(12.dp)).background(if (chave) Rosa else Color(0xFF34323A)),
            ) {
                Box(Modifier.padding(3.dp).size(17.dp).align(if (chave) Alignment.CenterEnd else Alignment.CenterStart).background(Color.White, CircleShape))
            }
            seta && valor == null -> Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = CinzaSeta)
        }
    }
    if (!ultima) HorizontalDivider(Modifier.padding(horizontal = 19.dp), color = DivisorMenu)
}

@Composable
private fun Rede(icone: @Composable () -> Unit, onClick: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 4.5.dp).size(36.dp).clip(CircleShape).background(Color(0xFF3A3A3E)).toque(onClick),
        contentAlignment = Alignment.Center,
    ) { icone() }
}

/** Ícone do Instagram desenhado (quadrado arredondado + círculo + pontinho). */
@Composable
private fun IconeInstagram() {
    Canvas(Modifier.size(17.dp)) {
        val w = size.minDimension
        val traco = w * 0.11f
        val cor = Color(0xFFE5E3E8)
        drawRoundRect(cor, Offset(traco / 2, traco / 2), Size(w - traco, w - traco), CornerRadius(w * 0.3f), style = Stroke(traco))
        drawCircle(cor, w * 0.21f, center, style = Stroke(traco))
        drawCircle(cor, w * 0.06f, Offset(w * 0.74f, w * 0.26f))
    }
}

@Suppress("unused")
private fun naoUsado(i: ImageVector) = Modifier.fillMaxHeight()
