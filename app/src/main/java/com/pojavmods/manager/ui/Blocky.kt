package com.pojavmods.manager.ui

import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.pojavmods.manager.data.Loader

enum class BlockStyle(val face: Color, val edge: Color, val content: Color) {
    Grass(Block.Grass, Block.GrassDark, Color.White),
    Stone(Block.StoneLight, Block.StoneDark, Block.Text),
    Gold(Block.Gold, Block.GoldDark, Color.Black),
    Redstone(Block.Redstone, Block.RedstoneDark, Color.White),
}

/** Draws a 1-px light top/left edge and a dark bottom/right edge: the bevel of a block. */
private fun DrawScope.bevel(light: Color, dark: Color, px: Float) {
    drawRect(light, Offset.Zero, Size(size.width, px))
    drawRect(light, Offset.Zero, Size(px, size.height))
    drawRect(dark, Offset(0f, size.height - px), Size(size.width, px))
    drawRect(dark, Offset(size.width - px, 0f), Size(px, size.height))
}

/** A chunky square button with a dark lip below that sinks when pressed. */
@Composable
fun BlockButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BlockStyle = BlockStyle.Grass,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val face = if (enabled) style.face else Block.Stone
    val lip = if (enabled) style.edge else Block.StoneDark
    val fg = if (enabled) style.content else Block.TextDim
    val lipHeight = 4.dp
    Box(
        modifier
            .border(2.dp, Color.Black, RectangleShape)
            .padding(2.dp)
            .drawBehind { drawRect(lip) }
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick),
    ) {
        Row(
            Modifier
                .offset(y = if (pressed) lipHeight / 2 else 0.dp)
                .padding(bottom = if (pressed) lipHeight / 2 else lipHeight)
                .background(face)
                .drawBehind { bevel(Color.White.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.25f), 2.dp.toPx()) }
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalContentColor provides fg) {
                ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(color = fg)) { content() }
            }
        }
    }
}

/** A button's text: always on one line, so labels never split on narrow phones or with a larger font. */
@Composable
fun ButtonLabel(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

/** A stone panel with a bevelled border. */
@Composable
fun BlockCard(
    modifier: Modifier = Modifier,
    face: Color = Block.Stone,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .border(2.dp, Color.Black, RectangleShape)
            .background(face)
            .drawBehind { bevel(Color.White.copy(alpha = 0.12f), Color.Black.copy(alpha = 0.45f), 3.dp.toPx()) }
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        content = content,
    )
}

/** The grass-over-dirt strip under the top bar. */
@Composable
fun GrassEdge(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(12.dp)
            .drawBehind {
                val px = 4.dp.toPx()
                drawRect(Block.Dirt)
                drawRect(Block.Grass, size = Size(size.width, px * 1.5f))
                // Ragged grass blades hanging into the dirt, every few "pixels".
                var x = 0f
                var i = 0
                while (x < size.width) {
                    val h = if (i % 3 == 0) px * 2.5f else if (i % 2 == 0) px * 2f else px * 1.5f
                    drawRect(Block.Grass, Offset(x, 0f), Size(px, h))
                    if (i % 5 == 1) drawRect(Block.DirtDark, Offset(x, size.height - px), Size(px, px))
                    x += px
                    i++
                }
                drawRect(Color.Black.copy(alpha = 0.35f), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
            },
    )
}

/** An XP-style chunky progress bar (indeterminate: a block sweeping across). */
@Composable
fun XpBar(modifier: Modifier = Modifier) {
    androidx.compose.material3.LinearProgressIndicator(
        modifier = modifier.fillMaxWidth().height(8.dp).border(1.dp, Color.Black, RectangleShape),
        color = Block.Xp,
        trackColor = Block.StoneDark,
        strokeCap = androidx.compose.ui.graphics.StrokeCap.Butt,
        gapSize = 0.dp,
    )
}

fun Loader?.color(): Color = when (this) {
    Loader.FABRIC -> Color(0xFFDBD0B4)
    Loader.FORGE -> Color(0xFF8FA3B8)
    Loader.NEOFORGE -> Color(0xFFF5A045)
    Loader.QUILT -> Color(0xFFB57CE0)
    null -> Block.Grass
}

/** A little square tag: "FABRIC 1.20.1". */
@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
        color = Color.Black,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .border(1.dp, Color.Black, RectangleShape)
            .background(color)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
