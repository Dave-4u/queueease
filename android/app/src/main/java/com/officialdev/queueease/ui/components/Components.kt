package com.officialdev.queueease.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.officialdev.queueease.ui.theme.Qe
import com.officialdev.queueease.ui.theme.Serif

/*
 * Components.kt - the small building blocks every screen shares, so the whole
 * app looks like one family: page frame, buttons, cards, the ticket shape...
 */

/** A ticket outline: rounded corners plus a half-circle notch cut into each side. */
class TicketShape(private val notch: Dp = 14.dp, private val corner: Dp = 22.dp, private val notchAt: Float = 0.62f) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { notch.toPx() }
        val c = with(density) { corner.toPx() }
        val body = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(c, c))) }
        val y = size.height * notchAt
        val holes = Path().apply {
            addOval(Rect(-r, y - r, r, y + r))
            addOval(Rect(size.width - r, y - r, size.width + r, y + r))
        }
        return Outline.Generic(Path.combine(PathOperation.Difference, body, holes))
    }
}

/** The frame around every screen: a back button, a big serif title, an optional line under it. */
@Composable
fun Page(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    background: Color = Qe.Sand,
    titleColor: Color = Qe.Ink,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = titleColor)
                }
            } else Spacer(Modifier.width(12.dp))
            Spacer(Modifier.weight(1f))
            actions()
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge, color = titleColor)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = if (titleColor == Qe.Ink) Qe.InkSoft else titleColor.copy(alpha = 0.7f))
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxSize(), content = content)
    }
}

@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Qe.Coral,
    textColor: Color = Color.White,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier.heightIn(min = 56.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = textColor,
            disabledContainerColor = color.copy(alpha = 0.35f), disabledContentColor = textColor.copy(alpha = 0.8f)),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = textColor, strokeWidth = 2.dp)
        else Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Qe.Ink, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(18.dp), border = BorderStroke(1.5.dp, color.copy(alpha = if (enabled) 0.5f else 0.2f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** A soft card with a thin border. */
@Composable
fun Card(modifier: Modifier = Modifier, color: Color = Qe.Paper, padding: Dp = 18.dp, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    var m = modifier.clip(shape).background(color).border(1.dp, Qe.Line, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(padding), content = content)
}

/** A little round badge with a letter (the service's ticket letter). */
@Composable
fun LetterBadge(letter: String, color: Color = Qe.Coral, size: Dp = 48.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Text(letter, fontFamily = Serif, color = Color.White, style = MaterialTheme.typography.headlineSmall)
    }
}

/** A small rounded label, e.g. "3 waiting". */
@Composable
fun Pill(text: String, color: Color = Qe.MangoTint, textColor: Color = Qe.Ink, modifier: Modifier = Modifier) {
    Text(text, modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 12.dp, vertical = 5.dp),
        style = MaterialTheme.typography.labelMedium, color = textColor)
}

/** Choice chips in a row (used for date ranges and tabs). */
@Composable
fun ChoiceRow(options: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val on = o == selected
            Text(o, Modifier.clip(RoundedCornerShape(50)).background(if (on) Qe.Ink else Qe.Paper)
                .border(1.dp, if (on) Qe.Ink else Qe.Line, RoundedCornerShape(50))
                .clickable { onSelect(o) }.padding(horizontal = 14.dp, vertical = 8.dp),
                color = if (on) Color.White else Qe.Ink, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** A text box in our style. */
@Composable
fun Field(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    password: Boolean = false, number: Boolean = false, tag: String? = null, singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
        modifier = modifier.fillMaxWidth().let { if (tag != null) it.testTag(tag) else it },
        shape = RoundedCornerShape(16.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = when { password -> KeyboardType.Password; number -> KeyboardType.Number; else -> KeyboardType.Text }),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Qe.Coral, unfocusedBorderColor = Qe.Line,
            focusedLabelColor = Qe.Coral, focusedContainerColor = Qe.Paper, unfocusedContainerColor = Qe.Paper, cursorColor = Qe.Coral),
    )
}

/** The message strip at the top/bottom ("Saved!" or "Can't reach the server"). */
@Composable
fun Banner(text: String, isError: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(16.dp))
        .background(if (isError) Qe.CoralTint else Qe.LeafTint).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).testTag("banner"), style = MaterialTheme.typography.bodyMedium,
            color = if (isError) Qe.CoralDeep else Qe.Leaf, fontWeight = FontWeight.Medium)
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close message", tint = Qe.InkSoft) }
    }
}

/** A labelled number tile for reports and the staff desk. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, tint: Color = Qe.Paper, note: String? = null) {
    Card(modifier, color = tint, padding = 14.dp) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Qe.InkSoft)
        Text(value, style = MaterialTheme.typography.headlineMedium, color = Qe.Ink)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
    }
}
