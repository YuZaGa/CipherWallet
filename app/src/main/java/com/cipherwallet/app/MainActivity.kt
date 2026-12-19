package com.cipherwallet.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay

class MainActivity : FragmentActivity() {
    private val viewModel: VaultViewModel by viewModels()
    private var lastTouchRealtime: Long = SystemClock.elapsedRealtime()

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        lastTouchRealtime = SystemClock.elapsedRealtime()
        return super.dispatchTouchEvent(ev)
    }

    override fun onUserInteraction() {
        lastTouchRealtime = SystemClock.elapsedRealtime()
        super.onUserInteraction()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            CipherTheme {
                CompositionLocalProvider(
                    LocalUserActivity provides { lastTouchRealtime = SystemClock.elapsedRealtime() }
                ) {
                    WalletApp(viewModel, lastTouchAt = { lastTouchRealtime })
                }
            }
        }
    }
}

@Composable
fun WalletApp(viewModel: VaultViewModel, lastTouchAt: () -> Long) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var obscured by remember { mutableStateOf(false) }
    var backgroundAt by remember { mutableLongStateOf(0L) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    obscured = true
                    backgroundAt = SystemClock.elapsedRealtime()
                }
                Lifecycle.Event.ON_START -> {
                    if (!viewModel.pickerOpen && obscured && backgroundAt > 0L && viewModel.isUnlocked()) {
                        val elapsed = SystemClock.elapsedRealtime() - backgroundAt
                        if (elapsed >= viewModel.autoLockMillis()) {
                            viewModel.lock()
                        }
                    }
                    obscured = false
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel.toastMessage) {
        val message = viewModel.toastMessage ?: return@LaunchedEffect
        delay(2200)
        viewModel.consumeMessage(message)
    }

    // Inactivity auto-lock while the app stays in the foreground.
    LaunchedEffect(viewModel.screen) {
        if (!viewModel.isUnlocked()) return@LaunchedEffect
        while (viewModel.isUnlocked()) {
            delay(1000)
            if (!viewModel.pickerOpen &&
                SystemClock.elapsedRealtime() - lastTouchAt() >= viewModel.autoLockMillis()
            ) {
                viewModel.lock()
                break
            }
        }
    }

    val tab = when (viewModel.screen) {
        Screen.Vault -> "vault"
        Screen.Emergency -> "emergency"
        Screen.Settings -> "settings"
        else -> null
    }

    Box(modifier = Modifier.fillMaxSize().background(Cw.Ink)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 540.dp)
                    .fillMaxHeight()
                    .fillMaxWidth()
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (val screen = viewModel.screen) {
                        Screen.Setup -> SetupScreen(viewModel)
                        Screen.Unlock -> UnlockScreen(viewModel)
                        Screen.Vault -> VaultScreen(
                            items = viewModel.items,
                            compromised = viewModel.compromised,
                            autoLock = viewModel.autoLock,
                            onOpenDetail = { viewModel.openDetail(it) },
                            onOpenAdd = { viewModel.openAdd() },
                            onOpenBackup = { viewModel.openBackup() },
                            onLock = { viewModel.lock() }
                        )
                        is Screen.Detail -> {
                            val item = viewModel.items.firstOrNull { it.id == screen.id }
                                ?: viewModel.items.firstOrNull()
                            if (item != null) {
                                DetailScreen(viewModel, item) { viewModel.backToVault() }
                            } else {
                                LaunchedEffect(Unit) { viewModel.backToVault() }
                            }
                        }
                        is Screen.Add -> AddScreen(viewModel, screen.editId) { viewModel.backToVault() }
                        Screen.Backup -> BackupScreen(viewModel) { viewModel.leaveBackup() }
                        Screen.Emergency -> EmergencyScreen(
                            items = viewModel.items,
                            compromised = viewModel.compromised,
                            onToggleCompromised = { viewModel.toggleCompromised(it) },
                            onMessage = { viewModel.showMessage(it) }
                        )
                        Screen.Settings -> SettingsScreen(viewModel)
                    }

                    if (viewModel.screen == Screen.Vault) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 18.dp, bottom = 16.dp)
                                .size(46.dp)
                                .background(Cw.Bone, RectangleShape)
                                .border(1.dp, Cw.Bone, RectangleShape)
                                .clickable { viewModel.openAdd() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Add,
                                contentDescription = "Add item",
                                tint = Cw.Ink,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                if (tab != null) {
                    CwBottomNav(
                        active = tab,
                        onVault = { viewModel.openVaultTab() },
                        onEmergency = { viewModel.openEmergencyTab() },
                        onSettings = { viewModel.openSettingsTab() }
                    )
                }
            }
        }

        val message = viewModel.toastMessage
        if (message != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = if (tab != null) 72.dp else 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .background(Cw.Bone, RectangleShape)
                        .border(1.dp, Cw.Ink, RectangleShape)
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = message.uppercase(),
                        color = Cw.Ink,
                        fontFamily = MonoFont,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (obscured) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Cw.Ink),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = Cw.Bone,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "CIPHERWALLET",
                        color = Cw.Bone,
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp,
                        letterSpacing = 2.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    MicroText("Secured")
                }
            }
        }
    }
}

