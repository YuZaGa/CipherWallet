package com.cipherwallet.app

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate

private fun readCapped(input: InputStream, maxBytes: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/* ============================================================
   Backup & recovery
   ============================================================ */

private data class Strength(val score: Int, val label: String)

private fun strengthInfo(pass: String): Strength {
    var score = pass.length * 5
    if (pass.any { it.isUpperCase() }) score += 10
    if (pass.any { it.isDigit() }) score += 10
    if (pass.any { !it.isLetterOrDigit() }) score += 15
    score = score.coerceAtMost(100)
    val label = when {
        score < 40 -> "Weak"
        score < 80 -> "Good"
        else -> "Strong"
    }
    return Strength(score, label)
}

@Composable
fun BackupScreen(viewModel: VaultViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<ByteArray?>(null) }
    var pendingRestore by remember { mutableStateOf<ByteArray?>(null) }
    var showRestoreSheet by remember { mutableStateOf(false) }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        viewModel.pickerOpen = false
        val bytes = pendingExport
        pendingExport = null
        if (uri != null && bytes != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                viewModel.recordBackup(LocalDate.now().toString())
                viewModel.showMessage("Backup saved")
            } catch (_: Exception) {
                viewModel.showMessage("Couldn't save the backup")
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        viewModel.pickerOpen = false
        if (uri != null) {
            scope.launch {
                busy = true
                val bytes = try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { readCapped(it, BackupCrypto.MAX_BACKUP_BYTES) }
                    }
                } catch (_: Exception) {
                    null
                }
                val valid = bytes != null && viewModel.validateBackup(bytes, password)
                busy = false
                if (bytes != null && valid) {
                    pendingRestore = bytes
                    showRestoreSheet = true
                } else {
                    note = "Couldn't open that backup. Check the password and try again."
                    viewModel.showMessage("Wrong password or invalid backup")
                }
            }
        }
    }

    fun startExport() {
        if (busy) return
        if (password.isBlank()) {
            viewModel.showMessage("Enter a backup password first")
            return
        }
        BackupCrypto.passwordProblem(password)?.let { problem ->
            viewModel.showMessage(problem)
            return
        }
        scope.launch {
            busy = true
            val bytes = viewModel.createBackupBytes(password)
            busy = false
            if (bytes == null) {
                viewModel.showMessage("Couldn't create the backup")
            } else {
                pendingExport = bytes
                viewModel.pickerOpen = true
                createLauncher.launch("cipherwallet-${LocalDate.now()}.cwv")
            }
        }
    }

    fun startRestore() {
        if (busy) return
        if (password.isBlank()) {
            viewModel.showMessage("Enter the backup password first")
            return
        }
        note = null
        viewModel.pickerOpen = true
        openLauncher.launch(arrayOf("*/*"))
    }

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
                    text = "BACKUP & RECOVERY",
                    color = Cw.Bone,
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.1.sp
                )
            }
            Spacer(Modifier.width(30.dp))
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = Cw.Line, thickness = 1.dp)
        Spacer(Modifier.height(14.dp))

        CwTile(icon = Icons.Outlined.Download, modifier = Modifier.padding(bottom = 11.dp))
        MicroText("Your own copy")
        Spacer(Modifier.height(4.dp))
        DisplayText("Backup\n& recovery", fontSize = 28.sp)
        Spacer(Modifier.height(7.dp))
        Text(
            text = "Create a password-protected copy of your vault. Keep it somewhere only you can reach — only you can open it.",
            color = Cw.Muted,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            ActionCard(
                icon = Icons.Outlined.Download,
                title = "Save a backup",
                subtitle = "Create a password-protected copy",
                onClick = {
                    note = null
                    startExport()
                }
            )
            ActionCard(
                icon = Icons.Outlined.Upload,
                title = "Restore from backup",
                subtitle = "Open a backup file from this device",
                onClick = {
                    note = null
                    startRestore()
                }
            )
        }
        Spacer(Modifier.height(12.dp))

        val last = viewModel.lastBackup
        if (last != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Cw.SandBg, RectangleShape)
                    .border(1.dp, Cw.Sand.copy(alpha = 0.32f), RectangleShape)
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                MicroText("Last backup / $last")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    CwTag("Password protected", style = CwTagStyle.Sand)
                    CwTag("Saved by you")
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        MicroText("Backup password", color = Cw.Muted, fontSize = 8.sp, modifier = Modifier.padding(bottom = 7.dp))
        CwField(
            value = password,
            onValueChange = {
                password = it
                note = null
            },
            placeholder = "Enter a strong password",
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
            trailing = {
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .fillMaxHeight()
                        .clickable { showPassword = !showPassword },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (showPassword) "Hide password" else "Show password",
                        tint = Cw.Muted,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        )
        Spacer(Modifier.height(9.dp))
        val info = strengthInfo(password)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MicroText("Strength: ${info.label}", color = Cw.Bone, fontSize = 7.sp)
            MicroText("${info.score}%", color = Cw.Bone, fontSize = 7.sp)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .background(Cw.Panel3, RectangleShape)
        ) {
            if (info.score > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(info.score / 100f)
                        .fillMaxHeight()
                        .background(
                            when {
                                info.score >= 80 -> Cw.Bone
                                info.score >= 40 -> Cw.Sand
                                else -> Cw.Dim
                            },
                            RectangleShape
                        )
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        MicroText("Use at least ${BackupCrypto.MIN_PASSWORD_LENGTH} characters with numbers and symbols. You can't recover this password.", fontSize = 6.5.sp)
        Spacer(Modifier.height(14.dp))
        CwButton(
            text = if (busy) "Working…" else "Create backup",
            onClick = { startExport() },
            modifier = Modifier.fillMaxWidth(),
            enabled = password.isNotBlank() && !busy,
            icon = Icons.Outlined.Lock
        )
        if (note != null) {
            Spacer(Modifier.height(10.dp))
            Text(note!!, color = Cw.BoneDim, fontSize = 10.5.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = Cw.Dim, modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(5.dp))
            MicroText("Keep your backup somewhere safe", fontSize = 6.5.sp)
        }
    }

    if (showRestoreSheet && pendingRestore != null) {
        CwSheet(onDismiss = {
            showRestoreSheet = false
            pendingRestore = null
        }) {
            MicroText("Restore backup")
            Spacer(Modifier.height(5.dp))
            DisplayText("Replace your vault?", fontSize = 21.sp)
            Spacer(Modifier.height(7.dp))
            Text(
                text = "This will replace the items on this device with the backup. It can't be undone.",
                color = Cw.BoneDim,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                CwButton(
                    "Cancel",
                    {
                        showRestoreSheet = false
                        pendingRestore = null
                    },
                    modifier = Modifier.weight(1f),
                    style = CwButtonStyle.Secondary,
                    height = 40.dp,
                    fontSize = 9.sp
                )
                CwButton(
                    "Restore",
                    {
                        val bytes = pendingRestore
                        showRestoreSheet = false
                        pendingRestore = null
                        if (bytes != null) {
                            scope.launch {
                                busy = true
                                val ok = viewModel.restoreBackupBytes(bytes, password)
                                busy = false
                                if (ok) {
                                    note = "Your backup was restored to this vault."
                                    viewModel.showMessage("Backup restored")
                                } else {
                                    note = "Couldn't open that backup. Check the password and try again."
                                    viewModel.showMessage("Wrong password or invalid backup")
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    height = 40.dp,
                    fontSize = 9.sp,
                    icon = Icons.Outlined.Upload
                )
            }
        }
    }
}

@Composable
private fun ActionCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Cw.Panel, RectangleShape)
            .border(1.dp, Cw.Line, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(Cw.Bone, RectangleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Cw.Ink, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Cw.Bone,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = Cw.Muted,
                fontFamily = MonoFont,
                fontSize = 7.sp
            )
        }
        Icon(Icons.Outlined.KeyboardArrowRight, contentDescription = null, tint = Cw.Dim, modifier = Modifier.size(13.dp))
    }
}

/* ============================================================
   Emergency
   ============================================================ */

@Composable
fun EmergencyScreen(
    items: List<VaultItem>,
    compromised: Set<String>,
    onToggleCompromised: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val cards = items.filter { it.isCard }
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
            Column {
                MicroText("If a card goes missing")
                Spacer(Modifier.height(3.dp))
                DisplayText("Crisis\nmode", fontSize = 24.sp)
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line2, RectangleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Warning, contentDescription = null, tint = Cw.Bone, modifier = Modifier.size(17.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Cw.Bone, RectangleShape)
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(Cw.Ink, RectangleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Warning, contentDescription = null, tint = Cw.Bone, modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                DisplayText("Lost a card?", color = Cw.Ink, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Mark it as lost here, then call your bank's emergency line. Freezing the card itself happens with the bank.",
                    color = Color(0xFF34332E),
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MicroText("Active cards", color = Cw.Muted, fontSize = 8.sp)
            MicroText("${pad2(cards.size)} on file", fontSize = 7.sp)
        }
        if (cards.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Cw.Panel, RectangleShape)
                    .border(1.dp, Cw.Line2, RectangleShape)
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Add a card to your vault and its support number will appear here.",
                    color = Cw.Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cards.forEach { card ->
                    val lost = compromised.contains(card.id)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Cw.Panel, RectangleShape)
                            .border(1.dp, if (lost) Cw.Danger.copy(alpha = 0.45f) else Cw.Line, RectangleShape)
                            .padding(horizontal = 9.dp, vertical = 9.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                VaultThumb(card)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = card.title,
                                        color = Cw.Bone,
                                        fontFamily = DisplayFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        maxLines = 2,
                                        lineHeight = 13.sp
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = listOfNotNull(card.bank.takeIf { it.isNotBlank() }, "•••• ${card.last4}").joinToString(" · "),
                                        color = Cw.Muted,
                                        fontFamily = MonoFont,
                                        fontSize = 7.5.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (card.primary) CwTag("Primary", style = CwTagStyle.Bone)
                                if (lost) CwTag("Compromised", style = CwTagStyle.Danger)
                            }
                        }
                        Spacer(Modifier.height(9.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CwButton(
                                text = if (lost) "Restore card" else "Mark as lost",
                                onClick = { onToggleCompromised(card.id) },
                                modifier = Modifier.weight(1f),
                                style = if (lost) CwButtonStyle.Secondary else CwButtonStyle.Primary,
                                height = 34.dp,
                                fontSize = 8.5.sp
                            )
                            CwButton(
                                text = "Call support",
                                onClick = {
                                    try {
                                        val number = card.phone.filter { it.isDigit() || it == '+' }
                                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        onMessage("Couldn't open the dialer")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                enabled = card.phone.isNotBlank(),
                                style = CwButtonStyle.Secondary,
                                height = 34.dp,
                                fontSize = 8.5.sp,
                                icon = Icons.Outlined.Phone
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = Cw.Dim, modifier = Modifier.size(10.dp))
            Spacer(Modifier.width(5.dp))
            MicroText("Emergency numbers stay on this device", fontSize = 6.5.sp)
        }
    }
}

/* ============================================================
   Settings
   ============================================================ */

@Composable
fun SettingsScreen(viewModel: VaultViewModel) {
    val context = LocalContext.current
    var showPinSheet by remember { mutableStateOf(false) }
    var showWipeSheet by remember { mutableStateOf(false) }
    var showDecoySheet by remember { mutableStateOf(false) }
    val biometricUnavailable = viewModel.activeSlot == VaultSlot.REAL && viewModel.hasDecoy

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
            DisplayText("Settings", fontSize = 24.sp)
            CwTag("v1.0.0")
        }
        Spacer(Modifier.height(11.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Cw.Panel, RectangleShape)
                .border(1.dp, Cw.Line, RectangleShape)
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CwTile(icon = Icons.Outlined.Lock, size = 34.dp)
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    MicroText("Vault status")
                    Spacer(Modifier.height(2.dp))
                    DisplayText("Secured", fontSize = 15.sp)
                }
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(Cw.OkBg, RectangleShape)
                        .border(1.dp, Cw.Ok.copy(alpha = 0.35f), RectangleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = null, tint = Cw.Ok, modifier = Modifier.size(12.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Cw.Line, RectangleShape)
            ) {
                Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    StatusCell("Unlock", if (viewModel.biometricEnabled) "PIN + Biometrics" else "PIN only", Modifier.weight(1f))
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Cw.Line))
                    StatusCell("Auto-lock", viewModel.autoLock, Modifier.weight(1f))
                }
                HorizontalDivider(color = Cw.Line, thickness = 1.dp)
                Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    StatusCell("Storage", "This device", Modifier.weight(1f))
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Cw.Line))
                    StatusCell("Cloud", "Off", Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(11.dp))

        SettingRow(
            title = "Biometric unlock",
            subtitle = if (biometricUnavailable) "Unavailable while the decoy vault is on" else "Use fingerprint or face to unlock",
            trailing = {
                CwSwitch(
                    checked = viewModel.biometricEnabled && !biometricUnavailable,
                    enabled = !biometricUnavailable,
                    onChange = { enabled ->
                        if (biometricUnavailable) {
                            viewModel.showMessage("Turn off the decoy vault to use biometrics here")
                        } else if (!enabled) {
                            viewModel.disableBiometric()
                        } else if (!viewModel.biometricEnabled) {
                            val activity = context as? FragmentActivity
                            val cipher = viewModel.prepareBiometricEnrollmentCipher()
                            if (activity == null) {
                                viewModel.showMessage("Couldn't start biometric setup")
                            } else if (cipher == null) {
                                viewModel.showMessage("Strong biometrics aren't available on this device")
                            } else {
                                promptBiometricCrypto(
                                    activity = activity,
                                    cipher = cipher,
                                    onSuccess = { authorized ->
                                        viewModel.completeBiometricEnrollment(authorized)
                                    },
                                    onError = { viewModel.showMessage(it) },
                                    title = "Enable biometric unlock",
                                    subtitle = "Confirm your fingerprint or face",
                                    failureMessage = "Couldn't enable biometric unlock. Try again.",
                                    unavailableMessage = "Biometrics unavailable. PIN still works.",
                                    strongSetupMessage = "Strong biometrics aren't set up on this device. Use your PIN."
                                )
                            }
                        }
                    }
                )
            }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Cw.Panel, RectangleShape)
                .border(1.dp, Cw.Line, RectangleShape)
                .padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Text(
                "AUTO-LOCK",
                color = Cw.Bone,
                fontFamily = MonoFont,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Spacer(Modifier.height(3.dp))
            Text("Lock when the app leaves the foreground", color = Cw.Muted, fontSize = 9.5.sp)
            Spacer(Modifier.height(8.dp))
            CwSegments(
                options = listOf("15S", "30S", "1M", "5M"),
                selected = viewModel.autoLock,
                onSelect = { viewModel.changeAutoLock(it) }
            )
        }
        Spacer(Modifier.height(7.dp))
        if (viewModel.activeSlot == VaultSlot.REAL) {
            SettingClickRow(
                title = "Decoy vault",
                subtitle = if (viewModel.hasDecoy) {
                    "On · Change PIN or remove the decoy vault"
                } else {
                    "Set up a second PIN that opens a decoy vault"
                },
                onClick = { showDecoySheet = true }
            )
        }
        SettingClickRow(
            title = "Change PIN",
            subtitle = "Choose a new 6-digit PIN",
            onClick = { showPinSheet = true }
        )
        SettingClickRow(
            title = "Backup & recovery",
            subtitle = viewModel.lastBackup?.let { "Last backup: $it" } ?: "Save or restore a copy of your vault",
            onClick = { viewModel.openBackup() }
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Cw.Panel, RectangleShape)
                .border(1.dp, Cw.Danger.copy(alpha = 0.24f), RectangleShape)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "WIPE VAULT",
                    color = Cw.Danger,
                    fontFamily = MonoFont,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "Delete all vault data from this device. This can't be undone.",
                    color = Cw.Muted,
                    fontSize = 9.5.sp,
                    lineHeight = 13.sp
                )
            }
            Spacer(Modifier.width(8.dp))
            CwButton(
                text = "Wipe",
                onClick = { showWipeSheet = true },
                modifier = Modifier.width(74.dp),
                style = CwButtonStyle.Danger,
                height = 34.dp,
                fontSize = 8.5.sp,
                icon = Icons.Outlined.Delete
            )
        }
        Spacer(Modifier.height(9.dp))
        CwButton(
            text = "Lock vault now",
            onClick = { viewModel.lock() },
            modifier = Modifier.fillMaxWidth(),
            style = CwButtonStyle.Secondary,
            icon = Icons.Outlined.Lock
        )
        Spacer(Modifier.height(12.dp))
        MicroText(
            "CipherWallet · Offline by design",
            modifier = Modifier.fillMaxWidth(),
            color = Cw.Dim,
            fontSize = 6.5.sp,
            textAlign = TextAlign.Center
        )
    }

    if (showPinSheet) {
        ChangePinSheet(
            viewModel = viewModel,
            onDismiss = { showPinSheet = false }
        )
    }
    if (showDecoySheet) {
        DecoySheet(
            viewModel = viewModel,
            onDismiss = { showDecoySheet = false }
        )
    }
    if (showWipeSheet) {
        CwSheet(onDismiss = { showWipeSheet = false }) {
            MicroText("Danger zone")
            Spacer(Modifier.height(5.dp))
            DisplayText("Wipe local vault?", fontSize = 21.sp)
            Spacer(Modifier.height(7.dp))
            Text(
                "This deletes every item and all vault data on this device. There is no cloud copy to restore from.",
                color = Cw.BoneDim,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                CwButton(
                    "Cancel",
                    { showWipeSheet = false },
                    modifier = Modifier.weight(1f),
                    style = CwButtonStyle.Secondary,
                    height = 40.dp,
                    fontSize = 9.sp
                )
                CwButton(
                    "Wipe everything",
                    {
                        showWipeSheet = false
                        viewModel.wipeVault()
                    },
                    modifier = Modifier.weight(1f),
                    style = CwButtonStyle.Danger,
                    height = 40.dp,
                    fontSize = 8.5.sp,
                    icon = Icons.Outlined.Delete
                )
            }
        }
    }
}

