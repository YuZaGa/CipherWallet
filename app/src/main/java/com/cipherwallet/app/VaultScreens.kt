package com.cipherwallet.app

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contactless
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private fun cardBrush(theme: String): Brush = when (theme) {
    "platinum" -> Brush.linearGradient(
        listOf(Color(0xFFF7F4EA), Color(0xFFDCD7C7), Color(0xFFA6A092))
    )
    "matte" -> Brush.linearGradient(
        listOf(Color(0xFF2D2C26), Color(0xFF161612), Color(0xFF0B0B09))
    )
    else -> Brush.linearGradient(
        listOf(Color(0xFF3D3C35), Color(0xFF1C1C18), Color(0xFF0E0E0C))
    )
}

private fun cardFg(theme: String): Color =
    if (theme == "platinum") Color(0xFF11110E) else Cw.Bone

private fun cardBorder(theme: String): Color = when (theme) {
    "platinum" -> Color(0xFFFFFDF5)
    "matte" -> Color(0xFF3A3931)
    else -> Color(0xFF4B493F)
}

private fun themeKicker(theme: String): String = when (theme) {
    "platinum" -> "PREMIUM PLATINUM"
    "matte" -> "INFINITE PRIVILEGE"
    else -> "WORLD ELITE"
}

fun copySensitive(context: Context, text: String) {
    try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("CipherWallet", text)
        if (Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    cm.clearPrimaryClip()
                } else {
                    cm.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            } catch (_: Exception) {
            }
        }, 15_000L)
    } catch (_: Exception) {
    }
}

fun pad2(value: Int): String = String.format(Locale.US, "%02d", value)
private fun money(value: Double): String = String.format(Locale.US, "$%,.2f", value)

/* ============================================================
   Vault dashboard
   ============================================================ */

