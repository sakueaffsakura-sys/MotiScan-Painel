package com.motiscan.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SentimentVerySatisfied
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.motiscan.app.dados.Capitulo
import com.motiscan.app.dados.Estado
import com.motiscan.app.dados.Pacote
import com.motiscan.app.dados.Repo
import com.motiscan.app.dados.msgErro
import com.motiscan.app.dados.num
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

private val FundoFolha = Color(0xFF1F2027)
private val CartaoFolha = Color(0xFF2B2C35)
private val PrecoVermelho = Color(0xFFFF3D5A)

fun milhar(n: Int): String = NumberFormat.getIntegerInstance(Locale("pt", "BR")).format(n)

/** Gema roxa/rosa desenhada (como a do modelo). */
@Composable
fun Gema(tamanho: Dp = 14.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(tamanho)) {
        val w = size.width; val h = size.height
        val topo = h * 0.22f; val meio = h * 0.42f
        // coroa da gema
        val coroa = Path().apply {
            moveTo(w * 0.22f, topo); lineTo(w * 0.78f, topo); lineTo(w, meio); lineTo(0f, meio); close()
        }
        drawPath(coroa, Brush.linearGradient(listOf(Color(0xFFFFB3F0), Color(0xFFD47CFF)), Offset(0f, topo), Offset(w, meio)))
        // corpo
        val corpo = Path().apply { moveTo(0f, meio); lineTo(w, meio); lineTo(w / 2, h * 0.95f); close() }
        drawPath(corpo, Brush.linearGradient(listOf(Color(0xFFB65CFF), Color(0xFF5B3BEA)), Offset(0f, meio), Offset(w, h)))
        // brilho
        val brilho = Path().apply { moveTo(w * 0.3f, meio); lineTo(w * 0.5f, meio); lineTo(w / 2, h * 0.9f); close() }
        drawPath(brilho, Color(0x55FFFFFF))
    }
}