@Composable
private fun StatusCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 7.dp, vertical = 6.dp)) {
        MicroText(label, fontSize = 6.5.sp)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value.uppercase(),
            color = Cw.Bone,
            fontFamily = MonoFont,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 7.dp)
            .background(Cw.Panel, RectangleShape)
            .border(1.dp, Cw.Line, RectangleShape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title.uppercase(),
                color = Cw.Bone,
                fontFamily = MonoFont,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = Cw.Muted, fontSize = 9.5.sp, lineHeight = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

@Composable
private fun SettingClickRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 7.dp)
            .background(Cw.Panel, RectangleShape)
            .border(1.dp, Cw.Line, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title.uppercase(),
                color = Cw.Bone,
                fontFamily = MonoFont,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = Cw.Muted, fontSize = 9.5.sp, lineHeight = 13.sp)
        }
        Icon(Icons.Outlined.KeyboardArrowRight, contentDescription = null, tint = Cw.Dim, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun ChangePinSheet(viewModel: VaultViewModel, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    CwSheet(onDismiss = onDismiss) {
        MicroText("Security")
        Spacer(Modifier.height(5.dp))
        DisplayText("Change PIN", fontSize = 21.sp)
        Spacer(Modifier.height(7.dp))
        Text(
            "Choose a new 6-digit PIN for this device.",
            color = Cw.BoneDim,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))
        CwField(
            value = current,
            onValueChange = { current = it.filter { c -> c.isDigit() }.take(6); error = null },
            label = "Current PIN",
            placeholder = "••••",
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            isError = error != null,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        CwField(
            value = next,
            onValueChange = { next = it.filter { c -> c.isDigit() }.take(6); error = null },
            label = "New PIN",
            placeholder = "••••",
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        CwField(
            value = confirm,
            onValueChange = { confirm = it.filter { c -> c.isDigit() }.take(6); error = null },
            label = "Confirm new PIN",
            placeholder = "••••",
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth()
        )
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error!!, color = Cw.Danger, fontFamily = MonoFont, fontSize = 8.sp, letterSpacing = 0.6.sp)
        }
        Spacer(Modifier.height(11.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            CwButton(
                "Cancel",
                onDismiss,
                modifier = Modifier.weight(1f),
                style = CwButtonStyle.Secondary,
                height = 40.dp,
                fontSize = 9.sp
            )
            CwButton(
                if (busy) "Updating…" else "Update PIN",
                {
                    if (!busy) {
                        when {
                            next.length != 6 || current.length != 6 || confirm.length != 6 -> {
                                error = "Use a 6-digit PIN"
                            }
                            next != confirm -> error = "PINs don't match"
                            else -> {
                                scope.launch {
                                    busy = true
                                    val result = viewModel.changePin(current, next)
                                    busy = false
                                    error = result
                                    if (result == null) {
                                        viewModel.showMessage("PIN updated")
                                        onDismiss()
                                    }
                                }
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = !busy && current.length == 6 && next.length == 6 && confirm.length == 6,
                height = 40.dp,
                fontSize = 9.sp
            )
        }
    }
}





@Composable
private fun DecoySheet(viewModel: VaultViewModel, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val hasDecoy = viewModel.hasDecoy
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    CwSheet(onDismiss = onDismiss) {
        MicroText("Decoy vault")
        Spacer(Modifier.height(5.dp))
        DisplayText(if (hasDecoy) "Manage decoy" else "Set up decoy", fontSize = 21.sp)
        Spacer(Modifier.height(7.dp))

        if (!hasDecoy) {
            Text(
                "A second PIN opens a separate vault for when you're forced to unlock. " +
                    "Enabling it turns off biometric unlock for this vault. Lock the app and " +
                    "unlock with the decoy PIN to add items to the decoy vault.",
                color = Cw.BoneDim,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(10.dp))
            CwField(
                value = next,
                onValueChange = { next = it.filter { c -> c.isDigit() }.take(6); error = null },
                label = "Decoy PIN",
                placeholder = "••••",
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                isError = error != null,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            CwField(
                value = confirm,
                onValueChange = { confirm = it.filter { c -> c.isDigit() }.take(6); error = null },
                label = "Confirm decoy PIN",
                placeholder = "••••",
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth()
            )
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, color = Cw.Danger, fontFamily = MonoFont, fontSize = 8.sp, letterSpacing = 0.6.sp)
            }
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                CwButton(
                    "Cancel",
                    onDismiss,
                    modifier = Modifier.weight(1f),
                    style = CwButtonStyle.Secondary,
                    height = 40.dp,
                    fontSize = 9.sp
                )
                CwButton(
                    if (busy) "Creating…" else "Create decoy",
                    {
                        if (!busy) {
                            when {
                                next.length != 6 || confirm.length != 6 -> error = "Use a 6-digit PIN"
                                next != confirm -> error = "PINs don't match"
                                else -> scope.launch {
                                    busy = true
                                    val result = viewModel.setupDecoyVault(next)
                                    busy = false
                                    error = result
                                    if (result == null) onDismiss()
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !busy,
                    height = 40.dp,
                    fontSize = 9.sp
                )
            }
        } else if (removing) {
            Text(
                "Remove the decoy vault? Its items and PIN are deleted. Your main vault is not affected.",
                color = Cw.BoneDim,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                CwButton(
                    "Cancel",
                    { removing = false },
                    modifier = Modifier.weight(1f),
                    style = CwButtonStyle.Secondary,
                    height = 40.dp,
                    fontSize = 9.sp,
                    enabled = !busy
                )
                CwButton(
                    if (busy) "Removing…" else "Remove",
                    {
                        if (!busy) {
                            scope.launch {
                                busy = true
                                viewModel.removeDecoyVault()
                                busy = false
                                onDismiss()
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    style = CwButtonStyle.Danger,
                    height = 40.dp,
                    fontSize = 9.sp,
                    enabled = !busy,
                    icon = Icons.Outlined.Delete
                )
            }
        } else {
            Text(
                "Change the PIN that opens the decoy vault, or remove the decoy vault.",
                color = Cw.BoneDim,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(10.dp))
            CwField(
                value = current,
                onValueChange = { current = it.filter { c -> c.isDigit() }.take(6); error = null },
                label = "Current decoy PIN",
                placeholder = "••••",
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                isError = error != null,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            CwField(
                value = next,
                onValueChange = { next = it.filter { c -> c.isDigit() }.take(6); error = null },
                label = "New decoy PIN",
                placeholder = "••••",
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            CwField(
                value = confirm,
                onValueChange = { confirm = it.filter { c -> c.isDigit() }.take(6); error = null },
                label = "Confirm new decoy PIN",
                placeholder = "••••",
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth()
            )
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, color = Cw.Danger, fontFamily = MonoFont, fontSize = 8.sp, letterSpacing = 0.6.sp)
            }
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                CwButton(
                    "Cancel",
                    onDismiss,
                    modifier = Modifier.weight(1f),
                    style = CwButtonStyle.Secondary,
                    height = 40.dp,
                    fontSize = 9.sp
                )
                CwButton(
                    if (busy) "Updating…" else "Update PIN",
                    {
                        if (!busy) {
                            when {
                                current.length != 6 || next.length != 6 || confirm.length != 6 -> error = "Use a 6-digit PIN"
                                next != confirm -> error = "PINs don't match"
                                else -> scope.launch {
                                    busy = true
                                    val result = viewModel.changeDecoyPin(current, next)
                                    busy = false
                                    error = result
                                    if (result == null) onDismiss()
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !busy,
                    height = 40.dp,
                    fontSize = 9.sp
                )
            }
            Spacer(Modifier.height(9.dp))
            CwButton(
                "Remove decoy vault",
                { removing = true },
                modifier = Modifier.fillMaxWidth(),
                style = CwButtonStyle.Danger,
                height = 38.dp,
                fontSize = 8.5.sp,
                enabled = !busy,
                icon = Icons.Outlined.Delete
            )
        }
    }
}