@Composable
fun VaultScreen(
    items: List<VaultItem>,
    compromised: Set<String>,
    autoLock: String,
    onOpenDetail: (String) -> Unit,
    onOpenAdd: () -> Unit,
    onOpenBackup: () -> Unit,
    onLock: () -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    val cards = items.filter { it.isCard }
    val records = items.filter { !it.isCard }
    val dues = cards.filter { it.dueDay.isNotEmpty() && !it.paid }
    val visible = items.filter {
        filter == "ALL" || (if (filter == "CARDS") it.isCard else !it.isCard)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp, bottom = 92.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandMark()
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CwIconButton(Icons.Outlined.Download, "Backup", onOpenBackup, size = 30.dp)
                CwIconButton(Icons.Outlined.Lock, "Lock vault", onLock, size = 30.dp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                MicroText("Your private vault")
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    DisplayText("Vault", fontSize = 37.sp)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "/ ${pad2(items.size)}",
                        color = Cw.Muted,
                        fontFamily = MonoFont,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .padding(bottom = 2.dp)
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line, RectangleShape)
                    .padding(horizontal = 7.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = Cw.Sand, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Column {
                    Text("ONLY YOU", color = Cw.Bone, fontFamily = MonoFont, fontSize = 7.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
                    MicroText("On device", fontSize = 6.5.sp)
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Cw.Panel, RectangleShape)
                .border(1.dp, Cw.Line, RectangleShape)
                .padding(horizontal = 9.dp, vertical = 8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MicroText("Protection", color = Cw.BoneDim, fontSize = 7.sp)
                MicroText("Auto-lock $autoLock", fontSize = 7.sp)
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(12) { index ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .background(if (index < 10) Cw.Bone else Cw.Sand, RectangleShape)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(Cw.Panel, RectangleShape)
                .border(1.dp, Cw.Line, RectangleShape)
        ) {
            StatCell("Cards", pad2(cards.size), Modifier.weight(1f))
            Box(Modifier.width(1.dp).fillMaxHeight().background(Cw.Line))
            StatCell("Records", pad2(records.size), Modifier.weight(1f))
            Box(Modifier.width(1.dp).fillMaxHeight().background(Cw.Line))
            StatCell("Due", pad2(dues.size), Modifier.weight(1f), if (dues.isNotEmpty()) Cw.Sand else Cw.Bone)
            Box(Modifier.width(1.dp).fillMaxHeight().background(Cw.Line))
            StatCell("Status", "Private", Modifier.weight(1f))
        }

        SectionHeader("Upcoming dues", "7 day window")
        if (dues.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Cw.Line2, RectangleShape)
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                MicroText("All clear — no dues in the next 7 days")
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                dues.forEach { item -> DueCard(item, onOpenDetail) }
            }
        }

        SectionHeader("Your vault", "${pad2(visible.size)} shown")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 9.dp)) {
            listOf("ALL" to "All", "CARDS" to "Cards", "RECORDS" to "Records").forEach { (key, label) ->
                CwChip(label, selected = filter == key, onClick = { filter = key })
            }
        }

        if (items.isEmpty()) {
            EmptyPanel(
                title = "Vault is empty",
                body = "Add your first card or secure note. It stays private on this device.",
                actionLabel = "Add first item",
                onAction = onOpenAdd
            )
        } else if (visible.isEmpty()) {
            EmptyPanel(
                title = "Nothing here",
                body = "No items match this filter.",
                actionLabel = "Show all items",
                onAction = { filter = "ALL" }
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                visible.forEach { item ->
                    VaultRow(item, compromised.contains(item.id)) { onOpenDetail(item.id) }
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Cw.Bone) {
    Column(modifier = modifier.padding(horizontal = 7.dp, vertical = 7.dp)) {
        MicroText(label, fontSize = 6.5.sp)
        Spacer(Modifier.height(3.dp))
        Text(
            text = value.uppercase(),
            color = valueColor,
            fontFamily = MonoFont,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun SectionHeader(title: String, meta: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 15.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            color = Cw.Muted,
            fontFamily = MonoFont,
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp
        )
        MicroText(meta, fontSize = 7.sp)
    }
}

@Composable
private fun DueCard(item: VaultItem, onOpenDetail: (String) -> Unit) {
    val urgency = item.urgency.ifBlank { "UPCOMING" }
    Row(
        modifier = Modifier
            .width(184.dp)
            .height(IntrinsicSize.Min)
            .background(Cw.Panel, RectangleShape)
            .border(1.dp, Cw.Line, RectangleShape)
            .clickable { onOpenDetail(item.id) }
    ) {
        if (urgency == "DUE TODAY") {
            Box(Modifier.width(2.dp).fillMaxHeight().background(Cw.Sand))
        }
        Column(modifier = Modifier.weight(1f).padding(9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CwTag(urgency, style = if (urgency == "DUE TODAY") CwTagStyle.Bone else CwTagStyle.Line)
                Icon(Icons.Outlined.Schedule, contentDescription = null, tint = Cw.Muted, modifier = Modifier.size(12.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = item.title,
                color = Cw.Muted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            if (item.amount > 0.0) {
                Text(
                    text = money(item.amount),
                    color = Cw.Bone,
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 19.sp
                )
            } else {
                Text(
                    text = "Due day ${item.dueDay}",
                    color = Cw.Sand,
                    fontFamily = MonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(7.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Cw.Panel3, RectangleShape)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((item.progress.coerceIn(8, 100)) / 100f)
                        .fillMaxHeight()
                        .background(Cw.Sand, RectangleShape)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MicroText("Bill day ${item.billDay.ifBlank { "—" }} · ${item.windowLabel}", fontSize = 6.5.sp, maxLines = 1)
                Icon(Icons.Outlined.KeyboardArrowRight, contentDescription = null, tint = Cw.Dim, modifier = Modifier.size(11.dp))
            }
        }
    }
}

@Composable
fun VaultThumb(item: VaultItem) {
    if (item.isCard) {
        Box(
            modifier = Modifier
                .size(55.dp, 36.dp)
                .clip(RectangleShape)
                .background(cardBrush(item.theme), RectangleShape)
                .border(1.dp, cardBorder(item.theme), RectangleShape)
                .padding(4.dp),
            contentAlignment = Alignment.BottomStart
        ) {
            Text(
                text = item.network.uppercase(),
                color = cardFg(item.theme),
                fontFamily = MonoFont,
                fontSize = 6.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(55.dp, 36.dp)
                .background(Cw.Panel2, RectangleShape)
                .border(1.dp, Cw.Line, RectangleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (item.category == "ID") Icons.Outlined.Badge else Icons.Outlined.Notes,
                contentDescription = null,
                tint = Cw.Muted,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun VaultRow(item: VaultItem, isCompromised: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Cw.Panel, RectangleShape)
            .border(1.dp, Cw.Line, RectangleShape)
            .clickable(onClick = onClick)
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        VaultThumb(item)
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = Cw.Bone,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = if (item.isCard) "${item.bank} · •••• ${item.last4}" else "${item.fields.size} fields",
                color = Cw.Muted,
                fontFamily = MonoFont,
                fontSize = 7.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(5.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (item.isCard) {
                    CwTag("Card")
                    if (isCompromised) {
                        CwTag("Compromised", style = CwTagStyle.Danger)
                    } else if (item.paid) {
                        CwTag("Paid", style = CwTagStyle.Ok)
                    } else if (item.dueDay.isNotEmpty()) {
                        CwTag("Due ${item.dueDay}", style = CwTagStyle.Sand)
                    }
                } else {
                    CwTag(item.category)
                }
            }
        }
        Icon(Icons.Outlined.KeyboardArrowRight, contentDescription = null, tint = Cw.Dim, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun EmptyPanel(title: String, body: String, actionLabel: String, onAction: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Cw.Panel, RectangleShape)
            .border(1.dp, Cw.Line2, RectangleShape)
            .padding(horizontal = 14.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DisplayText(title, fontSize = 17.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, color = Cw.Muted, fontSize = 11.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        CwButton(actionLabel, onAction, height = 36.dp, fontSize = 9.sp)
    }
}

/* ============================================================
   Detail — card + record
   ============================================================ */

@Composable
fun DetailScreen(
    viewModel: VaultViewModel,
    item: VaultItem,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var flipped by remember(item.id) { mutableStateOf(false) }
    var revealNumber by remember(item.id) { mutableStateOf(false) }
    var revealCvv by remember(item.id) { mutableStateOf(false) }
    var revealPin by remember(item.id) { mutableStateOf(false) }
    var cvvHeld by remember(item.id) { mutableStateOf(false) }
    var revealedFields by remember(item.id) { mutableStateOf(emptySet<Int>()) }
    var showDelete by remember(item.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp, bottom = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CwIconButton(Icons.Outlined.KeyboardArrowLeft, "Back", onBack, size = 30.dp)
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ITEM DETAIL",
                    color = Cw.Bone,
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.1.sp
                )
                Spacer(Modifier.width(7.dp))
                CwTag(item.category)
            }
            Spacer(Modifier.width(30.dp))
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = Cw.Line, thickness = 1.dp)
        Spacer(Modifier.height(12.dp))

        if (item.isCard) {
            val rotation by animateFloatAsState(
                targetValue = if (flipped) 180f else 0f,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 300f),
                label = "cardFlip"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.586f)
                    .graphicsLayer {
                        rotationY = rotation
                        cameraDistance = 12f * density
                    }
                    .clickable { flipped = !flipped }
            ) {
                if (rotation <= 90f) {
                    CardFront(item)
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationY = 180f }
                    ) {
                        CardBack(
                            item = item,
                            cvvHeld = cvvHeld,
                            onCvvHeld = { held -> cvvHeld = held }
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, tint = Cw.Dim, modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(4.dp))
                    MicroText("Tap card to flip", fontSize = 6.5.sp)
                }
                MicroText("Hold CVV on back", fontSize = 6.5.sp)
            }
            Spacer(Modifier.height(10.dp))

            val urgency = item.urgency.ifBlank { "UPCOMING" }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line, RectangleShape)
                    .padding(horizontal = 9.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    MicroText("Billing cycle")
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (item.dueDay.isNotEmpty()) {
                            "Due day ${item.dueDay}" + (if (item.billDay.isNotEmpty()) " · Bill day ${item.billDay}" else "")
                        } else {
                            "Not tracked for this card"
                        },
                        color = Cw.Bone,
                        fontFamily = MonoFont,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                when {
                    item.paid -> CwTag("Paid", style = CwTagStyle.Ok, icon = Icons.Outlined.Check)
                    item.dueDay.isNotEmpty() -> CwTag(urgency, style = CwTagStyle.Sand)
                    else -> CwTag("No cycle")
                }
            }
            Spacer(Modifier.height(14.dp))

            MicroText("Card information", color = Cw.Muted, fontSize = 8.sp, modifier = Modifier.padding(bottom = 7.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line, RectangleShape)
            ) {
                val numberText = if (revealNumber) item.number.chunked(4).joinToString(" ") else "•••• •••• •••• ${item.last4}"
                InfoRow(
                    icon = Icons.Outlined.CreditCard,
                    label = "Card number",
                    value = numberText,
                    actions = {
                        MiniIconButton(
                            icon = if (revealNumber) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            description = "Reveal card number",
                            onClick = { revealNumber = !revealNumber }
                        )
                        Spacer(Modifier.width(4.dp))
                        MiniIconButton(
                            icon = Icons.Outlined.ContentCopy,
                            description = "Copy card number",
                            onClick = {
                                copySensitive(context, item.number.filter { it.isDigit() })
                                viewModel.showMessage("Card number copied")
                            }
                        )
                    }
                )
                HorizontalDivider(color = Cw.Line, thickness = 1.dp)
                InfoRow(
                    icon = Icons.Outlined.Badge,
                    label = "Card holder",
                    value = item.holder.uppercase()
                )
                HorizontalDivider(color = Cw.Line, thickness = 1.dp)
                InfoRow(
                    icon = Icons.Outlined.Schedule,
                    label = "Expires",
                    value = item.expiry
                )
                HorizontalDivider(color = Cw.Line, thickness = 1.dp)
                InfoRow(
                    icon = Icons.Outlined.Lock,
                    label = "CVV",
                    value = if (revealCvv) item.cvv else "•••",
                    actions = {
                        MiniIconButton(
                            icon = if (revealCvv) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            description = "Reveal CVV",
                            onClick = { revealCvv = !revealCvv }
                        )
                    }
                )
                HorizontalDivider(color = Cw.Line, thickness = 1.dp)
                InfoRow(
                    icon = Icons.Outlined.Lock,
                    label = "ATM PIN",
                    value = if (revealPin) item.pin else "••••",
                    actions = {
                        MiniIconButton(
                            icon = if (revealPin) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            description = "Reveal ATM PIN",
                            onClick = { revealPin = !revealPin }
                        )
                    }
                )
            }
            Spacer(Modifier.height(13.dp))
            MicroText("Notes", color = Cw.Muted, fontSize = 8.sp, modifier = Modifier.padding(bottom = 7.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line, RectangleShape)
                    .padding(11.dp)
            ) {
                MicroText("Billing address")
                Spacer(Modifier.height(4.dp))
                Text(item.address, color = Cw.BoneDim, fontSize = 11.sp, lineHeight = 16.sp)
                HorizontalDivider(color = Cw.Line, thickness = 1.dp, modifier = Modifier.padding(vertical = 10.dp))
                MicroText("Additional info")
                Spacer(Modifier.height(4.dp))
                Text(item.notes, color = Cw.BoneDim, fontSize = 11.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.height(13.dp))
            if (item.dueDay.isNotEmpty()) {
                if (item.paid) {
                    CwButton(
                        text = "Paid in full",
                        onClick = {},
                        modifier = Modifier.fillMaxWidth(),
                        enabled = false,
                        icon = Icons.Outlined.Check
                    )
                } else {
                    CwButton(
                        text = "Mark as paid",
                        onClick = { viewModel.markPaid(item.id) },
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Outlined.Check
                    )
                }
                Spacer(Modifier.height(8.dp))
                CwButton(
                    text = "Copy number",
                    onClick = {
                        copySensitive(context, item.number.filter { it.isDigit() })
                        viewModel.showMessage("Card number copied")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    style = CwButtonStyle.Secondary,
                    icon = Icons.Outlined.ContentCopy
                )
            } else {
                CwButton(
                    text = "Copy card number",
                    onClick = {
                        copySensitive(context, item.number.filter { it.isDigit() })
                        viewModel.showMessage("Card number copied")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Outlined.ContentCopy
                )
            }
            Spacer(Modifier.height(6.dp))
            DangerLink("Delete item", Icons.Outlined.Delete) { showDelete = true }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line, RectangleShape)
                    .padding(11.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (item.category == "ID") Icons.Outlined.Badge else Icons.Outlined.Notes,
                        contentDescription = null,
                        tint = Cw.Dim,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    MicroText("Secure ${if (item.category == "ID") "ID" else "note"}")
                }
                Spacer(Modifier.height(5.dp))
                DisplayText(item.title, fontSize = 26.sp)
                Spacer(Modifier.height(7.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    CwTag(item.category)
                    CwTag("${item.fields.size} fields")
                }
            }
            Spacer(Modifier.height(14.dp))
            MicroText("Fields", color = Cw.Muted, fontSize = 8.sp, modifier = Modifier.padding(bottom = 7.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line, RectangleShape)
            ) {
                item.fields.forEachIndexed { index, field ->
                    if (index > 0) HorizontalDivider(color = Cw.Line, thickness = 1.dp)
                    val revealed = revealedFields.contains(index)
                    val shown = if (field.type == "SECRET" && !revealed) "••••••••" else field.value.ifBlank { "—" }
                    InfoRow(
                        icon = if (field.type == "MULTILINE") Icons.Outlined.Notes else Icons.Outlined.Lock,
                        label = field.label.ifBlank { "Field" },
                        value = shown,
                        actions = {
                            if (field.type == "SECRET") {
                                MiniIconButton(
                                    icon = if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    description = "Reveal field",
                                    onClick = {
                                        revealedFields = if (revealed) revealedFields - index else revealedFields + index
                                    }
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            MiniIconButton(
                                icon = Icons.Outlined.ContentCopy,
                                description = "Copy field",
                                onClick = {
                                    copySensitive(context, field.value)
                                    viewModel.showMessage("Field copied")
                                }
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(13.dp))
            MicroText("Notes", color = Cw.Muted, fontSize = 8.sp, modifier = Modifier.padding(bottom = 7.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line, RectangleShape)
                    .padding(11.dp)
            ) {
                Text(item.notes.ifBlank { "No additional notes." }, color = Cw.BoneDim, fontSize = 11.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.height(13.dp))
            CwButton(
                text = "Back to vault",
                onClick = onBack,
                modifier = Modifier.fillMaxWidth(),
                style = CwButtonStyle.Secondary,
                icon = Icons.Outlined.KeyboardArrowLeft
            )
            Spacer(Modifier.height(6.dp))
            DangerLink("Delete item", Icons.Outlined.Delete) { showDelete = true }
        }
    }

    if (showDelete) {
        CwSheet(onDismiss = { showDelete = false }) {
            MicroText("Remove item")
            Spacer(Modifier.height(5.dp))
            DisplayText("Delete item?", fontSize = 21.sp)
            Spacer(Modifier.height(7.dp))
            Text(
                text = "“${item.title}” will be removed from this device. Save a backup first if you might need it.",
                color = Cw.BoneDim,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                CwButton("Cancel", { showDelete = false }, modifier = Modifier.weight(1f), style = CwButtonStyle.Secondary, height = 40.dp, fontSize = 9.sp)
                CwButton("Delete", {
                    showDelete = false
                    viewModel.deleteItem(item.id)
                }, modifier = Modifier.weight(1f), style = CwButtonStyle.Danger, height = 40.dp, fontSize = 9.sp, icon = Icons.Outlined.Delete)
            }
        }
    }
}

@Composable
private fun CardFront(item: VaultItem) {
    val fg = cardFg(item.theme)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RectangleShape)
            .background(cardBrush(item.theme), RectangleShape)
            .border(1.dp, cardBorder(item.theme), RectangleShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column {
                Text(
                    text = themeKicker(item.theme),
                    color = fg.copy(alpha = 0.58f),
                    fontFamily = MonoFont,
                    fontSize = 6.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.3.sp
                )
                Spacer(Modifier.height(5.dp))
                Icon(
                    Icons.Outlined.Contactless,
                    contentDescription = null,
                    tint = fg.copy(alpha = 0.62f),
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = item.network.uppercase(),
                color = fg,
                fontFamily = DisplayFont,
                fontWeight = HeavyWeight,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .size(31.dp, 21.dp)
                .border(1.dp, fg.copy(alpha = 0.48f), RectangleShape)
                .padding(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, fg.copy(alpha = 0.48f), RectangleShape)
            )
        }
        Column {
            MicroText("Card holder", color = fg.copy(alpha = 0.55f), fontSize = 6.sp, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.holder.uppercase(),
                color = fg,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "•••• •••• •••• ${item.last4}",
                    color = fg,
                    fontFamily = MonoFont,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.4.sp,
                    maxLines = 1
                )
                Text(
                    text = item.expiry,
                    color = fg.copy(alpha = 0.8f),
                    fontFamily = MonoFont,
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun CardBack(item: VaultItem, cvvHeld: Boolean, onCvvHeld: (Boolean) -> Unit) {
    val fg = cardFg(item.theme)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RectangleShape)
            .background(cardBrush(item.theme), RectangleShape)
            .border(1.dp, cardBorder(item.theme), RectangleShape)
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(Color(0xFF050504), RectangleShape)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp)
                .padding(top = 10.dp, bottom = 11.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .background(Cw.Bone.copy(alpha = 0.86f), RectangleShape)
                    .padding(horizontal = 7.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "SIGNATURE",
                    color = Cw.Ink.copy(alpha = 0.56f),
                    fontFamily = MonoFont,
                    fontSize = 6.sp,
                    letterSpacing = 1.sp
                )
            }
            Spacer(Modifier.height(7.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .height(28.dp)
                        .background(Cw.Bone, RectangleShape)
                        .border(1.dp, Cw.Ink, RectangleShape)
                        .pointerInput(item.id) {
                            detectTapGestures(
                                onPress = {
                                    onCvvHeld(true)
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        onCvvHeld(false)
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (cvvHeld) item.cvv else "***",
                        color = Cw.Ink,
                        fontFamily = MonoFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                MicroText("Hold CVV to reveal", color = fg.copy(alpha = 0.55f), fontSize = 6.sp)
            }
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(item.bank, color = fg.copy(alpha = 0.58f), fontFamily = MonoFont, fontSize = 6.5.sp, maxLines = 1)
                Text(item.phone, color = fg.copy(alpha = 0.58f), fontFamily = MonoFont, fontSize = 6.5.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(Cw.Panel2, RectangleShape)
                .border(1.dp, Cw.Line, RectangleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Cw.Muted, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            MicroText(label, fontSize = 6.5.sp)
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                color = Cw.Bone,
                fontFamily = MonoFont,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (actions != null) {
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

@Composable
private fun MiniIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .background(Cw.Panel2, RectangleShape)
            .border(1.dp, Cw.Line, RectangleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = Cw.Muted, modifier = Modifier.size(13.dp))
    }
}

@Composable
private fun DangerLink(text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Cw.Danger, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(5.dp))
        Text(
            text = text.uppercase(),
            color = Cw.Danger,
            fontFamily = MonoFont,
            fontSize = 8.sp,
            letterSpacing = 0.7.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/* ============================================================
   Add / build item
   ============================================================ */

private data class DraftField(val label: String, val value: String, val type: String)

private data class Draft(
    val category: String = "CARD",
    val title: String = "",
    val billing: Boolean = false,
    val billDay: String = "",
    val dueDay: String = "",
    val fields: List<DraftField> = emptyList()
)

private fun draftPreset(category: String): List<DraftField> = when (category) {
    "NOTE" -> listOf(DraftField("Note", "", "MULTILINE"))
    "ID" -> listOf(DraftField("ID Number", "", "SECRET"), DraftField("Expiry", "", "TEXT"))
    else -> listOf(
        DraftField("Card Number", "", "SECRET"),
        DraftField("Card Holder", "", "TEXT"),
        DraftField("Expiry", "", "TEXT")
    )
}

private fun newDraft(category: String = "CARD"): Draft =
    Draft(category = category, fields = draftPreset(category))

private fun fieldValue(fields: List<VaultField>, pattern: Regex): String =
    fields.firstOrNull { pattern.containsMatchIn(it.label) }?.value?.trim().orEmpty()

@Composable
fun AddScreen(viewModel: VaultViewModel, onBack: () -> Unit) {
    var draft by remember { mutableStateOf(newDraft("CARD")) }
    var titleError by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp, bottom = 24.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CwIconButton(Icons.Outlined.KeyboardArrowLeft, "Back", onBack, size = 30.dp)
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NEW ITEM",
                    color = Cw.Bone,
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.1.sp
                )
                Spacer(Modifier.width(7.dp))
                CwTag("Unsaved")
            }
            Spacer(Modifier.width(30.dp))
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = Cw.Line, thickness = 1.dp)
        Spacer(Modifier.height(12.dp))

        MicroText("Identity", color = Cw.Muted, fontSize = 8.sp, modifier = Modifier.padding(bottom = 7.dp))
        CwField(
            value = draft.title,
            onValueChange = {
                draft = draft.copy(title = it)
                titleError = false
            },
            label = "Item title",
            placeholder = "e.g. Amex Platinum",
            isError = titleError,
            modifier = Modifier.fillMaxWidth()
        )
        if (titleError) {
            Spacer(Modifier.height(4.dp))
            Text("Title is required", color = Cw.Danger, fontFamily = MonoFont, fontSize = 8.sp, letterSpacing = 0.6.sp)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                Triple("CARD", "Card", Icons.Outlined.CreditCard),
                Triple("NOTE", "Note", Icons.Outlined.Notes),
                Triple("ID", "ID", Icons.Outlined.Badge)
            ).forEach { (cat, label, icon) ->
                CwChip(
                    text = label,
                    selected = draft.category == cat,
                    onClick = {
                        if (draft.category != cat) {
                            draft = draft.copy(
                                category = cat,
                                fields = draftPreset(cat),
                                billing = if (cat == "CARD") draft.billing else false
                            )
                        }
                    },
                    icon = icon
                )
            }
        }
        Spacer(Modifier.height(11.dp))

        if (draft.category == "CARD") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line, RectangleShape)
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "TRACK BILLING CYCLE",
                            color = Cw.BoneDim,
                            fontFamily = MonoFont,
                            fontSize = 7.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        )
                        Spacer(Modifier.height(3.dp))
                        MicroText("Shows in upcoming dues")
                    }
                    Spacer(Modifier.width(10.dp))
                    CwSwitch(
                        checked = draft.billing,
                        onChange = { draft = draft.copy(billing = it) }
                    )
                }
                if (draft.billing) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CwField(
                            value = draft.billDay,
                            onValueChange = { value ->
                                draft = draft.copy(billDay = value.filter { it.isDigit() }.take(2))
                            },
                            label = "Bill day (1–31)",
                            placeholder = "12",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        CwField(
                            value = draft.dueDay,
                            onValueChange = { value ->
                                draft = draft.copy(dueDay = value.filter { it.isDigit() }.take(2))
                            },
                            label = "Due day (1–31)",
                            placeholder = "05",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MicroText("Data fields", color = Cw.Muted, fontSize = 8.sp)
            MicroText("${pad2(draft.fields.size)} fields")
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            draft.fields.forEachIndexed { index, field ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Cw.Panel, RectangleShape)
                        .border(1.dp, Cw.Line, RectangleShape)
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CwTag(
                            when (field.type) {
                                "MULTILINE" -> "Note"
                                "SECRET" -> "Secret"
                                else -> "Text"
                            },
                            style = CwTagStyle.Sand
                        )
                        CwIconButton(
                            icon = Icons.Outlined.Close,
                            contentDescription = "Remove field",
                            onClick = {
                                draft = draft.copy(fields = draft.fields.filterIndexed { i, _ -> i != index })
                            },
                            size = 24.dp,
                            tint = Cw.Muted
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    CwField(
                        value = field.label,
                        onValueChange = { value ->
                            draft = draft.copy(
                                fields = draft.fields.mapIndexed { i, f -> if (i == index) f.copy(label = value) else f }
                            )
                        },
                        label = "Label",
                        placeholder = "e.g. Card Number",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    CwField(
                        value = field.value,
                        onValueChange = { value ->
                            draft = draft.copy(
                                fields = draft.fields.mapIndexed { i, f -> if (i == index) f.copy(value = value) else f }
                            )
                        },
                        label = "Value",
                        placeholder = if (field.type == "SECRET") "••••••••" else "Type a value",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            CwButton(
                "+ Text",
                { draft = draft.copy(fields = draft.fields + DraftField("", "", "TEXT")) },
                modifier = Modifier.weight(1f),
                style = CwButtonStyle.Secondary,
                height = 36.dp,
                fontSize = 8.sp
            )
            CwButton(
                "+ Secret",
                { draft = draft.copy(fields = draft.fields + DraftField("", "", "SECRET")) },
                modifier = Modifier.weight(1f),
                style = CwButtonStyle.Secondary,
                height = 36.dp,
                fontSize = 8.sp
            )
            CwButton(
                "+ Note",
                { draft = draft.copy(fields = draft.fields + DraftField("", "", "MULTILINE")) },
                modifier = Modifier.weight(1f),
                style = CwButtonStyle.Secondary,
                height = 36.dp,
                fontSize = 8.sp
            )
        }
        Spacer(Modifier.height(14.dp))
        CwButton(
            text = "Save to vault",
            onClick = {
                val title = draft.title.trim()
                if (title.isEmpty()) {
                    titleError = true
                    viewModel.showMessage("Title is required")
                } else {
                    val fields = draft.fields
                        .map { VaultField(it.label.trim(), it.value.trim(), it.type) }
                        .filter { it.label.isNotEmpty() || it.value.isNotEmpty() }
                        .map { if (it.label.isEmpty()) it.copy(label = "Field") else it }
                    val now = System.currentTimeMillis()
                    val id = "item-$now"
                    val item: VaultItem = if (draft.category == "CARD") {
                        var raw = fieldValue(fields, Regex("number|card", RegexOption.IGNORE_CASE)).filter { it.isDigit() }
                        if (raw.isEmpty()) raw = "4111111111110000"
                        if (raw.length < 4) raw = raw.padEnd(4, '0')
                        val network = fieldValue(fields, Regex("network|type", RegexOption.IGNORE_CASE)).ifBlank {
                            when (raw.firstOrNull()) {
                                '3' -> "AMEX"
                                '5' -> "MASTERCARD"
                                else -> "VISA"
                            }
                        }.uppercase()
                        val holder = fieldValue(fields, Regex("holder|name", RegexOption.IGNORE_CASE))
                            .ifBlank { "Card Holder" }.uppercase()
                        val expiry = fieldValue(fields, Regex("expir|valid", RegexOption.IGNORE_CASE)).ifBlank { "12/29" }
                        val cvv = fieldValue(fields, Regex("cvv|cvc", RegexOption.IGNORE_CASE)).ifBlank { "123" }
                        val pin = fieldValue(fields, Regex("\\bpin\\b", RegexOption.IGNORE_CASE)).ifBlank { "••••" }
                        val bank = fieldValue(fields, Regex("bank|issuer", RegexOption.IGNORE_CASE)).ifBlank { "Personal Bank" }
                        val dueRaw = draft.dueDay.trim()
                        val billRaw = draft.billDay.trim()
                        val hasDue = draft.billing && Regex("^\\d{1,2}$").matches(dueRaw)
                        val dueDay = if (hasDue) pad2((dueRaw.toIntOrNull() ?: 1).coerceIn(1, 31)) else ""
                        val billDay = if (draft.billing && Regex("^\\d{1,2}$").matches(billRaw)) {
                            pad2((billRaw.toIntOrNull() ?: 1).coerceIn(1, 31))
                        } else ""
                        val themes = listOf("platinum", "matte", "deep")
                        VaultItem(
                            id = id,
                            type = "card",
                            category = "CARD",
                            title = title,
                            network = network,
                            number = raw,
                            holder = holder,
                            expiry = expiry,
                            cvv = cvv,
                            pin = pin,
                            bank = bank,
                            phone = "+1 800 555 0199",
                            theme = themes[viewModel.items.size % themes.size],
                            billDay = billDay,
                            dueDay = dueDay,
                            amount = 0.0,
                            urgency = "UPCOMING",
                            progress = 35,
                            windowLabel = if (dueDay.isNotEmpty()) "Due day $dueDay" else "",
                            notes = fieldValue(fields, Regex("note", RegexOption.IGNORE_CASE)).ifBlank { "No additional notes." },
                            address = fieldValue(fields, Regex("address", RegexOption.IGNORE_CASE)).ifBlank { "—" },
                            createdAt = now
                        )
                    } else {
                        VaultItem(
                            id = id,
                            type = "record",
                            category = draft.category,
                            title = title,
                            fields = fields,
                            notes = fields.firstOrNull { it.type == "MULTILINE" }?.value?.ifBlank { "No additional notes." }
                                ?: "No additional notes.",
                            createdAt = now
                        )
                    }
                    viewModel.addItem(item)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Outlined.Lock
        )
    }
}

