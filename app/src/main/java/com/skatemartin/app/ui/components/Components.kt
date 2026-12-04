package com.skatemartin.app.ui.components

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skatemartin.app.ui.theme.Condensed
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.game.CustomCategory
import com.skatemartin.engine.game.CustomItem

/** Primary / secondary pill button used everywhere (every button in the app has an action). */
@Composable
fun SkateButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    val c = Skate.colors
    val bg = when {
        !enabled -> c.surface2
        primary -> c.accent
        else -> c.surface
    }
    val fg = when {
        !enabled -> c.muted
        primary -> c.onAccent
        else -> c.text
    }
    Row(
        modifier = modifier
            .heightIn(min = if (compact) 40.dp else 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .then(if (!primary) Modifier.border(1.dp, c.surface2, RoundedCornerShape(14.dp)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 14.dp else 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        FitText(text.uppercase(), MaterialTheme.typography.labelLarge, fg, minScale = 0.7f)
    }
}

/** Common screen frame: back arrow + condensed title + optional actions. */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Skate.colors
    Column(modifier.fillMaxSize().background(c.bg).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = c.text)
            }
            Spacer(Modifier.width(4.dp))
            Text(title.uppercase(), style = MaterialTheme.typography.headlineMedium, color = c.text, modifier = Modifier.weight(1f))
            actions()
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, highlight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val c = Skate.colors
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .border(BorderStroke(if (highlight) 2.dp else 1.dp, if (highlight) c.accent else c.surface2), RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        content = content,
    )
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    val c = Skate.colors
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(c.surface).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        FitText(value, MaterialTheme.typography.headlineMedium, if (accent) c.accent else c.text)
        FitText(label.uppercase(), MaterialTheme.typography.labelSmall, c.muted)
    }
}

/** Single-line text that shrinks (down to [minScale]) instead of being cut when it does not fit its width. */
@Composable
fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, minScale: Float = 0.6f) {
    var scale by remember(text) { mutableFloatStateOf(1f) }
    var ready by remember(text) { mutableStateOf(false) }
    fun TextUnit.scaled() = if (isSpecified) this * scale else this
    Text(
        text,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        style = style.copy(fontSize = style.fontSize.scaled(), letterSpacing = style.letterSpacing.scaled()),
        modifier = modifier.drawWithContent { if (ready) drawContent() },
        onTextLayout = { r ->
            // With an ellipsis the layout keeps the constrained width, so also check whether the line was cut.
            val overflow = r.didOverflowWidth || (r.lineCount > 0 && r.isLineEllipsized(0))
            if (overflow && scale > minScale) scale = (scale - 0.06f).coerceAtLeast(minScale) else ready = true
        },
    )
}

@Composable
fun TagChip(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = true) {
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (filled) color else Color.Transparent)
            .border(1.dp, color, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
            color = if (filled) (if (color.luminance() > 0.5f) Color(0xFF0E0F12) else Color.White) else color,
        )
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier, color: Color = Skate.colors.accent, height: Dp = 8.dp) {
    val track = Skate.colors.surface2
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val w = size.width * progress.coerceIn(0f, 1f)
        if (w > 0f) drawRoundRect(color, size = Size(w.coerceAtLeast(size.height), size.height), cornerRadius = r)
    }
}

/** Original text wordmark: "SKATE" + accent block "MARTIN". */
@Composable
fun Wordmark(modifier: Modifier = Modifier, big: Boolean = true) {
    val c = Skate.colors
    Column(modifier) {
        Text(
            "SKATE", fontFamily = Condensed, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
            fontSize = if (big) 56.sp else 34.sp, lineHeight = if (big) 54.sp else 32.sp, color = c.text, letterSpacing = (-1).sp,
        )
        Box(Modifier.clip(RoundedCornerShape(6.dp)).background(c.accent).padding(horizontal = 10.dp, vertical = 2.dp)) {
            Text(
                "MARTIN", fontFamily = Condensed, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
                fontSize = if (big) 26.sp else 16.sp, color = c.onAccent, letterSpacing = 4.sp,
            )
        }
    }
}

/** S.K.A.T.E. letters with the earned ones highlighted. */
@Composable
fun LetterRow(word: String, earned: Int, modifier: Modifier = Modifier, active: Boolean = false) {
    val c = Skate.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        word.forEachIndexed { i, ch ->
            val on = i < earned
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (on) c.bad else c.surface2)
                    .border(1.dp, if (active && !on) c.accent else Color.Transparent, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(ch.toString(), fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 18.sp, color = if (on) Color.White else c.muted)
            }
        }
    }
}

@Composable
fun DifficultyDots(level: Int, modifier: Modifier = Modifier, max: Int = 5) {
    val c = Skate.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(max) { i -> Box(Modifier.size(7.dp).clip(CircleShape).background(if (i < level) c.accent else c.surface2)) }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = Skate.colors.muted, modifier = modifier.padding(top = 12.dp, bottom = 6.dp))
}

@Composable
fun InfoRow(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Skate.colors.text) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Skate.colors.muted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium, color = valueColor, textAlign = TextAlign.End)
    }
}

@Composable
fun SettingSwitch(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val c = Skate.colors
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) c.text else c.muted)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.onAccent),
        )
    }
}

@Composable
fun SettingSlider(title: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    val c = Skate.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = c.accent)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

/** Color swatch for a customization item, drawn in code. */
@Composable
fun ItemSwatch(item: CustomItem, modifier: Modifier = Modifier) {
    val colors = item.colors.map { Color(it.toInt()) }.ifEmpty { listOf(Skate.colors.surface2) }
    val outline = Skate.colors.muted
    Canvas(modifier) {
        when (item.category) {
            CustomCategory.WHEELS -> {
                drawCircle(colors[0], radius = size.minDimension * 0.42f)
                drawCircle(Color(0xFF3A3D44), radius = size.minDimension * 0.16f)
            }
            CustomCategory.THEME -> {
                val w = size.width / colors.size
                colors.forEachIndexed { i, col -> drawRect(col, topLeft = Offset(i * w, 0f), size = Size(w, size.height)) }
            }
            CustomCategory.ACCESSORY -> {
                if (item.colors.isEmpty()) {
                    drawLine(outline, Offset(size.width * 0.2f, size.height * 0.8f), Offset(size.width * 0.8f, size.height * 0.2f), strokeWidth = 4f)
                } else {
                    drawRoundRect(colors[0], topLeft = Offset(size.width * 0.15f, size.height * 0.3f), size = Size(size.width * 0.7f, size.height * 0.4f), cornerRadius = CornerRadius(12f, 12f))
                }
            }
            else -> {
                // Deck silhouette with up to 2 colors.
                val path = Path().apply {
                    val r = size.height * 0.32f
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(size.width * 0.06f, size.height * 0.18f, size.width * 0.94f, size.height * 0.82f, CornerRadius(r, r)))
                }
                drawPath(path, colors[0])
                if (colors.size > 1) {
                    drawRect(colors[1], topLeft = Offset(size.width * 0.42f, size.height * 0.18f), size = Size(size.width * 0.16f, size.height * 0.64f))
                }
            }
        }
    }
}
