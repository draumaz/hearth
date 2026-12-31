package xyz.draumaz.hearth.ui.onboarding

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.HearthMark
import xyz.draumaz.hearth.ui.components.rememberHaptics
import kotlin.math.sin

/**
 * First run: where Home Assistant lives and a long-lived access token for it. Connect tries the
 * pair with a throwaway session first, so a typo is caught here (the form shakes its head)
 * rather than on a blank home page.
 */
@Composable
fun ConnectScreen(vm: HearthViewModel) {
    var url by rememberSaveable { mutableStateOf("") }
    var token by rememberSaveable { mutableStateOf("") }
    var showToken by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val focus = LocalFocusManager.current

    fun connect() {
        if (busy) return
        if (url.isBlank() || token.isBlank()) {
            error = if (url.isBlank()) "Where does Home Assistant live?" else "Paste or scan a long-lived access token"
            haptics.reject()
            scope.launch { shakeIt(shake) }
            return
        }
        focus.clearFocus()
        busy = true
        error = null
        scope.launch {
            val result = vm.test(url, token)
            busy = false
            result.onSuccess {
                haptics.confirm()
                vm.signIn(url, token)
            }.onFailure {
                error = it.message
                haptics.reject()
                shakeIt(shake)
            }
        }
    }

    var scanning by rememberSaveable { mutableStateOf(false) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scanning = granted
        if (!granted) error = "Allow camera access in Hearth’s app settings to scan, or paste the token."
    }
    if (scanning) {
        TokenScanner(
            onDismiss = { scanning = false },
            onError = { message ->
                scanning = false
                error = message
                haptics.reject()
            },
            onScan = { raw ->
                scanning = false
                val parsed = vm.parseQr(raw)
                if (parsed == null) {
                    error = "Scan the long-lived access token QR code from Home Assistant."
                    haptics.reject()
                } else {
                    showToken = false
                    token = parsed.token
                    parsed.baseUrl?.let { url = it }
                    error = null
                    haptics.confirm()
                }
            },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        HearthMark(Icons.Rounded.Home, size = 150.dp)
        Spacer(Modifier.height(28.dp))
        Text("Hearth", style = MaterialTheme.typography.displayLargeEmphasized)
        Text(
            "A cosy, native home for your Home Assistant.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(36.dp))

        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .graphicsLayer { translationX = shakeOffset(shake.value) * 18.dp.toPx() },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it; error = null },
                label = { Text("Home Assistant address") },
                placeholder = { Text("http://homeassistant.local:8123") },
                leadingIcon = { Icon(Icons.Rounded.Link, null) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it.trim(); error = null },
                label = { Text("Long-lived access token") },
                leadingIcon = { Icon(Icons.Rounded.Key, null) },
                trailingIcon = {
                    IconButton(onClick = { showToken = !showToken }) {
                        Icon(if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (showToken) "Hide token" else "Show token")
                    }
                },
                singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { connect() }),
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("In Home Assistant: your profile → Security → Long-lived access tokens → Create token.") },
            )
            AnimatedVisibility(
                visible = error != null,
                enter = expandVertically(ExpressiveSprings.defaultSpatial()) + fadeIn(),
                exit = shrinkVertically(ExpressiveSprings.defaultSpatial()) + fadeOut(),
            ) {
                Text(error ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    enabled = !busy && !scanning,
                    onClick = {
                        haptics.tap()
                        focus.clearFocus()
                        error = null
                        cameraPermission.launch(Manifest.permission.CAMERA)
                    },
                    modifier = Modifier.height(56.dp),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, null)
                    Spacer(Modifier.size(8.dp))
                    Text("Scan")
                }
                Button(
                    onClick = { haptics.tap(); connect() },
                    modifier = Modifier.weight(1f).height(56.dp),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    AnimatedContent(
                        busy,
                        transitionSpec = { (scaleIn(ExpressiveSprings.fastSpatial(), 0.6f) + fadeIn()) togetherWith (scaleOut(ExpressiveSprings.fastSpatial(), 0.6f) + fadeOut()) },
                        label = "connectBtn",
                    ) { b ->
                        if (b) LoadingIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.onPrimary)
                        else Text("Connect", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

/**
 * A head-shake: three decaying swings side to side. Deliberately not a spring: a fixed count of
 * swings reads more clearly as "no".
 */
private suspend fun shakeIt(shake: Animatable<Float, *>) {
    shake.snapTo(0f)
    shake.animateTo(1f, tween(440))
    shake.snapTo(0f)
}

private fun shakeOffset(p: Float): Float = sin(p * 6f * Math.PI.toFloat()) * (1f - p)
