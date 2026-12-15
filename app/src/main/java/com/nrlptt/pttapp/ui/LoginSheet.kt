package com.nrlptt.pttapp.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nrlptt.pttapp.R
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.displayName
import com.nrlptt.pttapp.network.OidcCallbackParser
import com.nrlptt.pttapp.network.OidcCallbackResult
import com.nrlptt.pttapp.ui.screens.SettingsDetailScreen
import com.nrlptt.pttapp.ui.theme.NrlBackground
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginSheet(state: AppUiState, dispatch: (AppAction) -> Unit, onDismiss: () -> Unit) {
    var guest by remember(state.selectedServer.id) { mutableStateOf(false) }
    var oidc by remember(state.selectedServer.id, state.oidcEnabled) { mutableStateOf(state.oidcEnabled) }
    var username by remember(state.selectedServer.id, state.username) { mutableStateOf(state.username) }
    var password by remember(state.selectedServer.id, state.savedPassword) { mutableStateOf(state.savedPassword) }
    var rememberMe by remember(state.selectedServer.id) { mutableStateOf(state.savedPassword.isNotEmpty()) }
    var showPassword by remember { mutableStateOf(false) }
    var callsign by remember(state.selectedServer.id, state.callsign) { mutableStateOf(state.callsign) }
    var ssid by remember(state.selectedServer.id, state.ssid) { mutableStateOf(state.ssid.toString()) }
    var legalRoute by remember { mutableStateOf<String?>(null) }
    var oidcWebUrl by remember { mutableStateOf<String?>(null) }
    val accepted = state.hasAcceptedLegal
    val oidcLabel = state.oidcButtonName.ifBlank { stringResource(R.string.s_12d5ba71fd75cb8e) }
    val focusManager = LocalFocusManager.current
    val dismissCleanly = {
        if (state.errorMessage != null) dispatch(AppAction.DismissError)
        onDismiss()
    }

    if (oidcWebUrl != null) {
        OidcWebLoginSheet(
            url = oidcWebUrl!!,
            expectedOrigin = state.selectedServer.apiUrl,
            onToken = { token ->
                oidcWebUrl = null
                dispatch(AppAction.CompleteOidcToken(token))
            },
            onError = { message ->
                oidcWebUrl = null
                dispatch(AppAction.OidcError(message))
            },
            onDismiss = { oidcWebUrl = null },
        )
        return
    }
    if (legalRoute != null) {
        ModalBottomSheet(
            onDismissRequest = { legalRoute = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = NrlBackground,
        ) {
            SettingsDetailScreen(legalRoute!!, state, dispatch) { legalRoute = null }
        }
        return
    }
    ModalBottomSheet(
        onDismissRequest = dismissCleanly,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = NrlBackground,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource(R.drawable.nrl_logo), null, modifier = Modifier.size(64.dp))
            Text(stringResource(R.string.s_f9465c118f1cb537), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = NrlText)
            Text(state.selectedServer.displayName(stringResource(R.string.s_cbf02cab259fbc00)), color = NrlSecondary)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !guest,
                    onClick = {
                        guest = false
                        if (state.errorMessage != null) dispatch(AppAction.DismissError)
                    },
                    label = { Text(stringResource(R.string.s_fe88da3ecd0391aa)) },
                )
                FilterChip(
                    selected = guest,
                    onClick = {
                        guest = true
                        if (state.errorMessage != null) dispatch(AppAction.DismissError)
                    },
                    label = { Text(stringResource(R.string.s_51bd266d1c0e266c)) },
                )
            }
            Spacer(Modifier.height(10.dp))
            state.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NrlRed.copy(alpha = 0.12f))
                        .border(0.5.dp, NrlRed.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("login-error-banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = NrlRed, modifier = Modifier.size(18.dp))
                    Text(err, color = NrlRed, fontSize = 13.sp, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
            }
            if (guest) {
                Text(stringResource(R.string.s_ae7386d989a6c485), color = NrlSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = callsign, onValueChange = { callsign = it.uppercase().take(6) }, label = { Text(stringResource(R.string.s_139323f61009f630)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = ssid, onValueChange = { ssid = it.filter(Char::isDigit).take(3) }, label = { Text(stringResource(R.string.s_eb49a323752087ce)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(8.dp))
                LegalConsentRow(
                    accepted = accepted,
                    onToggle = { dispatch(AppAction.SetLegalConsent(it)) },
                    onOpenEula = { legalRoute = "eula" },
                    onOpenPrivacy = { legalRoute = "privacy" },
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val parsedSsid = ssid.toIntOrNull() ?: return@Button
                        dispatch(AppAction.GuestLogin(callsign, parsedSsid))
                        dismissCleanly()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = callsign.isNotBlank() && ssid.toIntOrNull() in 1..255 && accepted && !state.isLoggingIn,
                ) { Text(stringResource(R.string.s_22ee46ef80dfcd95)) }
            } else {
                if (state.oidcEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = oidc,
                            onClick = {
                                oidc = true
                                if (state.errorMessage != null) dispatch(AppAction.DismissError)
                            },
                            label = { Text(state.oidcButtonName.ifBlank { stringResource(R.string.s_99e398c6de5c1b6f) }) },
                        )
                        FilterChip(
                            selected = !oidc,
                            onClick = {
                                oidc = false
                                if (state.errorMessage != null) dispatch(AppAction.DismissError)
                            },
                            modifier = Modifier.testTag("local-auth-tab"),
                            label = { Text(stringResource(R.string.s_a6585113016c3f17)) },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (state.oidcEnabled && oidc) {
                    LegalConsentRow(
                        accepted = accepted,
                        onToggle = { dispatch(AppAction.SetLegalConsent(it)) },
                        onOpenEula = { legalRoute = "eula" },
                        onOpenPrivacy = { legalRoute = "privacy" },
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (state.errorMessage != null) dispatch(AppAction.DismissError)
                            val base = state.selectedServer.apiUrl.trim().trimEnd('/')
                            if (base.startsWith("http://") || base.startsWith("https://")) {
                                oidcWebUrl = "$base/user/oidc/login"
                            } else {
                                dispatch(AppAction.OidcError("无效的服务器地址"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("oidc-login-button"),
                        enabled = accepted && !state.isLoggingIn,
                    ) {
                        if (state.isLoggingIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (state.isLoggingIn) stringResource(R.string.s_162585bb696fc017) else oidcLabel)
                    }
                } else {
                    OutlinedTextField(
                        value = username,
                        onValueChange = {
                            username = it
                            if (state.errorMessage != null) dispatch(AppAction.DismissError)
                        },
                        label = { Text(stringResource(R.string.s_91929c6fb7b5b138)) },
                        modifier = Modifier.fillMaxWidth().testTag("login-username"),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            if (state.errorMessage != null) dispatch(AppAction.DismissError)
                        },
                        label = { Text(stringResource(R.string.s_a621ab606db2a11f)) },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            if (username.isNotBlank() && password.isNotBlank() && accepted && !state.isLoggingIn) {
                                dispatch(AppAction.Login(username, password, rememberMe))
                            }
                        }),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }, modifier = Modifier.testTag("show-password")) {
                                Icon(
                                    if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    stringResource(if (showPassword) R.string.hide_password else R.string.show_password),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("login-password"),
                        singleLine = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    LegalConsentRow(
                        accepted = accepted,
                        onToggle = { dispatch(AppAction.SetLegalConsent(it)) },
                        onOpenEula = { legalRoute = "eula" },
                        onOpenPrivacy = { legalRoute = "privacy" },
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.s_0f477f5c29fa4149), modifier = Modifier.weight(1f), fontSize = 14.sp, color = NrlText)
                        Switch(checked = rememberMe, onCheckedChange = { rememberMe = it })
                    }
                    Button(
                        onClick = { dispatch(AppAction.Login(username, password, rememberMe)) },
                        modifier = Modifier.fillMaxWidth().testTag("local-login"),
                        enabled = username.isNotBlank() && password.isNotBlank() && accepted && !state.isLoggingIn,
                    ) {
                        if (state.isLoggingIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (state.isLoggingIn) stringResource(R.string.s_162585bb696fc017) else stringResource(R.string.s_5a048351a77fe88d))
                    }
                }
                TextButton(onClick = { guest = true }) { Text(stringResource(R.string.s_c9fa42966e754287)) }
            }
            if (state.isLoggedIn) TextButton(onClick = { dispatch(AppAction.Logout) }) { Text(stringResource(R.string.s_dc2bf3698eb51470)) }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.s_e3993781e8342402), color = NrlSecondary, fontSize = 11.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LegalConsentRow(
    accepted: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenEula: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (accepted) NrlBlue else Color.Transparent)
                .border(1.5.dp, if (accepted) NrlBlue else NrlSecondary, RoundedCornerShape(4.dp))
                .clickable { onToggle(!accepted) }
                .testTag("legal-consent"),
            contentAlignment = Alignment.Center,
        ) {
            if (accepted) {
                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                stringResource(R.string.s_d7ce794d0b865b91),
                fontSize = 12.sp,
                color = NrlSecondary,
                modifier = Modifier.clickable { onToggle(!accepted) },
            )
            Text(
                stringResource(R.string.s_4b7650cac67e39bf),
                fontSize = 12.sp,
                color = NrlBlue,
                modifier = Modifier.clickable(onClick = onOpenEula).testTag("login-eula"),
            )
            Text(
                stringResource(R.string.s_cd6ceb4a7e433d75),
                fontSize = 12.sp,
                color = NrlBlue,
                modifier = Modifier.clickable(onClick = onOpenPrivacy),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OidcWebLoginSheet(
    url: String,
    expectedOrigin: String,
    onToken: (String) -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var isLoading by remember(url) { mutableStateOf(true) }
    var loadError by remember(url) { mutableStateOf<String?>(null) }
    var reloadNonce by remember(url) { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = NrlBackground,
    ) {
        Column(Modifier.fillMaxWidth().height(600.dp).navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("OIDC 登录", fontWeight = FontWeight.SemiBold, color = NrlText, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("取消") }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (loadError == null) {
                    androidx.compose.runtime.key(reloadNonce) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                runCatching {
                                    runCatching {
                                        webViewRef?.stopLoading()
                                        webViewRef?.destroy()
                                    }
                                    WebView(context).apply {
                                        webViewRef = this
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        runCatching {
                                            CookieManager.getInstance().setAcceptCookie(true)
                                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                        }
                                        webViewClient = object : WebViewClient() {
                                            private var handled = false

                                            private fun inspect(targetUrl: String?): Boolean {
                                                if (handled) return true
                                                return when (val result = OidcCallbackParser.inspect(targetUrl, expectedOrigin)) {
                                                    is OidcCallbackResult.Token -> {
                                                        handled = true
                                                        post { onToken(result.token) }
                                                        true
                                                    }
                                                    is OidcCallbackResult.Error -> {
                                                        handled = true
                                                        post { onError(result.message) }
                                                        true
                                                    }
                                                    OidcCallbackResult.Ignore -> false
                                                }
                                            }

                                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                                                inspect(request?.url?.toString())

                                            override fun onPageStarted(view: WebView?, pageUrl: String?, favicon: Bitmap?) {
                                                if (!inspect(pageUrl)) {
                                                    isLoading = true
                                                }
                                            }

                                            override fun doUpdateVisitedHistory(view: WebView?, pageUrl: String?, isReload: Boolean) {
                                                super.doUpdateVisitedHistory(view, pageUrl, isReload)
                                                inspect(pageUrl)
                                            }

                                            override fun onPageFinished(view: WebView?, pageUrl: String?) {
                                                isLoading = false
                                                inspect(pageUrl)
                                            }

                                            override fun onReceivedError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                error: WebResourceError?,
                                            ) {
                                                if (request?.isForMainFrame == true && !handled) {
                                                    isLoading = false
                                                    loadError = error?.description?.toString()?.ifBlank { null } ?: "网页加载失败"
                                                }
                                            }

                                            override fun onReceivedSslError(
                                                view: WebView?,
                                                handler: SslErrorHandler?,
                                                error: android.net.http.SslError?,
                                            ) {
                                                handler?.cancel()
                                                if (!handled) {
                                                    isLoading = false
                                                    loadError = "SSL 证书校验失败，无法安全连接认证页面"
                                                }
                                            }
                                        }
                                        loadUrl(url)
                                    }
                                }.getOrElse { err ->
                                    isLoading = false
                                    loadError = err.message?.ifBlank { null } ?: "系统 WebView 不可用，无法打开 OIDC 登录页面"
                                    android.view.View(context)
                                }
                            },
                        )
                    }
                }

                if (isLoading && loadError == null) {
                    Box(Modifier.fillMaxSize().background(NrlBackground.copy(alpha = 0.65f)), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator()
                            Text("加载中...", color = NrlSecondary, fontSize = 13.sp)
                        }
                    }
                }

                loadError?.let { errorText ->
                    Column(
                        Modifier.fillMaxSize().background(NrlBackground).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Rounded.WarningAmber, null, tint = NrlOrange, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("加载失败", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = NrlText)
                        Spacer(Modifier.height(6.dp))
                        Text(errorText, fontSize = 13.sp, color = NrlSecondary, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(onClick = {
                            runCatching {
                                webViewRef?.stopLoading()
                                webViewRef?.destroy()
                            }
                            webViewRef = null
                            loadError = null
                            isLoading = true
                            reloadNonce++
                        }) {
                            Text("重试")
                        }
                    }
                }
            }
        }
    }
}
