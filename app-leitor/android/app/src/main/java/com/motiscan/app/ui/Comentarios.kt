package com.motiscan.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.motiscan.app.dados.Api
import com.motiscan.app.dados.Capitulo
import com.motiscan.app.dados.Comentario
import com.motiscan.app.dados.ComentariosRepo
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.atras
import com.motiscan.app.dados.msgErro
import com.motiscan.app.dados.num
import kotlinx.coroutines.launch

private val CORES_AVATAR = listOf(
    listOf(Color(0xFFFF9AD5), Color(0xFFC08CFF)), listOf(Color(0xFF9FD6FF), Color(0xFFA98BFF)),
    listOf(Color(0xFFFFC49A), Color(0xFFFF8FB8)), listOf(Color(0xFF8FF0CF), Color(0xFF5FB8FF)),
    listOf(Color(0xFFFFD36B), Color(0xFFFF9A7A)), listOf(Color(0xFFD8B4FF), Color(0xFFFF9AD5)),
)

/** Comentários no fim do capítulo: escrever, ler (20 por vez) e apagar os próprios. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SecaoComentarios(c: Capitulo) {
    val escopo = rememberCoroutineScope()
    val lista = remember(c.id) { mutableStateListOf<Comentario>() }
    var total by remember(c.id) { mutableStateOf(0L) }
    var carregando by remember(c.id) { mutableStateOf(true) }
    var temMais by remember(c.id) { mutableStateOf(false) }
    // se o banco ainda não tiver comentários (ou estiver fora do ar), a seção some sem atrapalhar a leitura
    var indisponivel by remember(c.id) { mutableStateOf(false) }
    var texto by remember(c.id) { mutableStateOf("") }
    var enviando by remember { mutableStateOf(false) }
    // ao tocar para escrever, a caixa sobe e fica visível acima do teclado
    val trazerParaVista = remember { BringIntoViewRequester() }
    var focado by remember { mutableStateOf(false) }
    val tecladoAberto = WindowInsets.isImeVisible
    val foco = LocalFocusManager.current
    LaunchedEffect(focado, tecladoAberto) {
        if (focado) { delay(if (tecladoAberto) 120 else 350); runCatching { trazerParaVista.bringIntoView() } }
    }
    LaunchedEffect(tecladoAberto) { if (!tecladoAberto && focado) foco.clearFocus() }

    LaunchedEffect(c.id) {
        runCatching {
            val l = ComentariosRepo.listar(c.id)
            lista.clear(); lista.addAll(l); temMais = l.size >= ComentariosRepo.POR_VEZ
            total = runCatching { ComentariosRepo.contar(c.id) }.getOrDefault(l.size.toLong())
        }.onFailure { indisponivel = true }
        carregando = false
    }
    if (indisponivel) return

    val meuId = Estado.sessao?.user_id ?: Api.sessao?.user_id
    val ehAdmin = Estado.perfil?.cargo == "admin"

    Column(Modifier.fillMaxWidth().padding(top = 30.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("💬 Comentários", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            if (total > 0) Text(
                "$total", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50)).background(Color(0x33FF6FB5)).padding(horizontal = 9.dp, vertical = 2.dp),
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Rosa2,
            )
        }
        Spacer(Modifier.padding(top = 12.dp))

        // escrever
        if (Estado.logado) {
            Column(
                Modifier.fillMaxWidth().bringIntoViewRequester(trazerParaVista).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1520))
                    .border(1.dp, if (focado) Rosa else Color(0xFF3A2D38), RoundedCornerShape(14.dp)).padding(12.dp),
            ) {
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                    if (texto.isEmpty()) Text("O que achou do capítulo ${num(c.numero)}? ✿", color = Mudo, fontSize = 14.sp)
                    BasicTextField(
                        value = texto, onValueChange = { if (it.length <= 800) texto = it },
                        textStyle = TextStyle(color = Texto, fontSize = 14.sp, fontFamily = Poppins),
                        cursorBrush = SolidColor(Rosa), maxLines = 6,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().onFocusChanged { focado = it.isFocused },
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (texto.length > 600) "${texto.length}/800" else "Seja gentil 🌸 sem spoilers grandes!", Modifier.weight(1f), fontSize = 11.sp, color = Mudo)
                    val pode = texto.isNotBlank() && !enviando
                    Text(
                        if (enviando) "Enviando…" else "Comentar",
                        Modifier.clip(RoundedCornerShape(50)).background(if (pode) Gradiente else SolidColor(Color(0xFF3A3540)))
                            .toque {
                                if (!pode) return@toque
                                enviando = true
                                escopo.launch {
                                    runCatching { ComentariosRepo.enviar(c.id, texto) }
                                        .onSuccess { novo -> lista.add(0, novo); total++; texto = ""; foco.clearFocus() }
                                        .onFailure { Estado.avisar(msgErro(it)) }
                                    enviando = false
                                }
                            }.padding(horizontal = 16.dp, vertical = 8.dp),
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                    )
                }
            }
        } else {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1520))
                    .border(1.dp, Color(0xFF3A2D38), RoundedCornerShape(14.dp)).toque { Estado.pedirLogin("entrar", "Entre para comentar.") }
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Entre na sua conta para comentar ✿", fontSize = 14.sp, color = Rosa2, fontWeight = FontWeight.SemiBold) }
        }

        // lista
        when {
            carregando -> Text("Carregando comentários…", Modifier.padding(top = 18.dp), fontSize = 13.sp, color = Mudo)
            lista.isEmpty() -> Text("Ninguém comentou ainda. Seja a primeira pessoa! 🌸", Modifier.padding(top = 18.dp), fontSize = 13.sp, color = Mudo)
            else -> Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                lista.forEach { k ->
                    ItemComentario(k, podeApagar = k.user_id == meuId || ehAdmin) {
                        escopo.launch {
                            runCatching { ComentariosRepo.apagar(k.id) }
                                .onSuccess { lista.remove(k); total = (total - 1).coerceAtLeast(0) }
                                .onFailure { Estado.avisar(msgErro(it)) }
                        }
                    }
                }
                if (temMais) Text(
                    "Ver mais comentários",
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C1520)).toque {
                        escopo.launch {
                            runCatching { ComentariosRepo.listar(c.id, lista.size) }.onSuccess { l ->
                                lista.addAll(l.filter { n -> lista.none { it.id == n.id } }); temMais = l.size >= ComentariosRepo.POR_VEZ
                            }
                        }
                    }.padding(12.dp),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Rosa2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ItemComentario(k: Comentario, podeApagar: Boolean, aoApagar: () -> Unit) {
    var confirmar by remember(k.id) { mutableStateOf(false) }
    val nome = k.autor_nome?.takeIf { it.isNotBlank() } ?: "Leitor"
    val cores = CORES_AVATAR[(k.user_id.hashCode() and 0x7fffffff) % CORES_AVATAR.size]
    Row {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Brush.linearGradient(cores)), contentAlignment = Alignment.Center) {
            if (!k.autor_avatar.isNullOrBlank()) Imagem(k.autor_avatar, androidx.compose.ui.Modifier.size(36.dp))
            else Text(nome.first().uppercase(), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3B0F33))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(nome, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                if (k.autor_equipe) Text(
                    "Equipe", Modifier.padding(start = 6.dp).clip(RoundedCornerShape(50)).background(Gradiente).padding(horizontal = 7.dp, vertical = 1.dp),
                    fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                )
                Text("  ·  ${atras(k.created_at)}", fontSize = 11.sp, color = Mudo, maxLines = 1)
            }
            Text(k.texto, Modifier.padding(top = 3.dp), fontSize = 14.sp, lineHeight = 20.sp, color = Color(0xFFE9DFE6))
            if (podeApagar) Text(
                if (confirmar) "Toque de novo para apagar" else "Apagar",
                Modifier.padding(top = 4.dp).toque { if (confirmar) aoApagar() else confirmar = true },
                fontSize = 11.sp, color = if (confirmar) Color(0xFFFF6F8F) else Mudo,
            )
        }
    }
}