/**
 * Folha de desbloqueio (igual ao modelo): "Minhas gemas", capítulo avulso, desbloquear o resto e pacotes.
 * cap = null mostra só o saldo e os pacotes (vindo do menu Mais).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaGemas(cap: Capitulo?, todos: List<Capitulo>, capa: String?, fechar: () -> Unit, aoLiberar: (Capitulo) -> Unit) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var pacotes by remember { mutableStateOf<List<Pacote>?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        pacotes = runCatching { Repo.pacotes() }.getOrDefault(emptyList())
        Estado.atualizarGemas()
    }
    val resto = if (cap == null) emptyList() else todos.filter { it.numero >= cap.numero && Estado.bloqueado(it) }
    val linkCompra: (Pacote?) -> String? = { p ->
        p?.link?.takeIf { it.isNotBlank() } ?: Estado.config["apoio"]?.takeIf { it.isNotBlank() } ?: Estado.config["discord"]?.takeIf { it.isNotBlank() }
    }

    fun comprar(caps: List<Capitulo>) {
        if (ocupado || caps.isEmpty()) return
        if (!Estado.exigirLogin("Entre na sua conta para usar gemas.")) { fechar(); return }
        val custo = caps.sumOf { it.preco }
        if (Estado.gemas < custo) { Estado.avisar("Gemas insuficientes: faltam ${milhar(custo - Estado.gemas)} 💎. Escolha um pacote abaixo."); return }
        ocupado = true
        escopo.launch {
            try {
                Estado.gemas = Repo.desbloquear(caps.map { it.id })
                caps.forEach { Estado.desbloqueados[it.id] = true }
                Estado.avisar(if (caps.size == 1) "Capítulo ${num(caps[0].numero)} desbloqueado 💎" else "${caps.size} capítulos desbloqueados 💎")
                fechar(); aoLiberar(caps.first())
            } catch (e: Exception) {
                Estado.avisar(msgErro(e))
            } finally { ocupado = false }
        }
    }

    ModalBottomSheet(
        onDismissRequest = fechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = FundoFolha, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 15.dp).padding(bottom = 18.dp).barraNavegacao()) {
            Row(Modifier.fillMaxWidth().padding(end = 12.dp, bottom = 14.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Text("Minhas gemas  ", fontSize = 12.5.sp, color = Color(0xFFA7A3AD))
                Gema(15.dp)
                Text(" ${milhar(Estado.gemas)}", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            if (cap != null) {
                CartaoDesbloqueio("Capítulo avulso", "Capítulo ${num(cap.numero)}", cap.preco, cap.miniatura ?: capa, pilha = false) { comprar(listOf(cap)) }
                if (resto.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    CartaoDesbloqueio(
                        "Desbloquear o resto", "Capítulo ${num(resto.first().numero)} - Capítulo ${num(resto.last().numero)}",
                        resto.sumOf { it.preco }, cap.miniatura ?: capa, pilha = true,
                    ) { comprar(resto) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 28.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Pacotes de gemas recomendados", Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Row(Modifier.toque { linkCompra(null)?.let { abrirExterno(ctx, it) } ?: Estado.avisar("Fale com a equipe para conseguir gemas 💎") }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Mais ", fontSize = 12.5.sp, color = Color(0xFFD7D3DD))
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = Color.White)
                }
            }
            when {
                pacotes == null -> Carregando()
                pacotes!!.isEmpty() -> Text(
                    "Em breve: pacotes de gemas. Enquanto isso, fale com a equipe pelas nossas redes.",
                    Modifier.padding(horizontal = 4.dp), fontSize = 12.5.sp, color = Color(0xFFA7A3AD),
                )
                else -> pacotes!!.forEach { p ->
                    CartaoPacote(p) {
                        if (!Estado.exigirLogin("Entre na sua conta para comprar gemas.")) { fechar(); return@CartaoPacote }
                        val link = linkCompra(p)
                        if (link != null) abrirExterno(ctx, link)
                        Estado.avisar("Depois do pagamento, a equipe credita suas gemas 💎 (${Estado.sessao?.email ?: ""})")
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun CartaoDesbloqueio(titulo: String, sub: String, preco: Int, miniatura: String?, pilha: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(67.dp).clip(RoundedCornerShape(8.dp)).background(CartaoFolha).toque(onClick).padding(start = 18.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(if (pilha) 61.dp else 60.dp).height(41.dp)) {
            if (pilha) {
                // páginas empilhadas atrás, como no modelo
                listOf(3, 2, 1).forEach { k ->
                    Box(Modifier.offset(x = (41 + k * 4).dp).width(5.dp).height(41.dp).background(if (k % 2 == 0) Color(0xFF111111) else Color(0xFFE8E8E8)))
                }
            }
            Imagem(miniatura, Modifier.width(41.dp).height(41.dp).let { if (pilha) it else Modifier.width(60.dp).height(41.dp) }.clip(RoundedCornerShape(2.dp)), alinhamento = Alignment.TopCenter)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(titulo, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, fontSize = 11.sp, lineHeight = 14.sp, color = Color(0xFF9C98A3), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Gema(15.dp)
        Text(" ${milhar(preco)}", fontSize = 15.5.sp, color = PrecoVermelho)
    }
}

@Composable
private fun CartaoPacote(p: Pacote, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 88.dp).clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF3B37EE), Color(0xFF5848F6))))
            .border(1.dp, Color(0xFF8E86FF), RoundedCornerShape(8.dp)).toque(onClick).padding(start = 15.dp, end = 15.dp, top = 14.dp, bottom = 12.dp),
    ) {
        Column(Modifier.padding(end = 92.dp)) {
            if (!p.etiqueta.isNullOrBlank()) Text(
                p.etiqueta.uppercase(), Modifier.background(Color.Black, RoundedCornerShape(2.dp)).padding(horizontal = 4.dp),
                fontSize = 9.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            )
            Text(p.nome, Modifier.padding(top = 4.dp), fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Gema(14.dp)
                Text(" ${milhar(p.gemas + p.bonus)} Gemas", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                if (p.bonus > 0) Text(" (${milhar(p.gemas)} + ${milhar(p.bonus)} Extra)", fontSize = 13.5.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!p.destaque.isNullOrBlank()) Text(p.destaque, Modifier.align(Alignment.TopEnd), fontSize = 10.sp, color = Color.White, maxLines = 1)
        Box(
            Modifier.align(Alignment.BottomEnd).height(27.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x40FFFFFF))
                .border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) { Text(p.preco, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White) }
    }
}

/** Selo da linha de capítulo: GRÁTIS, 💎 60, Lido, NOVO… */
@Composable
fun SeloPreco(c: Capitulo, lido: Boolean) {
    when {
        lido -> Text("Lido", fontSize = 12.5.sp, color = Color(0xFF7D707A))
        Estado.bloqueado(c) -> Row(verticalAlignment = Alignment.CenterVertically) {
            Gema(13.dp); Text(" ${milhar(c.preco)}", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
        }
        c.preco > 0 -> Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(12.dp), tint = Color(0xFF9C98A3))
            Text(" Desbloqueado", fontSize = 12.sp, color = Color(0xFF9C98A3))
        }
        com.motiscan.app.dados.recente(c.created_at) -> Text("NOVO", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Rosa)
        else -> Text("GRÁTIS", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp)
    }
}

