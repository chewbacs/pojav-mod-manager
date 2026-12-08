package com.pojavmods.manager.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pojavmods.manager.R

/** Block palette: grass, dirt, stone, xp, gold, redstone, diamond. */
object Block {
    val Grass = Color(0xFF5DA83A)
    val GrassDark = Color(0xFF3B7A23)
    val GrassLight = Color(0xFF7FCB4F)
    val Dirt = Color(0xFF866043)
    val DirtDark = Color(0xFF5C3F2A)
    val Stone = Color(0xFF3A3B3C)
    val StoneLight = Color(0xFF505152)
    val StoneDark = Color(0xFF1E1F20)
    val Deepslate = Color(0xFF151617)
    val Xp = Color(0xFF80FF20)
    val Gold = Color(0xFFFCDB05)
    val GoldDark = Color(0xFFB89A00)
    val Redstone = Color(0xFFD0312D)
    val RedstoneDark = Color(0xFF8E1F1B)
    val Diamond = Color(0xFF4AEDD9)
    val Text = Color(0xFFF2F2F2)
    val TextDim = Color(0xFFB0B0B0)
}

val Pixel = FontFamily(Font(R.font.pixelify_sans, FontWeight.Normal), Font(R.font.pixelify_sans, FontWeight.Bold))

private val colors = darkColorScheme(
    primary = Block.Grass,
    onPrimary = Color.White,
    primaryContainer = Block.GrassDark,
    onPrimaryContainer = Color.White,
    secondary = Block.Dirt,
    onSecondary = Color.White,
    tertiary = Block.Gold,
    onTertiary = Color.Black,
    background = Block.Deepslate,
    onBackground = Block.Text,
    surface = Block.StoneDark,
    onSurface = Block.Text,
    surfaceVariant = Block.Stone,
    onSurfaceVariant = Block.TextDim,
    surfaceContainer = Block.Stone,
    surfaceContainerHigh = Block.StoneLight,
    surfaceContainerHighest = Block.StoneLight,
    surfaceContainerLow = Block.StoneDark,
    outline = Color(0xFF7A7A7A),
    outlineVariant = Block.StoneLight,
    error = Block.Redstone,
    onError = Color.White,
)

private val base = Typography()
private val typography = base.copy(
    headlineSmall = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(3.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(4.dp),
)

@Composable
fun BlockTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors, typography = typography, shapes = shapes, content = content)
