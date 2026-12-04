package com.motiscan.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.VolunteerActivism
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.imageLoader
import com.motiscan.app.dados.Downloads
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Prefs

@OptIn(coil.annotation.ExperimentalCoilApi::class)
@Composable
fun TelaMais(nav: NavController) {
    val ctx = LocalContext.current
    var alertas by remember { mutableStateOf(Prefs.alertas) }
    val permissao = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        alertas = ok; Prefs.alertas = ok
    }
    val s = Estado.sessao
    val nome = Estado.perfil?.nome ?: s?.email?.substringBefore('@') ?: ""
    Column(Modifier.fillMaxSize().background(Fundo).statusBarsPadding().verticalScroll(rememberScrollState())) {
        Text("Mais", Modifier.padding(start = 15.dp, top = 14.dp, bottom = 16.dp), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.padding(horizontal = 15.dp).padding(bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            if (s != null) BolinhaAvatar(nome.take(1).ifBlank { "?" }, 62.dp)
            else Box(Modifier.size(62.dp).clip(CircleShape).background(Gradiente), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Person, null, Modifier.size(32.dp), tint = Color.White)
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text(if (s != null) nome else "Visitante", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(if (s != null) s.email ?: "" else "Entre para salvar suas leituras", fontSize = 13.sp, color = Mudo)
            }
        }
        if (s == null) {
            Column(Modifier.padding(horizontal = 15.dp).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                BotaoGradiente("Entrar") { Estado.pedirLogin("entrar") }
                Box(
                    Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(8.dp)).background(CinzaBotao).toque { Estado.pedirLogin("criar") },
                    contentAlignment = Alignment.Center,
                ) { Text("Criar conta", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        HorizontalDivider(color = Linha)
        ItemMenu(Icons.Outlined.MenuBook, "Continuar lendo", Estado.leituras.size.toString()) { nav.navigate("minhas?aba=lendo") }
        ItemMenu(Icons.Outlined.Favorite, "Minha lista", Estado.favoritos.size.toString()) { nav.aba("minhas") }
        ItemMenu(Icons.Outlined.Download, "Downloads", Downloads.itens.size.toString()) { nav.navigate("minhas?aba=downloads") }
        ItemMenu(Icons.Outlined.Notifications, "Notificações de capítulos", chave = alertas) {
            val novo = !alertas
            if (novo && Build.VERSION.SDK_INT >= 33) permissao.launch(Manifest.permission.POST_NOTIFICATIONS)
            else { alertas = novo; Prefs.alertas = novo }
        }
        val redes = listOf(
            Triple("discord", "Discord", Icons.Outlined.Forum),
            Triple("instagram", "Instagram", Icons.Outlined.PhotoCamera),
            Triple("apoio", "Apoie a MotiScan", Icons.Outlined.VolunteerActivism),
        )
        redes.forEach { (k, n, ic) ->
            val link = Estado.config[k]
            if (!link.isNullOrBlank()) ItemMenu(ic, n, externo = true) { abrirExterno(ctx, link) }
        }
        versaoParaAtualizar(ctx)?.let { v ->
            ItemMenu(Icons.Outlined.SystemUpdate, "Atualizar o app (versão 2.0.$v)", externo = true) {
                abrirExterno(ctx, Estado.config["app_link"]?.takeIf { it.isNotBlank() } ?: LINK_APK)
            }
        }
        ItemMenu(Icons.Outlined.CleaningServices, "Limpar imagens guardadas") {
            ctx.imageLoader.memoryCache?.clear()
            ctx.imageLoader.diskCache?.clear()
            Estado.avisar("Pronto! Imagens temporárias apagadas.")
        }
        if (s != null) ItemMenu(Icons.Outlined.Logout, "Sair da conta") { Estado.sair(); Estado.avisar("Você saiu da conta") }
        Text(
            "MotiScan · versão ${ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName}",
            Modifier.fillMaxWidth().padding(24.dp), fontSize = 12.sp, color = Color(0xFF5C4F59), textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ItemMenu(icone: ImageVector, texto: String, contagem: String? = null, chave: Boolean? = null, externo: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().toque(onClick).padding(horizontal = 15.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icone, null, Modifier.size(22.dp), tint = Rosa2)
        Spacer(Modifier.width(14.dp))
        Text(texto, Modifier.weight(1f), fontSize = 15.sp)
        if (contagem != null) Text(contagem, fontSize = 13.sp, color = Mudo)
        when {
            chave != null -> Box(Modifier.width(44.dp).height(25.dp).clip(RoundedCornerShape(13.dp)).background(if (chave) Rosa else Color(0xFF3A2D38))) {
                Box(Modifier.padding(3.dp).size(19.dp).align(if (chave) Alignment.CenterEnd else Alignment.CenterStart).background(Color.White, CircleShape))
            }
            externo -> Icon(Icons.Outlined.OpenInNew, null, Modifier.size(18.dp), tint = Mudo)
            else -> Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = Mudo)
        }
    }
    HorizontalDivider(color = Color(0xFF160F15))
}
