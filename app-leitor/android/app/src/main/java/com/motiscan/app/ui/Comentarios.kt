package com.motiscan.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.motiscan.app.dados.Api
import com.motiscan.app.dados.Capitulo
import com.motiscan.app.dados.Comentario
import com.motiscan.app.dados.ComentariosRepo
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.MedalhaMini
import com.motiscan.app.dados.Reacoes
import com.motiscan.app.dados.atras
import com.motiscan.app.dados.msgErro
import com.motiscan.app.dados.num
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private val CORES_AVATAR = listOf(
    listOf(Color(0xFFFF9AD5), Color(0xFFC08CFF)), listOf(Color(0xFF9FD6FF), Color(0xFFA98BFF)),
    listOf(Color(0xFFFFC49A), Color(0xFFFF8FB8)), listOf(Color(0xFF8FF0CF), Color(0xFF5FB8FF)),
    listOf(Color(0xFFFFD36B), Color(0xFFFF9A7A)), listOf(Color(0xFFD8B4FF), Color(0xFFFF9AD5)),
)
private const val LIMITE = 350
private val CartaoEscuro = Color(0xFF111013)
private val BordaEscura = Color(0xFF2A272E)
private val Dourado = Color(0xFFFFC94D)

// ============================ REAÇÕES ============================

private val TIPOS_REACAO = listOf("curti" to "👍", "amei" to "💖", "fogo" to "🔥", "nao" to "👎")

/** "Reações": 👍 💖 🔥 👎 com a contagem; uma por pessoa (tocar de novo tira). */
@Composable
fun ReacoesCapitulo(capId: Long) {
    val escopo = rememberCoroutineScope()
    var r by remember(capId) { mutableStateOf<Reacoes?>(null) }
    LaunchedEffect(capId) { r = runCatching { ComentariosRepo.reacoes(capId) }.getOrNull() ?: Reacoes() }
    val atual = r ?: Reacoes()
    Column(Modifier.fillMaxWidth().padding(top = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Reações", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("${atual.total} total", fontSize = 12.5.sp, color = Mudo)
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TIPOS_REACAO.forEach { (tipo, emoji) ->
                val minha = atual.minha == tipo
                val borda by animateColorAsState(if (minha) Rosa else BordaEscura, label = "reacao")
                Column(
                    Modifier.weight(1f).height(68.dp).clip(RoundedCornerShape(16.dp)).background(if (minha) Color(0xFF2A1426) else CartaoEscuro)
                        .border(1.dp, borda, RoundedCornerShape(16.dp))
                        .apertar(0.9f) {
                            if (!Estado.logado) { Estado.pedirLogin("entrar", "Entre para reagir."); return@apertar }
                            val novo = if (minha) null else tipo
                            // muda na hora e confirma com o banco
                            var otimista = atual
                            atual.minha?.let { otimista = somar(otimista, it, -1) }
                            if (novo != null) otimista = somar(otimista, novo, 1)
                            r = otimista.copy(minha = novo)
                            escopo.launch {
                                runCatching { ComentariosRepo.reagir(capId, novo); r = ComentariosRepo.reacoes(capId) }
                                    .onFailure { Estado.avisar(msgErro(it)) }
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Text(emoji, fontSize = 22.sp)
                    Text("${atual.de(tipo)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (minha) Rosa2 else Color.White)
                }
            }
        }
    }
}

// ============================ COMENTÁRIOS ============================

private fun somar(r: Reacoes, tipo: String, d: Int): Reacoes = when (tipo) {
    "curti" -> r.copy(curti = r.curti + d); "amei" -> r.copy(amei = r.amei + d)
    "fogo" -> r.copy(fogo = r.fogo + d); else -> r.copy(nao = r.nao + d)
}

private val ORDENS = listOf("recentes" to "Mais recentes", "principais" to "Principais", "antigos" to "Mais antigos", "respondidos" to "Mais respondidos")

/** Reduz a foto escolhida (lado maior até 1080px) e devolve em JPEG. */
private suspend fun prepararFoto(ctx: android.content.Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    val opcoes = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opcoes) }
    var amostra = 1
    while (maxOf(opcoes.outWidth, opcoes.outHeight) / (amostra * 2) >= 1080) amostra *= 2
    val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = amostra }) }
        ?: throw IllegalStateException("Não consegui abrir essa imagem")
    val maior = maxOf(bmp.width, bmp.height)
    val final = if (maior > 1080) Bitmap.createScaledBitmap(bmp, bmp.width * 1080 / maior, bmp.height * 1080 / maior, true) else bmp
    ByteArrayOutputStream().use { saida -> final.compress(Bitmap.CompressFormat.JPEG, 82, saida); saida.toByteArray() }
}

