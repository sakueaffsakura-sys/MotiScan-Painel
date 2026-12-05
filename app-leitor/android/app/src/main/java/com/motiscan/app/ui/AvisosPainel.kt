package com.motiscan.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.pm.PackageInfoCompat
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Prefs
import com.motiscan.app.dados.Repo
import kotlinx.coroutines.launch

/*
 * Tudo aqui é controlado pelo painel (Configuração):
 *  - aviso_global → faixa de aviso no Início
 *  - manutencao   → tela de manutenção (a equipe continua entrando)
 *  - app_versao / app_link → pedido para atualizar o app
 */

const val LINK_APK = "https://github.com/sakueaffsakura-sys/MotiScan-Painel/releases/download/app-leitor/MotiScan.apk"

/** Faixa com o aviso escrito no painel. Some quando a pessoa fecha (até o texto mudar). */
@Composable
fun FaixaAvisoPainel(modifier: Modifier = Modifier) {
    val aviso = Estado.config["aviso_global"]?.trim().orEmpty()
    var fechado by remember(aviso) { mutableStateOf(Prefs.texto("aviso_fechado") == aviso) }
    if (aviso.isEmpty() || fechado) return
    Row(
        modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1E1D23)).padding(start = 9.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(33.dp).clip(CircleShape).background(Color(0xFF3A2F45)), contentAlignment = Alignment.Center) {
            MochiLogo(Modifier.size(27.dp), piscando = false)
        }
        Text(aviso, Modifier.weight(1f).padding(start = 10.dp), fontSize = 14.5.sp, lineHeight = 18.sp, color = Color(0xFFCFCBD3), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Box(Modifier.size(38.dp).toque { Prefs.texto("aviso_fechado", aviso); fechado = true }, contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, "Fechar aviso", Modifier.size(20.dp), tint = Color(0xFF8E8A93))
        }
    }
}

/** Manutenção ligada no painel e a pessoa não é da equipe. */
fun emManutencao(): Boolean {
    val cargo = Estado.perfil?.cargo ?: ""
    return Estado.config["manutencao"] == "true" && cargo != "admin" && cargo != "moderador"
}

@Composable
fun TelaManutencao() {
    val escopo = rememberCoroutineScope()
    var tentando by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(Fundo).toque { }.barraStatus().barraNavegacao().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MochiLogo(Modifier.size(120.dp))
        Spacer(Modifier.height(16.dp))
        Text("Estamos em manutenção", fontSize = 21.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            Estado.config["aviso_global"]?.takeIf { it.isNotBlank() } ?: "Estamos deixando a MotiScan ainda mais fofa. Volte daqui a pouquinho 🌸",
            fontSize = 14.sp, color = MudoClaro, textAlign = TextAlign.Center, lineHeight = 20.sp,
        )
        Spacer(Modifier.height(24.dp))
        BotaoGradiente(if (tentando) "Verificando…" else "Tentar de novo", Modifier.width(220.dp)) {
            if (tentando) return@BotaoGradiente
            tentando = true
            escopo.launch {
                runCatching { Estado.config = Repo.config() }
                tentando = false
            }
        }
        Text(
            "Sou da equipe — entrar", Modifier.padding(top = 22.dp).toque { Estado.pedirLogin("entrar", "Entre com a conta da equipe.") },
            fontSize = 13.sp, color = Mudo,
        )
    }
}

/** versionCode instalado (o GitHub numera cada APK: 2.0.N). */
fun versaoInstalada(ctx: Context): Long = runCatching {
    PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))
}.getOrDefault(Long.MAX_VALUE)

/** Versão que o painel mandou avisar, se for mais nova que a instalada. */
fun versaoParaAtualizar(ctx: Context): Long? {
    // aceita "38" ou "2.0.38"
    val nova = Estado.config["app_versao"]?.trim()?.substringAfterLast('.')?.toLongOrNull() ?: return null
    return nova.takeIf { it > versaoInstalada(ctx) }
}

/** Atualização obrigatória (padrão). O painel pode desligar em Configuração › "Atualização obrigatória". */
fun atualizacaoObrigatoria(): Boolean = Estado.config["app_obrigatoria"] != "false"

/** Liga a tela de atualização por vontade própria (aviso opcional ou "Atualizar o app" em Mais). */
var pedidoAtualizar by androidx.compose.runtime.mutableStateOf(false)

/** Mantém o nome antigo: a obrigatória é a mesma tela sem o "Agora não". */
@Composable
fun TelaAtualizacaoObrigatoria(versao: Long) = TelaAtualizacao(versao, obrigatoria = true) { }

/**
 * Tela de atualização: baixa o APK novo DENTRO do app (com barra de progresso) e abre o instalador do Android.
 * Obrigatória: não fecha com "voltar" (voltar sai do app) e confere de novo ao voltar para o app.
 */