// ================= Folha de Gêneros (botão "Gêneros" do Início) =================
private fun iconeGenero(nome: String): ImageVector {
    val n = nome.lowercase()
    return when {
        "romance" in n -> Icons.Outlined.FavoriteBorder
        "vilã" in n || "smut" in n || "adulto" in n || "maduro" in n || "ecchi" in n -> Icons.Outlined.Favorite
        "fantas" in n || "magia" in n -> Icons.Outlined.AutoAwesome
        "sobrenatural" in n || "reencarna" in n -> Icons.Outlined.AutoFixHigh
        "isekai" in n || "apocalipse" in n -> Icons.Outlined.Public
        "drama" in n || "tragédia" in n -> Icons.Outlined.TheaterComedy
        "suspense" in n || "mistério" in n -> Icons.Outlined.Visibility
        "psico" in n -> Icons.Outlined.Psychology
        "comédia" in n -> Icons.Outlined.SentimentVerySatisfied
        "escola" in n || "escolar" in n -> Icons.Outlined.School
        "histór" in n || "realeza" in n -> Icons.Outlined.AccountBalance
        "ação" in n || "aventura" in n || "shounen" in n -> Icons.Outlined.Bolt
        "cotidiano" in n || "slice" in n || "familia" in n || "família" in n || "moderno" in n -> Icons.Outlined.LocalCafe
        "jogo" in n -> Icons.Outlined.SportsEsports
        "animal" in n -> Icons.Outlined.Pets
        "shoujo" in n || "josei" in n -> Icons.Outlined.LocalFlorist
        "manhwa" in n -> Icons.Outlined.WorkspacePremium
        else -> Icons.Outlined.LocalFireDepartment
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaGeneros(nav: NavController, fechar: () -> Unit) {
    var filtro by remember { mutableStateOf("") }
    val contagem = Estado.contagemGeneros
    // sem gêneros vazios (quando já sabemos a contagem), sem "teste"; busca ignora acento
    fun semAcento(t: String) = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()
    val cats = Estado.categorias
        .filter { it.nome.isNotBlank() && !it.nome.equals("teste", true) && (contagem.isEmpty() || (contagem[it.id] ?: 0) > 0) }
        .filter { filtro.isBlank() || semAcento(it.nome).contains(semAcento(filtro.trim())) }
        .sortedBy { semAcento(it.nome) }
    ModalBottomSheet(onDismissRequest = fechar, containerColor = FundoFolha, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Gêneros", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("${cats.size}", fontSize = 13.sp, color = Color(0xFF8E8A93))
        }
        // campo de busca dentro da lista
        Row(
            Modifier.padding(horizontal = 15.dp).fillMaxWidth().height(42.dp).clip(RoundedCornerShape(21.dp)).background(Color(0xFF2A2830)).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, null, Modifier.size(19.dp), tint = Color(0xFFB9B4BC))
            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                if (filtro.isEmpty()) Text("Procurar gênero", fontSize = 14.sp, color = Color(0xFF8E8A93))
                androidx.compose.foundation.text.BasicTextField(
                    filtro, { filtro = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp, fontFamily = Poppins),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Rosa),
                )
            }
        }
        if (cats.isEmpty()) Vazio(Icons.Outlined.Explore, if (filtro.isBlank()) "Nenhum gênero ainda" else "Nenhum gênero com esse nome", "Tente outra palavra.")
        LazyColumn(Modifier.fillMaxWidth().height(460.dp).barraNavegacao().padding(top = 6.dp, bottom = 8.dp)) {
            var letraAnterior = ""
            cats.forEach { c ->
                val letra = semAcento(c.nome).take(1).uppercase()
                if (letra != letraAnterior && filtro.isBlank()) {
                    letraAnterior = letra
                    item(key = "letra-$letra") {
                        Text(letra, Modifier.padding(start = 15.dp, top = 12.dp, bottom = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Rosa)
                    }
                }
                item(key = c.id) {
                    Row(
                        Modifier.fillMaxWidth().height(42.dp).toque { fechar(); nav.navigate("genero/${c.id}") }.padding(horizontal = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(iconeGenero(c.nome), null, Modifier.size(21.dp), tint = Color.White)
                        Text(c.nome, Modifier.padding(start = 13.dp).weight(1f), fontSize = 15.sp, color = Color.White)
                        contagem[c.id]?.let { Text("$it", fontSize = 12.5.sp, color = Color(0xFF8E8A93)) }
                    }
                }
            }
        }
    }
}
