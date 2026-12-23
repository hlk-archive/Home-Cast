/*
 * Copyright (C) 2026 LiteCast contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.litecast.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.East
import androidx.compose.material.icons.rounded.West
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.StateFlow

/**
 * Focusable for both remote and touch. `clickable` already answers OK/Enter on a focused node;
 * the focused state is the only decoration (no ripple on a TV).
 */
@Composable
fun Modifier.tvClickable(onClick: () -> Unit, enabled: Boolean = true, onFocus: (Boolean) -> Unit = {}): Modifier =
    this
        .onFocusChanged { onFocus(enabled && it.isFocused) }
        .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)

@Composable
fun PillButton(
    text: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    enabled: Boolean = true,
    labelSize: TextUnit = Tv.Label.fontSize,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        when {
            focused -> Tv.Focus
            enabled && emphasized -> Tv.BrandSoft
            else -> Color.Transparent
        }, animationSpec = tween(120), label = "pillBg"
    )
    val fg = when {
        !enabled -> Tv.TextTertiary
        focused -> Tv.Background
        emphasized -> Tv.Focus
        else -> Tv.LabelColor
    }
    val scale by animateFloatAsState(if (enabled && focused) 1.045f else 1f, tween(120), label = "pillScale")
    val unit = with(LocalDensity.current) { labelSize.toDp() }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(bg)
            .then(if (focused) Modifier.border(2.dp, Tv.Focus, shape)
                else if (emphasized && enabled) Modifier.border(1.dp, Tv.Stroke, shape) else Modifier)
            .tvClickable(onClick = onClick, enabled = enabled) { focused = it }
            .heightIn(min = maxOf(32.dp, unit * 2.68f))
            .padding(horizontal = unit * .76f, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(unit))
            Spacer(Modifier.width(unit * .44f))
        }
        Text(text, style = Tv.Label.copy(color = fg, fontSize = labelSize, fontWeight = FontWeight.SemiBold))
    }
}

@Composable
fun StatusDot(color: Color, diameter: Dp = 10.dp) {
    Box(Modifier.size(diameter).clip(CircleShape).background(color))
}

@Composable
fun StatusChip(label: String, color: Color, screenWidth: Dp) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.background(color.copy(alpha = .10f), shape)
            .border(1.dp, color.copy(alpha = .28f), shape)
            .padding(horizontal = screenWidth * .009f, vertical = screenWidth * .005f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(color, maxOf(6.dp, screenWidth * .0065f))
        Spacer(Modifier.width(screenWidth * .0065f))
        Text(label, style = Tv.Label.copy(color = color, fontSize = (screenWidth.value * .014f).sp))
    }
}

@Composable
fun ConnectionGuide(icon: ImageVector, title: String, body: String, screenWidth: Dp) {
    val shape = RoundedCornerShape(screenWidth * .018f)
    val iconShape = RoundedCornerShape(screenWidth * .011f)
    Row(
        Modifier.fillMaxWidth()
            .background(Tv.Surface, shape)
            .border(1.dp, Tv.Stroke, shape)
            .padding(horizontal = screenWidth * .020f, vertical = screenWidth * .019f),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(screenWidth * .052f).background(Tv.BrandSoft, iconShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(screenWidth * .027f), tint = Tv.Brand)
        }
        Spacer(Modifier.width(screenWidth * .014f))
        Column(Modifier.weight(1f)) {
            Text(title, style = Tv.Title.copy(fontSize = (screenWidth.value * .020f).sp))
            Spacer(Modifier.height(screenWidth * .007f))
            Text(body, style = Tv.Body.copy(fontSize = (screenWidth.value * .016f).sp,
                lineHeight = (screenWidth.value * .023f).sp))
        }
    }
}

/** Key cap drawn as left/right arrows (fonts disagree on where the ←/→ glyphs sit). */
const val KEY_LEFT_RIGHT = "←→"

/** Remote-control hint: key caps followed by what they do. */
@Composable
fun KeyHints(hints: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((key, action) in hints) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .heightIn(min = 22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (key == KEY_LEFT_RIGHT) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(Icons.Rounded.West, contentDescription = null, tint = Tv.TextPrimary, modifier = Modifier.size(15.dp))
                            Icon(Icons.Rounded.East, contentDescription = null, tint = Tv.TextPrimary, modifier = Modifier.size(15.dp))
                        }
                    } else {
                        Text(key, style = Tv.Caption.copy(color = Tv.TextPrimary, fontSize = Tv.Caption.fontSize * 0.9f))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(action, style = Tv.Caption.copy(color = Tv.TextSecondary))
            }
        }
    }
}

/** Collects a flow from a service that may not be bound yet, with the same call shape either way. */
@Composable
fun <T> StateFlow<T>?.collectOr(default: T): T {
    val source = this ?: return default
    // collectAsState retains its last value until a new producer runs. A different
    // service/flow must start with its own current value in this composition frame.
    return key(source) { source.collectAsState().value }
}

/** A settings row: title + description on the left, value on the right; OK toggles / opens. */
@Composable
fun SettingRow(
    title: String,
    description: String?,
    value: String?,
    valueOn: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value }
    val shape = RoundedCornerShape((width * .009f).dp)
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (focused) Tv.SurfaceRaised else Tv.Background.copy(alpha = .45f), label = "rowBg")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(if (focused) 2.dp else 1.dp, if (focused) Tv.Focus else Tv.Stroke.copy(alpha = .55f), shape)
            .tvClickable(onClick) { focused = it }
            .padding(horizontal = (width * .014f).dp, vertical = (width * .009f).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Tv.Label.copy(fontSize = (width * .0148f).sp))
            if (!description.isNullOrEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(description, style = Tv.Caption.copy(fontSize = (width * .0125f).sp, lineHeight = (width * .0181f).sp))
            }
        }
        if (value != null) {
            Spacer(Modifier.width(16.dp))
            val valueShape = RoundedCornerShape(50)
            Text(value,
                modifier = Modifier.background(if (valueOn) Tv.AccentSoft else Tv.SurfaceRaised, valueShape)
                    .padding(horizontal = (width * .009f).dp, vertical = 4.dp),
                style = Tv.Label.copy(fontSize = (width * .013f).sp,
                    color = if (valueOn) Tv.Accent else Tv.TextSecondary),
            )
        }
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, buffered: Float = 0f) {
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF))) {
        if (buffered > 0f) {
            Box(Modifier.fillMaxWidth(buffered.coerceIn(0f, 1f)).height(6.dp).background(Color(0x40FFFFFF)))
        }
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Tv.Accent))
    }
}

@Composable
fun SectionPadding(content: @Composable () -> Unit) {
    Box(Modifier.padding(horizontal = 56.dp, vertical = 40.dp)) { content() }
}
