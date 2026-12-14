package com.basharat.neet.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ui.feice.mochi.theme.LocalContentColor
import ui.feice.mochi.theme.MochiIconProvider

/** An SF-style icon in the caller's content colour. */
@Composable
fun SFIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 22.dp,
    contentDescription: String? = null,
) {
    Image(
        painter = rememberVectorPainter(icon),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        colorFilter = if (tint != Color.Unspecified) ColorFilter.tint(tint) else null,
    )
}

/** Gives Mochi's own controls (back button, sheet close, menus) the same SF-style glyphs. */
object SFIconProvider : MochiIconProvider {
    @Composable
    override fun resolve(key: String, filled: Boolean): ImageVector? = when (key) {
        "chevron-left" -> SFIcons.ChevronLeft
        "chevron-right" -> SFIcons.ChevronRight
        "check" -> SFIcons.Checkmark
        "plus" -> SFIcons.Plus
        "x" -> SFIcons.Xmark
        "ellipsis" -> SFIcons.Ellipsis
        else -> null
    }
}
