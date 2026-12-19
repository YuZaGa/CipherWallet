package com.cipherwallet.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Called on any user input (including soft-keyboard edits) so foreground auto-lock does not fire mid-typing. */
val LocalUserActivity = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
fun MicroText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Cw.Dim,
    fontSize: TextUnit = 8.sp,
    maxLines: Int = 2,
    textAlign: TextAlign? = null
) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        color = color,
        fontFamily = MonoFont,
        fontSize = fontSize,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.9.sp,
        lineHeight = (fontSize.value * 1.4f).sp,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign
    )
}

@Composable
fun DisplayText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Cw.Bone,
    fontSize: TextUnit = 36.sp,
    lineHeight: TextUnit? = null,
    textAlign: TextAlign? = null
) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        color = color,
        fontFamily = DisplayFont,
        fontWeight = HeavyWeight,
        fontSize = fontSize,
        lineHeight = lineHeight ?: (fontSize.value * 0.92f).sp,
        letterSpacing = (-0.4).sp,
        textAlign = textAlign
    )
}

enum class CwButtonStyle { Primary, Secondary, Danger }

@Composable
fun CwButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: CwButtonStyle = CwButtonStyle.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 44.dp,
    fontSize: TextUnit = 11.sp
) {
    val bg = when (style) {
        CwButtonStyle.Primary -> Cw.Bone
        CwButtonStyle.Secondary -> Color.Transparent
        CwButtonStyle.Danger -> Cw.DangerBg
    }
    val fg = when (style) {
        CwButtonStyle.Primary -> Cw.Ink
        CwButtonStyle.Secondary -> Cw.Bone
        CwButtonStyle.Danger -> Cw.Danger
    }
    val borderColor = when (style) {
        CwButtonStyle.Primary -> Cw.Bone
        CwButtonStyle.Secondary -> Cw.BoneDim
        CwButtonStyle.Danger -> Cw.Danger
    }
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.34f)
            .height(height)
            .background(bg, RectangleShape)
            .border(1.dp, borderColor, RectangleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text.uppercase(),
            color = fg,
            fontFamily = DisplayFont,
            fontWeight = HeavyWeight,
            fontSize = fontSize,
            letterSpacing = 1.1.sp,
            maxLines = 1
        )
    }
}

enum class CwTagStyle { Line, Bone, Sand, Ok, Danger }

@Composable
fun CwTag(
    text: String,
    modifier: Modifier = Modifier,
    style: CwTagStyle = CwTagStyle.Line,
    icon: ImageVector? = null
) {
    val bg = when (style) {
        CwTagStyle.Line -> Color.Transparent
        CwTagStyle.Bone -> Cw.Bone
        CwTagStyle.Sand -> Cw.SandBg
        CwTagStyle.Ok -> Cw.OkBg
        CwTagStyle.Danger -> Cw.DangerBg
    }
    val fg = when (style) {
        CwTagStyle.Line -> Cw.BoneDim
        CwTagStyle.Bone -> Cw.Ink
        CwTagStyle.Sand -> Cw.Sand
        CwTagStyle.Ok -> Cw.Ok
        CwTagStyle.Danger -> Cw.Danger
    }
    val border = when (style) {
        CwTagStyle.Line -> Cw.Line2
        CwTagStyle.Bone -> Cw.Bone
        CwTagStyle.Sand -> Cw.Sand.copy(alpha = 0.35f)
        CwTagStyle.Ok -> Cw.Ok.copy(alpha = 0.32f)
        CwTagStyle.Danger -> Cw.Danger.copy(alpha = 0.35f)
    }
    Row(
        modifier = modifier
            .background(bg, RectangleShape)
            .border(1.dp, border, RectangleShape)
            .padding(horizontal = 5.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(10.dp))
            Spacer(Modifier.width(3.dp))
        }
        Text(
            text = text.uppercase(),
            color = fg,
            fontFamily = MonoFont,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.7.sp,
            lineHeight = 9.sp,
            maxLines = 1
        )
    }
}

@Composable
fun CwChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val bg = if (selected) Cw.Bone else Color.Transparent
    val fg = if (selected) Cw.Ink else Cw.Muted
    val border = if (selected) Cw.Bone else Cw.Line
    Row(
        modifier = modifier
            .height(28.dp)
            .background(bg, RectangleShape)
            .border(1.dp, border, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = text.uppercase(),
            color = fg,
            fontFamily = MonoFont,
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            maxLines = 1
        )
    }
}

@Composable
fun CwField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    isError: Boolean = false,
    trailing: (@Composable () -> Unit)? = null
) {
    val userActivity = LocalUserActivity.current
    Column(modifier = modifier) {
        if (label != null) {
            MicroText(label, modifier = Modifier.padding(bottom = 5.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .background(Cw.Panel2, RectangleShape)
                .border(1.dp, if (isError) Cw.Danger else Cw.Line, RectangleShape)
                .padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = Cw.Dim,
                        fontSize = 13.sp,
                        fontFamily = DisplayFont,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = {
                        userActivity()
                        onValueChange(it)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = TextStyle(color = Cw.Bone, fontSize = 13.sp),
                    cursorBrush = SolidColor(Cw.Bone),
                    visualTransformation = visualTransformation,
                    keyboardOptions = keyboardOptions
                )
            }
            if (trailing != null) {
                Box(modifier = Modifier.height(42.dp), contentAlignment = Alignment.Center) {
                    trailing()
                }
            }
        }
    }
}

@Composable
fun CwSwitch(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.4f)
            .width(42.dp)
            .height(23.dp)
            .background(if (checked) Cw.Bone.copy(alpha = 0.1f) else Cw.Panel2, RectangleShape)
            .border(1.dp, if (checked) Cw.BoneDim else Cw.Line2, RectangleShape)
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(3.dp),
        horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(15.dp)
                .background(if (checked) Cw.Bone else Cw.Dim, RectangleShape)
        )
    }
}