@Composable
fun TelaAtualizacao(versao: Long, obrigatoria: Boolean, fechar: () -> Unit) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var verificando by remember { mutableStateOf(false) }
    val fase = com.motiscan.app.dados.Atualizador.fase
    val link = Estado.config["app_link"]?.takeIf { it.isNotBlank() } ?: LINK_APK
    androidx.activity.compose.BackHandler { if (obrigatoria) (ctx as? android.app.Activity)?.finish() else fechar() }
    val anim = androidx.compose.animation.core.rememberInfiniteTransition(label = "atualizar")
    val pulo by anim.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "pulo",
    )
    val baixar: () -> Unit = { escopo.launch { com.motiscan.app.dados.Atualizador.atualizar(ctx, link, versao) } }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A0F2C), Color(0xFF0B0509), Fundo))).toque { }) {
        Column(
            Modifier.fillMaxSize().barraStatus().barraNavegacao().padding(horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.size(150.dp).background(Brush.radialGradient(listOf(Rosa.copy(alpha = .38f), Color.Transparent)), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                MochiLogo(Modifier.size(104.dp).graphicsLayer { translationY = -14f * pulo }, piscando = true)
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0x33FF6FB5)).padding(horizontal = 12.dp, vertical = 4.dp)) {
                Text("Versão 2.0.$versao", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Rosa2)
            }
            Spacer(Modifier.height(12.dp))
            Text(if (obrigatoria) "Atualização obrigatória" else "Atualização disponível", fontSize = 23.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = Color.White)
            Spacer(Modifier.height(8.dp))
            Text(
                "A atualização é baixada aqui mesmo, sem sair do app. Sua conta, sua lista e os capítulos baixados continuam iguais.",
                fontSize = 14.sp, color = Color(0xFFD9CCD6), textAlign = TextAlign.Center, lineHeight = 20.sp,
            )
            Spacer(Modifier.height(26.dp))
            when (fase) {
                is com.motiscan.app.dados.Atualizador.Fase.Baixando -> {
                    // barra de progresso do download
                    val mb = { b: Long -> String.format(java.util.Locale("pt", "BR"), "%.1f", b / 1048576.0) }
                    Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x33FFFFFF))) {
                        Box(Modifier.fillMaxWidth(fase.fracao).height(12.dp).clip(RoundedCornerShape(6.dp)).background(GradienteHorizontal))
                    }
                    Text(
                        if (fase.total > 0) "Baixando… ${(fase.fracao * 100).toInt()}%  ·  ${mb(fase.feito)} de ${mb(fase.total)} MB" else "Baixando… ${mb(fase.feito)} MB",
                        Modifier.padding(top = 10.dp), fontSize = 13.sp, color = Color.White,
                    )
                }
                com.motiscan.app.dados.Atualizador.Fase.PedindoPermissao -> {
                    Text(
                        "Falta só um passo: na tela que abriu, ative \"Permitir desta fonte\" para a MotiScan e volte aqui. A instalação começa sozinha.",
                        fontSize = 13.5.sp, lineHeight = 19.sp, color = Color(0xFFFFD9A8), textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    BotaoGradiente("Abrir permissão", altura = 50.dp) { com.motiscan.app.dados.Atualizador.instalar(ctx) }
                }
                com.motiscan.app.dados.Atualizador.Fase.Pronto -> {
                    Text(
                        "Toque em \"Atualizar\" na janela do Android. Se aparecer o Play Protect, toque em \"Verificar app\" ou \"Instalar sem análise\".",
                        fontSize = 13.sp, lineHeight = 18.sp, color = MudoClaro, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    BotaoGradiente("Abrir instalador de novo", altura = 50.dp) { com.motiscan.app.dados.Atualizador.instalar(ctx) }
                }
                is com.motiscan.app.dados.Atualizador.Fase.Erro -> {
                    Text(fase.msg, fontSize = 13.sp, color = Color(0xFFFF8AA8), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    BotaoGradiente("Tentar de novo", altura = 50.dp, onClick = baixar)
                    Text(
                        "Baixar pelo navegador", Modifier.padding(top = 12.dp).toque { abrirExterno(ctx, link) }.padding(8.dp),
                        fontSize = 13.sp, color = MudoClaro,
                    )
                }
                else -> BotaoGradiente("Atualizar agora", altura = 50.dp, onClick = baixar)
            }
            if (obrigatoria) Text(
                if (verificando) "Verificando…" else "Já instalei — verificar de novo",
                Modifier.padding(top = 16.dp).toque {
                    if (verificando) return@toque
                    verificando = true
                    escopo.launch { runCatching { Estado.config = Repo.config() }; verificando = false }
                }.padding(8.dp),
                fontSize = 14.sp, color = MudoClaro,
            ) else Text("Agora não", Modifier.padding(top = 16.dp).toque(fechar).padding(8.dp), fontSize = 14.sp, color = MudoClaro)
        }
    }
}

@Composable
fun DialogoAtualizar(versao: Long, fechar: () -> Unit) {
    val ctx = LocalContext.current
    Dialog(onDismissRequest = fechar, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF23202A)).padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(84.dp).background(Brush.radialGradient(listOf(Rosa.copy(alpha = .35f), Color.Transparent)), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.SystemUpdate, null, Modifier.size(50.dp), tint = Rosa2) }
                Spacer(Modifier.height(10.dp))
                Text("Atualização disponível", fontSize = 21.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(
                    "A versão 2.0.$versao da MotiScan chegou. Baixe e instale por cima: sua conta, sua lista e os capítulos baixados continuam.",
                    fontSize = 14.sp, color = Color(0xFFD9CCD6), textAlign = TextAlign.Center, lineHeight = 19.sp,
                )
                Spacer(Modifier.height(22.dp))
                BotaoGradiente("Atualizar agora", altura = 47.dp) {
                    pedidoAtualizar = true
                    fechar()
                }
            }
            Text("Depois", Modifier.padding(top = 26.dp).toque(fechar), fontSize = 15.sp, color = Color.White)
        }
    }
}
