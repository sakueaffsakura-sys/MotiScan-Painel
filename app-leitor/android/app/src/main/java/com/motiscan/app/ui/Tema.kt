package com.motiscan.app.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.motiscan.app.R

// Cores: preto do app de referência + rosa e roxo da MotiScan
val Fundo = Color(0xFF000000)
val Fundo2 = Color(0xFF141215)
val Cartao = Color(0xFF221A21)
val CinzaBotao = Color(0xFF3A3842)
val CinzaCartao = Color(0xFF2B2A30)
val Linha = Color(0xFF1D171D)
val Texto = Color(0xFFF7EEF4)
val Mudo = Color(0xFF8D8290)
val MudoClaro = Color(0xFFC8BAC3)
val Inativo = Color(0xFF9F9BA4)
val Rosa = Color(0xFFFF6FB5)
val Rosa2 = Color(0xFFFFA6D3)
val Roxo = Color(0xFFB04EE0)
val Lilas = Color(0xFFB88CFF)
val Verde = Color(0xFF4EE08B)
val Vermelho = Color(0xFFFF3D6E)
// detalhes do modelo (selos e textos da grade)
val Indigo = Color(0xFF5E52E8)
val IndigoTexto = Color(0xFF7D7AF2)
val VermelhoSelo = Color(0xFFF0364F)
val VerdeSelo = Color(0xFF3ED69B)
val VerdeSeloFundo = Color(0xFF0C2A1D)
val CinzaAba = Color(0xFF8E8A93)

val Gradiente = Brush.linearGradient(listOf(Rosa, Roxo))
val GradienteHorizontal = Brush.horizontalGradient(listOf(Rosa, Roxo))

// Fontes (Poppins, como no modelo; Dancing Script no logo)
val Poppins = FontFamily(
    Font(R.font.poppins_light, FontWeight.Light),
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
    Font(R.font.poppins_extrabold, FontWeight.ExtraBold),
    Font(R.font.poppins_black, FontWeight.Black),
)
val Dancing = FontFamily(Font(R.font.dancing_script, FontWeight.Bold))
// serifa dos títulos grandes (como "Cherry Trap" no modelo)
val Serifa = FontFamily(
    Font(R.font.playfair, FontWeight.Normal),
    Font(R.font.playfair, FontWeight.SemiBold),
    Font(R.font.playfair, FontWeight.Bold),
    Font(R.font.playfair_italico, FontWeight.Bold, androidx.compose.ui.text.font.FontStyle.Italic),
)

private fun Typography.comFonte(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f), displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f), headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f), titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f), bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f), labelSmall = labelSmall.copy(fontFamily = f),
)

@Composable
fun MotiTema(conteudo: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Rosa, onPrimary = Color.White, secondary = Roxo, background = Fundo, onBackground = Texto,
            surface = Fundo2, onSurface = Texto, surfaceVariant = CinzaCartao, onSurfaceVariant = MudoClaro,
        ),
        typography = Typography().comFonte(Poppins),
    ) {
        // Escala da tela: o layout foi medido nos prints do modelo (720 px de largura = 360 unidades).
        // Ajustando a densidade para a largura do aparelho, tudo fica na mesma proporção dos prints.
        val dens = androidx.compose.ui.platform.LocalDensity.current
        val larguraPx = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * dens.density
        val alvo = (larguraPx / 360f).coerceIn(dens.density * 0.85f, dens.density * 1.25f)
        CompositionLocalProvider(
            LocalContentColor provides Texto,
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(alvo, dens.fontScale),
        ) {
            ProvideTextStyle(TextStyle(fontFamily = Poppins, color = Texto, fontSize = 14.sp), conteudo)
        }
    }
}