/** Comentários no fim do capítulo, no modelo pedido: caixa com Agradecer/anexo/Super chat/spoiler, ordem, nível e medalhas. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SecaoComentarios(c: Capitulo) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val lista = remember(c.id) { mutableStateListOf<Comentario>() }
    var total by remember(c.id) { mutableStateOf(0L) }
    var carregando by remember(c.id) { mutableStateOf(true) }
    var temMais by remember(c.id) { mutableStateOf(false) }
    var indisponivel by remember(c.id) { mutableStateOf(false) }
    var ordem by remember(c.id) { mutableStateOf("recentes") }
    var texto by remember(c.id) { mutableStateOf("") }
    var foto by remember(c.id) { mutableStateOf<Uri?>(null) }
    var spoiler by remember(c.id) { mutableStateOf(false) }
    var superChat by remember(c.id) { mutableStateOf(false) }
    var respondendo by remember(c.id) { mutableStateOf<Comentario?>(null) }
    var enviando by remember { mutableStateOf(false) }
    var verImagem by remember { mutableStateOf<String?>(null) }
    val precoSuper = Estado.config["superchat_preco"]?.toIntOrNull() ?: 50
    val trazerParaVista = remember { BringIntoViewRequester() }
    var focado by remember { mutableStateOf(false) }
    val tecladoAberto = WindowInsets.isImeVisible
    val foco = LocalFocusManager.current
    LaunchedEffect(focado, tecladoAberto) { if (focado) { delay(if (tecladoAberto) 120 else 350); runCatching { trazerParaVista.bringIntoView() } } }
    LaunchedEffect(tecladoAberto) { if (!tecladoAberto && focado) foco.clearFocus() }
    val escolherFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) foto = uri }

    suspend fun recarregar() {
        runCatching {
            val l = ComentariosRepo.listar(c.id, ordem)
            lista.clear(); lista.addAll(l); temMais = l.size >= ComentariosRepo.POR_VEZ
            total = runCatching { ComentariosRepo.contar(c.id) }.getOrDefault(l.size.toLong())
        }.onFailure { if (lista.isEmpty()) indisponivel = true }
        carregando = false
    }
    LaunchedEffect(c.id, ordem) { carregando = lista.isEmpty(); recarregar() }
    if (indisponivel) return

    val meuId = Estado.sessao?.user_id ?: Api.sessao?.user_id
    val ehAdmin = Estado.perfil?.cargo == "admin" || Estado.perfil?.cargo == "moderador"

    fun enviar(rapido: String? = null) {
        val corpo = rapido ?: texto
        if (enviando || (corpo.isBlank() && foto == null)) return
        enviando = true
        escopo.launch {
            runCatching {
                val img = foto?.let { ComentariosRepo.enviarImagem(prepararFoto(ctx, it)) }
                if (superChat && rapido == null) {
                    ComentariosRepo.enviarSuper(c.id, corpo, img, spoiler)
                    Estado.atualizarGemas()
                } else ComentariosRepo.enviar(c.id, corpo, img, spoiler, respondendo?.id)
            }.onSuccess {
                val pai = respondendo
                texto = ""; foto = null; spoiler = false; superChat = false; respondendo = null; foco.clearFocus()
                Estado.avisar(if (pai != null) "Resposta enviada 🌸" else "Comentário enviado 🌸")
                recarregar()
            }.onFailure { Estado.avisar(msgErro(it)) }
            enviando = false
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 34.dp)) {
        // título
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(24.dp), tint = Rosa)
            Text("  Comentários", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Text("$total comentário(s)", Modifier.fillMaxWidth().padding(top = 4.dp), fontSize = 13.sp, color = Mudo, textAlign = TextAlign.Center)

        // caixa de escrever (borda tracejada como no modelo)
        if (Estado.logado) {
            val corBorda = if (focado) Rosa else Color(0xFF3A3540)
            Column(
                Modifier.padding(top = 18.dp).fillMaxWidth().bringIntoViewRequester(trazerParaVista).clip(RoundedCornerShape(16.dp)).background(Color(0xFF0B0A0D))
                    .drawBehind {
                        drawRoundRect(
                            corBorda, cornerRadius = CornerRadius(16.dp.toPx()),
                            style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                        )
                    }.padding(14.dp),
            ) {
                respondendo?.let { r ->
                    Row(
                        Modifier.padding(bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C1520)).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Respondendo a ${r.autor_nome ?: "Leitor"}", Modifier.weight(1f), fontSize = 12.5.sp, color = Rosa2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(Modifier.size(30.dp).toque { respondendo = null }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Close, "Cancelar", Modifier.size(16.dp), tint = Mudo)
                        }
                    }
                }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(12.dp)).background(CartaoEscuro)
                        .border(1.dp, BordaEscura, RoundedCornerShape(12.dp)).padding(12.dp),
                ) {
                    if (texto.isEmpty()) Text(
                        if (foto != null) "Escreva algo… (opcional com imagem)" else "Escreva seu comentário… (opcional se anexar imagem)",
                        color = Color(0xFF6E6A73), fontSize = 14.sp,
                    )
                    BasicTextField(
                        value = texto, onValueChange = { if (it.length <= LIMITE) texto = it },
                        textStyle = TextStyle(color = Texto, fontSize = 14.sp, fontFamily = Poppins),
                        cursorBrush = SolidColor(Rosa), maxLines = 8,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().onFocusChanged { focado = it.isFocused },
                    )
                }
                // foto anexada
                foto?.let { u ->
                    Box(Modifier.padding(top = 10.dp)) {
                        Imagem(u, Modifier.size(90.dp).clip(RoundedCornerShape(10.dp)))
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp).clip(CircleShape).background(Color(0xCC000000)).toque { foto = null },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Outlined.Close, "Tirar imagem", Modifier.size(14.dp), tint = Color.White) }
                    }
                }
                // ferramentas
                FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ferramenta(fundo = Color(0xFF0E2A1E), borda = Color(0xFF1F5A3D), onClick = { enviar("Obrigada pela tradução! 💖") }) {
                        Text("Agradecer", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFF7CF0AC))
                    }
                    Ferramenta(ativo = foto != null, onClick = { escolherFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Outlined.AttachFile, "Anexar imagem", Modifier.size(19.dp), tint = if (foto != null) Rosa else Color.White)
                    }
                    Ferramenta(ativo = superChat, onClick = { superChat = !superChat; if (superChat) respondendo = null }) {
                        Gema(15.dp)
                        Text(" Super chat", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (superChat) Dourado else Color.White)
                    }
                    Ferramenta(ativo = spoiler, onClick = { spoiler = !spoiler }) {
                        Icon(Icons.Outlined.VisibilityOff, "Spoiler", Modifier.size(18.dp), tint = if (spoiler) Rosa else Color.White)
                        if (spoiler) Text(" Spoiler", fontSize = 12.5.sp, color = Rosa)
                    }
                }
                if (superChat) Text(
                    "Seu comentário fica em destaque por $precoSuper gemas (você tem ${milhar(Estado.gemas)}).",
                    Modifier.padding(top = 8.dp), fontSize = 11.5.sp, color = Dourado,
                )
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${texto.length}/$LIMITE", Modifier.weight(1f), fontSize = 12.sp, color = if (texto.length > LIMITE - 30) Rosa else Mudo)
                    val pode = (texto.isNotBlank() || foto != null) && !enviando
                    Row(
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    !pode -> SolidColor(Color(0xFF3A2A33))
                                    superChat -> Brush.horizontalGradient(listOf(Color(0xFFFFB13D), Color(0xFFFF5C9A)))
                                    else -> Gradiente
                                },
                            )
                            .apertar(0.95f) { if (pode) enviar() }.padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            when { enviando -> "Enviando…"; superChat -> "Enviar · $precoSuper"; respondendo != null -> "Responder"; else -> "Comentar" },
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (pode) Color.White else Color(0x99FFFFFF),
                        )
                        if (superChat && !enviando) { Spacer(Modifier.width(4.dp)); Gema(14.dp) }
                    }
                }
            }
        } else {
            Box(
                Modifier.padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CartaoEscuro)
                    .border(1.dp, BordaEscura, RoundedCornerShape(16.dp)).toque { Estado.pedirLogin("entrar", "Entre para comentar.") }.padding(18.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Entre na sua conta para comentar ✿", fontSize = 14.sp, color = Rosa2, fontWeight = FontWeight.SemiBold) }
        }

        // ordenar
        Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Ordenar:", fontSize = 13.sp, color = Mudo)
        }
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ORDENS.forEach { (k, n) ->
                val sel = ordem == k
                Text(
                    n,
                    Modifier.clip(RoundedCornerShape(50)).background(if (sel) Color(0xFF2E1626) else CartaoEscuro)
                        .border(1.dp, if (sel) Rosa else BordaEscura, RoundedCornerShape(50)).toque { ordem = k }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    fontSize = 13.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, color = if (sel) Rosa2 else Color(0xFFCFCBD3),
                )
            }
        }

        // lista
        when {
            carregando -> repeat(3) { Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(70.dp).clip(RoundedCornerShape(14.dp)).brilho()) }
            lista.isEmpty() -> Text("Ninguém comentou ainda. Seja a primeira pessoa! 🌸", Modifier.padding(top = 20.dp).fillMaxWidth(), fontSize = 13.sp, color = Mudo, textAlign = TextAlign.Center)
            else -> Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lista.forEachIndexed { i, k ->
                    BlocoComentario(
                        k, capId = c.id, meuId = meuId, ehAdmin = ehAdmin,
                        aoResponder = { respondendo = it; superChat = false; escopo.launch { delay(80); runCatching { trazerParaVista.bringIntoView() } } },
                        aoVerImagem = { verImagem = it },
                        aoMudar = { novo -> if (novo == null) { lista.removeAt(i); total = (total - 1).coerceAtLeast(0) } else lista[i] = novo },
                    )
                }
                if (temMais) Text(
                    "Ver mais comentários",
                    Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CartaoEscuro).border(1.dp, BordaEscura, RoundedCornerShape(12.dp)).toque {
                        escopo.launch {
                            runCatching { ComentariosRepo.listar(c.id, ordem, lista.size) }.onSuccess { l ->
                                lista.addAll(l.filter { n -> lista.none { it.id == n.id } }); temMais = l.size >= ComentariosRepo.POR_VEZ
                            }
                        }
                    }.padding(13.dp),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Rosa2, textAlign = TextAlign.Center,
                )
            }
        }
    }
    verImagem?.let { url ->
        Dialog(onDismissRequest = { verImagem = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color(0xF2000000)).toque { verImagem = null }, contentAlignment = Alignment.Center) {
                Imagem(url, Modifier.fillMaxWidth(), escala = ContentScale.Fit)
            }
        }
    }
}

@Composable
private fun Ferramenta(ativo: Boolean = false, fundo: Color? = null, borda: Color? = null, onClick: () -> Unit, conteudo: @Composable () -> Unit) {
    Row(
        Modifier.height(40.dp).clip(RoundedCornerShape(10.dp)).background(fundo ?: if (ativo) Color(0xFF2A1426) else CartaoEscuro)
            .border(1.dp, borda ?: if (ativo) Rosa else BordaEscura, RoundedCornerShape(10.dp)).apertar(0.93f, onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { conteudo() }
}

/** Comentário + respostas (abre "Ver N respostas"). */
@Composable
private fun BlocoComentario(
    k: Comentario, capId: Long, meuId: String?, ehAdmin: Boolean,
    aoResponder: (Comentario) -> Unit, aoVerImagem: (String) -> Unit, aoMudar: (Comentario?) -> Unit,
) {
    var abertas by remember(k.id) { mutableStateOf(false) }
    val respostas = remember(k.id) { mutableStateListOf<Comentario>() }
    LaunchedEffect(abertas, k.respostas) {
        if (abertas) runCatching { ComentariosRepo.listar(capId, "antigos", 0, pai = k.id) }.onSuccess { respostas.clear(); respostas.addAll(it) }
    }
    Column {
        ItemComentario(k, podeApagar = k.user_id == meuId || ehAdmin, aoResponder = { aoResponder(k) }, aoVerImagem = aoVerImagem, aoMudar = aoMudar)
        if (k.respostas > 0) Text(
            if (abertas) "Esconder respostas" else "Ver ${k.respostas} resposta${if (k.respostas > 1) "s" else ""}",
            Modifier.padding(start = 56.dp, top = 2.dp, bottom = 4.dp).toque { abertas = !abertas }.padding(vertical = 4.dp),
            fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Rosa2,
        )
        if (abertas) Column(Modifier.padding(start = 46.dp)) {
            respostas.forEachIndexed { i, r ->
                ItemComentario(
                    r, podeApagar = r.user_id == meuId || ehAdmin, pequeno = true, aoResponder = { aoResponder(k) }, aoVerImagem = aoVerImagem,
                    aoMudar = { novo -> if (novo == null) respostas.removeAt(i) else respostas[i] = novo },
                )
            }
        }
    }
}

