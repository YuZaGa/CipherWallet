package com.cipherwallet.app

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.crypto.Cipher

fun promptBiometricCrypto(
    activity: FragmentActivity,
    cipher: Cipher,
    onSuccess: (Cipher) -> Unit,
    onError: (String) -> Unit,
    title: String = "Unlock CipherWallet",
    subtitle: String = "Use your fingerprint or face",
    failureMessage: String = "Biometric unlock failed. Use your PIN.",
    unavailableMessage: String = "Biometrics unavailable. Use your PIN.",
    strongSetupMessage: String = "Strong biometrics aren't set up on this device. Use your PIN."
) {
    val can = BiometricManager.from(activity)
        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
    if (can != BiometricManager.BIOMETRIC_SUCCESS) {
        onError(strongSetupMessage)
        return
    }
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val authorized = result.cryptoObject?.cipher
                if (authorized != null) {
                    onSuccess(authorized)
                } else {
                    onError(failureMessage)
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_CANCELED
                ) {
                    onError(unavailableMessage)
                }
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setNegativeButtonText("Use PIN")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .build()
    prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
}

@Composable
fun UnlockScreen(viewModel: VaultViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableLongStateOf(0L) }

    val lockoutUntil = viewModel.lockoutUntil
    LaunchedEffect(lockoutUntil) {
        while (viewModel.lockoutRemainingSeconds() > 0L) {
            delay(500)
            tick += 1
        }
        tick += 1
    }
    val lockoutSeconds = remember(tick, lockoutUntil) { viewModel.lockoutRemainingSeconds() }
    val errorText = when {
        lockoutSeconds > 0L -> "Too many attempts. Try again in ${lockoutSeconds}s."
        else -> viewModel.authError
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp, bottom = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandMark()
            CwTag("Offline", style = CwTagStyle.Line, icon = Icons.Outlined.WifiOff)
        }
        Spacer(Modifier.height(12.dp))
        CwTile(icon = Icons.Outlined.Lock, modifier = Modifier.padding(bottom = 11.dp))
        MicroText("Your private vault")
        Spacer(Modifier.height(4.dp))
        DisplayText("Unlock\nVault", fontSize = 37.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Enter your 6-digit PIN or use biometrics.",
            color = Cw.Muted,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(14.dp))
        PinCells(filled = pin.length)
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MicroText("${pin.length} / 6 digits")
            MicroText(if (viewModel.biometricEnabled) "Biometric ready" else "Biometric off")
        }
        if (errorText != null) {
            Spacer(Modifier.height(8.dp))
            Text(errorText, color = Cw.Danger, fontFamily = MonoFont, fontSize = 8.sp, letterSpacing = 0.7.sp)
        }
        Spacer(Modifier.height(12.dp))
        PinPad(
            modifier = Modifier.fillMaxWidth(),
            onDigit = { digit ->
                if (!busy && lockoutSeconds <= 0L && pin.length < 6) {
                    pin += digit
                    viewModel.clearAuthError()
                }
            },
            onBackspace = { if (!busy) pin = pin.dropLast(1) },
            onBio = {
                if (!busy) {
                    if (!viewModel.biometricEnabled) {
                        viewModel.showMessage("Biometric unlock is off. Turn it on in Settings.")
                    } else {
                        val activity = context as? FragmentActivity
                        if (activity != null) {
                            val cipher = viewModel.prepareBiometricUnlockCipher()
                            if (cipher == null) {
                                viewModel.showMessage("Biometric unlock isn't set up. Use your PIN or enable it in Settings.")
                            } else {
                                promptBiometricCrypto(
                                    activity = activity,
                                    cipher = cipher,
                                    onSuccess = { authorized ->
                                        scope.launch {
                                            busy = true
                                            if (!viewModel.unlockWithBiometric(authorized)) {
                                                pin = ""
                                            }
                                            busy = false
                                        }
                                    },
                                    onError = { viewModel.showMessage(it) }
                                )
                            }
                        }
                    }
                }
            },
            bioEnabled = viewModel.biometricEnabled
        )
        Spacer(Modifier.height(12.dp))
        CwButton(
            text = "Unlock vault",
            onClick = {
                scope.launch {
                    busy = true
                    val ok = viewModel.unlockWithPin(pin)
                    busy = false
                    if (!ok) pin = ""
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = pin.length == 6 && lockoutSeconds == 0L && !busy
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = Cw.Dim, modifier = Modifier.size(11.dp))
            Spacer(Modifier.size(5.dp))
            MicroText("Your data stays on this device")
        }
    }
}

@Composable
fun SetupScreen(viewModel: VaultViewModel) {
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf(0) }
    var firstPin by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp, bottom = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandMark()
            CwTag("New vault", style = CwTagStyle.Line, icon = Icons.Outlined.Lock)
        }
        Spacer(Modifier.height(12.dp))
        CwTile(icon = Icons.Outlined.Lock, modifier = Modifier.padding(bottom = 11.dp))
        MicroText(if (stage == 0) "First time setup" else "One more step")
        Spacer(Modifier.height(4.dp))
        DisplayText(if (stage == 0) "Create your\nvault" else "Confirm\nyour pin", fontSize = 35.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (stage == 0) "Choose a 6-digit PIN. You'll use it to unlock this device."
            else "Enter the same 6-digit PIN once more.",
            color = Cw.Muted,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(14.dp))
        PinCells(filled = pin.length)
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MicroText("${pin.length} / 6 digits")
            MicroText(if (stage == 0) "Choose a PIN" else "Confirm PIN")
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error!!, color = Cw.Danger, fontFamily = MonoFont, fontSize = 8.sp, letterSpacing = 0.7.sp)
        }
        Spacer(Modifier.height(12.dp))
        PinPad(
            modifier = Modifier.fillMaxWidth(),
            onDigit = { digit ->
                if (!busy && pin.length < 6) {
                    pin += digit
                    error = null
                }
            },
            onBackspace = { if (!busy) pin = pin.dropLast(1) }
        )
        Spacer(Modifier.height(12.dp))
        CwButton(
            text = if (busy) "Creating…" else if (stage == 0) "Continue" else "Create vault",
            onClick = {
                if (stage == 0) {
                    firstPin = pin
                    pin = ""
                    error = null
                    stage = 1
                } else if (pin == firstPin) {
                    scope.launch {
                        busy = true
                        val ok = viewModel.createVault(firstPin)
                        busy = false
                        if (!ok) {
                            error = "Couldn't create the vault. Please try again."
                            pin = ""
                            firstPin = ""
                            stage = 0
                        }
                    }
                } else {
                    error = "PINs don't match. Start again."
                    pin = ""
                    firstPin = ""
                    stage = 0
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = pin.length == 6 && !busy
        )
        if (stage == 1 && !busy) {
            Spacer(Modifier.height(8.dp))
            CwButton(
                text = "Start over",
                onClick = {
                    stage = 0
                    pin = ""
                    firstPin = ""
                    error = null
                },
                modifier = Modifier.fillMaxWidth(),
                style = CwButtonStyle.Secondary,
                height = 38.dp,
                fontSize = 9.sp
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = Cw.Dim, modifier = Modifier.size(11.dp))
            Spacer(Modifier.size(5.dp))
            MicroText("Your data stays on this device")
        }
    }
}