@Composable
fun CwSegments(options: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
            .background(Cw.Panel, RectangleShape)
            .border(1.dp, Cw.Line, RectangleShape)
    ) {
        options.forEachIndexed { index, value ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (isSelected) Cw.Bone else Color.Transparent, RectangleShape)
                    .clickable { onSelect(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = value,
                    color = if (isSelected) Cw.Ink else Cw.Muted,
                    fontFamily = MonoFont,
                    fontSize = 8.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    letterSpacing = 0.5.sp
                )
            }
            if (index < options.lastIndex) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(Cw.Line))
            }
        }
    }
}

@Composable
fun CwIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    tint: Color = Cw.BoneDim
) {
    Box(
        modifier = modifier
            .size(size)
            .background(Cw.Panel, RectangleShape)
            .border(1.dp, Cw.Line, RectangleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size * 0.46f))
    }
}

@Composable
fun CwTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .background(Cw.Panel2, RectangleShape)
            .border(1.dp, Cw.Line2, RectangleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Cw.Bone, modifier = Modifier.size(size * 0.5f))
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(if (size > 30.dp) 7.dp else 5.dp)
                .background(Cw.Sand, RectangleShape)
        )
    }
}

@Composable
fun BrandMark(modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .background(Cw.Bone, RectangleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("C", color = Cw.Ink, fontFamily = DisplayFont, fontWeight = HeavyWeight, fontSize = 12.sp)
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = "CIPHERWALLET",
            color = Cw.Bone,
            fontFamily = DisplayFont,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 10.sp,
            letterSpacing = 1.4.sp
        )
    }
}

@Composable
fun PinCells(filled: Int, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(6) { index ->
            val on = index < filled
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .background(if (on) Cw.Bone else Cw.Panel, RectangleShape)
                    .border(1.dp, if (on) Cw.Bone else Cw.Line2, RectangleShape)
            )
        }
    }
}

@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onBio: (() -> Unit)? = null,
    bioEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val rows = listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9'))
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { digit ->
                    PinKey(onClick = { onDigit(digit) }) {
                        Text(
                            text = digit.toString(),
                            color = Cw.Bone,
                            fontFamily = DisplayFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 19.sp
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (onBio != null) {
                PinKey(onClick = onBio) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Outlined.Fingerprint,
                            contentDescription = null,
                            tint = if (bioEnabled) Cw.Sand else Cw.Dim,
                            modifier = Modifier.size(18.dp).alpha(if (bioEnabled) 1f else 0.45f)
                        )
                        Text(
                            "BIO",
                            color = if (bioEnabled) Cw.Sand else Cw.Dim,
                            fontFamily = MonoFont,
                            fontSize = 7.sp,
                            letterSpacing = 0.7.sp,
                            modifier = Modifier.alpha(if (bioEnabled) 1f else 0.45f)
                        )
                    }
                }
            } else {
                PinKey(onClick = {}) { Spacer(Modifier.size(1.dp)) }
            }
            PinKey(onClick = { onDigit('0') }) {
                Text(
                    text = "0",
                    color = Cw.Bone,
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 19.sp
                )
            }
            PinKey(onClick = onBackspace) {
                Icon(
                    Icons.Outlined.Backspace,
                    contentDescription = "Backspace",
                    tint = Cw.Muted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.PinKey(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .weight(1f)
            .height(44.dp)
            .background(Cw.Panel, RectangleShape)
            .border(1.dp, Cw.Line, RectangleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
fun CwSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.76f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line2, RectangleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(14.dp),
                content = content
            )
        }
    }
}

@Composable
fun CwBottomNav(
    active: String,
    onVault: () -> Unit,
    onEmergency: () -> Unit,
    onSettings: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(Cw.Ink)) {
        HorizontalDivider(color = Cw.Line, thickness = 1.dp)
        Row(modifier = Modifier.fillMaxWidth().height(58.dp)) {
            BottomNavItem("Vault", Icons.Outlined.Lock, active == "vault", onVault)
            BottomNavItem("Emergency", Icons.Outlined.Warning, active == "emergency", onEmergency)
            BottomNavItem("Settings", Icons.Outlined.Settings, active == "settings", onSettings)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BottomNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val color = if (selected) Cw.Bone else Cw.Dim
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(2.dp)
                .background(if (selected) Cw.Bone else Color.Transparent, RectangleShape)
        )
        Spacer(Modifier.height(8.dp))
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(19.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            text = label.uppercase(),
            color = color,
            fontFamily = MonoFont,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp
        )
    }
}