@Composable
private fun SeloNivel(nivel: Int) {
    val alto = nivel >= 10
    Row(
        Modifier.clip(RoundedCornerShape(7.dp)).background(if (alto) Color(0xFF2A2210) else Color(0xFF1E1934))
            .border(1.dp, if (alto) Color(0xFF6E5A1E) else Color(0xFF4A3F8A), RoundedCornerShape(7.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (alto) "☆" else "🔥", fontSize = if (alto) 12.sp else 10.sp, color = if (alto) Dourado else Color(0xFFB9A8FF))
        Text(" Nv. $nivel", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = if (alto) Dourado else Color(0xFFC7BDFF))
    }
}

@Composable
private fun MedalhaPequena(m: MedalhaMini) {
    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
        if (!m.img.isNullOrBlank()) Imagem(m.img, Modifier.size(22.dp), escala = ContentScale.Fit)
        else Text(m.emoji ?: "🏅", fontSize = 14.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemComentario(
    k: Comentario, podeApagar: Boolean, pequeno: Boolean = false,
    aoResponder: () -> Unit, aoVerImagem: (String) -> Unit, aoMudar: (Comentario?) -> Unit,
) {
    val escopo = rememberCoroutineScope()
    var confirmar by remember(k.id) { mutableStateOf(false) }
    var mostrarSpoiler by remember(k.id) { mutableStateOf(false) }
    val nome = k.autor_nome?.takeIf { it.isNotBlank() } ?: "Leitor"
    val cores = CORES_AVATAR[(k.user_id.hashCode() and 0x7fffffff) % CORES_AVATAR.size]
    val tamAvatar = if (pequeno) 34.dp else 46.dp
    // super chat: cartão com brilho laranja/rosa pulsando
    val brilho = if (k.destaque) rememberInfiniteTransition(label = "super").animateFloat(0.35f, 0.85f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "b").value else 0f
    val modCartao = if (k.destaque) Modifier.clip(RoundedCornerShape(16.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF1E1208), Color(0xFF120C14), Color(0xFF0E0B10))))
        .border(1.5.dp, Color(0xFFFF8A3D).copy(alpha = brilho), RoundedCornerShape(16.dp)).padding(12.dp)
    else Modifier.padding(vertical = 6.dp)

    // escondido pela comunidade (muitos 👎): mostra só um aviso; tocar abre
    var abrirRecolhido by remember(k.id) { mutableStateOf(false) }
    if (k.recolhido && !abrirRecolhido) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF121115))
                .toque { abrirRecolhido = true }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("🙈", fontSize = 14.sp)
            Text("  Comentário escondido pela comunidade", Modifier.weight(1f), fontSize = 12.5.sp, color = Mudo)
            Text("Ver", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Rosa2)
        }
        return
    }
    Row(Modifier.fillMaxWidth().then(modCartao)) {
        Box(Modifier.size(tamAvatar).clip(CircleShape).background(Brush.linearGradient(cores)), contentAlignment = Alignment.Center) {
            if (!k.autor_avatar.isNullOrBlank()) Imagem(k.autor_avatar, Modifier.size(tamAvatar))
            else Text(nome.first().uppercase(), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3B0F33))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            // nome · nível · medalhas · quando
            Row(verticalAlignment = Alignment.Top) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        nome, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (k.destaque) Color(0xFFFFB067) else Color.White, modifier = Modifier.widthIn(max = 150.dp).align(Alignment.CenterVertically),
                    )
                    Box(Modifier.align(Alignment.CenterVertically)) { SeloNivel(k.nivel) }
                    if (k.autor_equipe) Text(
                        "Equipe", Modifier.align(Alignment.CenterVertically).clip(RoundedCornerShape(50)).background(Gradiente).padding(horizontal = 7.dp, vertical = 1.dp),
                        fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    )
                    k.medalhas.forEach { m -> Box(Modifier.align(Alignment.CenterVertically)) { MedalhaPequena(m) } }
                }
                Text(atras(k.created_at), Modifier.padding(start = 6.dp, top = 2.dp), fontSize = 11.5.sp, color = Mudo, maxLines = 1)
            }
            if (k.destaque) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Gema(12.dp); Text(" Super chat · ${k.super_gemas} gemas", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Dourado)
            }
            // texto e imagem (spoiler fica borrado até tocar)
            val esconder = k.spoiler && !mostrarSpoiler
            Box(Modifier.padding(top = 5.dp)) {
                Column(Modifier.then(if (esconder) Modifier.blur(14.dp) else Modifier)) {
                    if (k.texto.isNotBlank()) Text(
                        k.texto,
                        Modifier.then(
                            if (k.imagem_url != null) Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF16141A)).padding(12.dp) else Modifier,
                        ),
                        fontSize = 14.5.sp, lineHeight = 21.sp, color = Color(0xFFEDE6EB),
                    )
                    k.imagem_url?.let { img ->
                        Imagem(
                            img,
                            Modifier.padding(top = 8.dp).widthIn(max = 230.dp).heightIn(max = 280.dp).clip(RoundedCornerShape(12.dp))
                                .border(1.dp, BordaEscura, RoundedCornerShape(12.dp)).toque { if (!esconder) aoVerImagem(img) },
                            escala = ContentScale.Fit,
                        )
                    }
                }
                if (esconder) Box(
                    Modifier.matchParentSize().clip(RoundedCornerShape(10.dp)).background(Color(0x99000000)).toque { mostrarSpoiler = true },
                    contentAlignment = Alignment.Center,
                ) { Text("⚠️ Spoiler — toque para ver", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(10.dp)) }
            }
            // 👍 👎 Responder Apagar — em fileira que quebra linha inteira (antes "Apagar" virava uma letra por linha nas respostas)
            FlowRow(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.Center) {
                fun votar(v: Int) {
                    if (!Estado.logado) { Estado.pedirLogin("entrar", "Entre para votar."); return }
                    val novoVoto = if (k.meu_voto == v) 0 else v
                    val c2 = k.copy(
                        meu_voto = novoVoto,
                        curtidas = k.curtidas - (if (k.meu_voto == 1) 1 else 0) + (if (novoVoto == 1) 1 else 0),
                        descurtidas = k.descurtidas - (if (k.meu_voto == -1) 1 else 0) + (if (novoVoto == -1) 1 else 0),
                    )
                    aoMudar(c2)
                    escopo.launch { runCatching { ComentariosRepo.votar(k.id, novoVoto) }.onFailure { aoMudar(k); Estado.avisar(msgErro(it)) } }
                }
                Acao(if (k.meu_voto == 1) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "${k.curtidas}", k.meu_voto == 1) { votar(1) }
                Acao(if (k.meu_voto == -1) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "${k.descurtidas}", k.meu_voto == -1) { votar(-1) }
                Acao(Icons.Outlined.ChatBubbleOutline, "Responder", false) {
                    if (!Estado.logado) Estado.pedirLogin("entrar", "Entre para responder.") else aoResponder()
                }
                if (podeApagar) Text(
                    if (confirmar) "Apagar?" else "Apagar",
                    Modifier.align(Alignment.CenterVertically).toque {
                        if (!confirmar) { confirmar = true; return@toque }
                        escopo.launch { runCatching { ComentariosRepo.apagar(k.id) }.onSuccess { aoMudar(null) }.onFailure { Estado.avisar(msgErro(it)) } }
                    }.padding(6.dp),
                    fontSize = 12.sp, color = if (confirmar) Color(0xFFFF6F8F) else Color(0xFF6E6A73), maxLines = 1, softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun Acao(icone: androidx.compose.ui.graphics.vector.ImageVector, texto: String, ativo: Boolean, onClick: () -> Unit) {
    Row(Modifier.padding(end = 12.dp).apertar(0.88f, onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icone, null, Modifier.size(18.dp), tint = if (ativo) Rosa else Color(0xFFB0ACB5))
        Text(" $texto", fontSize = 13.sp, color = if (ativo) Rosa2 else Color(0xFFB0ACB5), maxLines = 1, softWrap = false)
    }
}
