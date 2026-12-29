package com.aiconference.app.ui

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.aiconference.app.R
import com.aiconference.app.tiles.AiService

/** Colors, type, and the few controls every screen shares. */
object Look {
    val Ink = Color(0xFF16202B)
    val InkRaised = Color(0xFF24313F)
    val Ground = Color(0xFFE9EDF2)
    val Paper = Color.White
    val Quiet = Color(0xFF4A5563)
    val QuietOnInk = Color(0xFFB9C4D0)
    val Outline = Color(0xFF7C8896)
    val Stop = Color(0xFFC62F3B)
    val Ready = Color(0xFF0B7058)

    val Body = FontFamily(
        Font(R.font.figtree_regular, FontWeight.Normal),
        Font(R.font.figtree_medium, FontWeight.Medium),
        Font(R.font.figtree_semibold, FontWeight.SemiBold),
        Font(R.font.figtree_bold, FontWeight.Bold),
    )
    private val Display = FontFamily(Font(R.font.bricolage_grotesque_bold, FontWeight.Bold))

    fun heading(size: TextUnit) = TextStyle(
        fontFamily = Display,
        fontWeight = FontWeight.Bold,
        fontSize = size,
        lineHeight = size * 1.15f,
    )
}

val AiService.monogram: String get() = label.take(2)

/** Text in a box that cannot grow. Follows the phone's font size, up to [most]. */
@Composable
fun boxedText(size: TextUnit, most: Dp): TextUnit =
    with(LocalDensity.current) { minOf(size.toPx(), most.toPx()).toSp() }

/** A full screen that covers the live pages and keeps touches from reaching them. */
@Composable
fun Screen(
    background: Color,
    content: Color,
    lightBars: Boolean = true,
    body: @Composable ColumnScope.() -> Unit,
) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }
    Surface(color = background, contentColor = content, modifier = Modifier.fillMaxSize()) {
        ProvideTextStyle(TextStyle(fontFamily = Look.Body, fontSize = 16.sp, lineHeight = 22.sp)) {
            Column(Modifier.fillMaxSize().safeDrawingPadding(), content = body)
        }
    }
}

@Composable
fun Badge(service: AiService, size: Dp = 36.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(service.accent)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            service.monogram,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = boxedText((size.value * 0.4f).sp, size * 0.42f),
        )
    }
}

/** A rounded button. With no [fill] it is outlined in [ink]. */
@Composable
fun Pill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color? = null,
    ink: Color = Look.Ink,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = (fill ?: Color.Transparent).let { if (enabled || fill == null) it else Look.Outline },
        contentColor = ink,
        border = if (fill == null) BorderStroke(2.dp, ink) else null,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, null, modifier = Modifier.size(20.dp))
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun RoundButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    fill: Color = Color.Transparent,
    ink: Color = Look.Ink,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = fill,
        contentColor = ink,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, description) }
    }
}
