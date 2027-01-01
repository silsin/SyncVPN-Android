/*
 * Copyright (c) 2026 SyncVPN
 *
 * This file is part of SyncVPN, a derivative work of ProtonVPN (Copyright (c) Proton AG).
 *
 * SyncVPN is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SyncVPN is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with SyncVPN.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.protonvpn.android.syncvpn

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.utils.openUrl
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR

private val Muted = Color(0xFF9AA8A0)
private val BtnA = Color(0xFF3F7F43)
private val BtnB = Color(0xFF4F9A53)
private const val SITE_URL = "https://syncvpn.com"

/** Dark page with a green glow at the top, centered column, used by every sign-in / sign-up step. */
@Composable
fun AuthBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val green = ProtonTheme.colors.vpnGreen
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ProtonTheme.colors.backgroundNorm)
            .background(
                Brush.verticalGradient(
                    0f to green.copy(alpha = 0.30f),
                    0.35f to green.copy(alpha = 0.07f),
                    0.65f to Color.Transparent,
                )
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .widthIn(max = 480.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            content()
        }
    }
}

/** The app's own launcher icon (works for adaptive icons on every flavor). */
@Composable
fun AuthShield(size: Int = 66) {
    val context = LocalContext.current
    val icon = remember(context) {
        context.packageManager.getApplicationIcon(context.packageName).toBitmap(256, 256).asImageBitmap()
    }
    val shape = RoundedCornerShape((size * 0.24f).dp)
    Image(
        bitmap = icon,
        contentDescription = null,
        modifier = Modifier
            .size(size.dp)
            .shadow(24.dp, shape, spotColor = ProtonTheme.colors.vpnGreen)
            .clip(shape),
    )
}

@Composable
fun AuthTitle(title: String, subtitle: String?) {
    Text(
        text = title,
        color = ProtonTheme.colors.textNorm,
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    if (subtitle != null) {
        Text(
            text = subtitle,
            color = Muted,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
fun AuthField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    password: Boolean = false,
    enabled: Boolean = true,
    isError: Boolean = false,
    helper: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
) {
    val green = ProtonTheme.colors.vpnGreen
    var visible by rememberSaveable { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Column(modifier = modifier.fillMaxWidth()) {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(ProtonTheme.colors.backgroundSecondary)
                .border(1.dp, if (isError) Color(0xFFFF6B6B) else green.copy(alpha = 0.55f), shape)
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Box(Modifier.weight(1f)) {
                if (value.isEmpty() && placeholder != null) {
                    Text(placeholder, color = Muted.copy(alpha = 0.6f), fontSize = 17.sp)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = TextStyle(color = ProtonTheme.colors.textNorm, fontSize = 17.sp),
                    cursorBrush = SolidColor(green),
                    visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (password) KeyboardType.Password else keyboardType,
                        imeAction = imeAction,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (password) {
                Icon(
                    painter = painterResource(if (visible) CoreR.drawable.ic_proton_eye_slash else CoreR.drawable.ic_proton_eye),
                    contentDescription = null,
                    tint = Muted,
                    modifier = Modifier.size(22.dp).clickable { visible = !visible },
                )
            }
        }
        if (helper != null) {
            Text(
                helper,
                color = if (isError) Color(0xFFFF6B6B) else Muted,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        }
    }
}

@Composable
fun AuthPrimaryButton(text: String, onClick: () -> Unit, enabled: Boolean = true, loading: Boolean = false) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(BtnA, BtnB)).let { if (enabled) it else SolidColor(BtnA.copy(alpha = 0.45f)) })
            .clickable(enabled = enabled && !loading, onClick = onClick),
    ) {
        if (loading) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        else Text(text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun AuthOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.18f))
            .border(1.dp, if (accent) green else green.copy(alpha = 0.22f), shape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        leading?.invoke()
        if (leading != null) Spacer(Modifier.width(10.dp))
        Text(
            text,
            color = if (accent) green else ProtonTheme.colors.textNorm,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun AuthOrDivider() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Box(Modifier.weight(1f).height(1.dp).background(Muted.copy(alpha = 0.2f)))
        Text(stringResource(R.string.sv_login_or), color = Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Muted.copy(alpha = 0.2f)))
    }
}

@Composable
private fun GoogleGlyph() {
    Text("G", color = Color(0xFFEA4335), fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun AuthBottomLink(prefix: String, action: String, onClick: () -> Unit) {
    Text(
        text = buildAnnotatedString {
            append("$prefix ")
            withStyle(SpanStyle(color = ProtonTheme.colors.vpnGreen, fontWeight = FontWeight.Bold)) { append(action) }
        },
        color = Muted,
        fontSize = 16.sp,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 16.dp),
    )
}

// ---- Steps ----

@Composable
fun WelcomeStep(onLogIn: () -> Unit, onCreateAccount: () -> Unit) {
    val green = ProtonTheme.colors.vpnGreen
    val context = LocalContext.current
    Spacer(Modifier.height(72.dp))
    AuthShield()
    Spacer(Modifier.height(22.dp))
    AuthTitle(stringResource(R.string.sv_welcome_title), stringResource(R.string.sv_welcome_subtitle))
    Spacer(Modifier.height(34.dp))
    WelcomeCard(
        icon = CoreR.drawable.ic_proton_arrow_in_to_rectangle,
        title = stringResource(R.string.sv_welcome_have_account),
        subtitle = stringResource(R.string.sv_welcome_have_account_sub),
        button = { AuthPrimaryButton(stringResource(R.string.sv_welcome_log_in), onLogIn) },
    )
    Spacer(Modifier.height(14.dp))
    WelcomeCard(
        icon = CoreR.drawable.ic_proton_user_plus,
        title = stringResource(R.string.sv_welcome_no_account),
        subtitle = stringResource(R.string.sv_welcome_no_account_sub),
        button = { AuthOutlinedButton(stringResource(R.string.sv_welcome_create), onCreateAccount, accent = true) },
    )
    Spacer(Modifier.height(56.dp))
    Text(stringResource(R.string.sv_welcome_secure), color = Muted, fontSize = 14.sp)
    Text(
        text = stringResource(R.string.sv_welcome_help),
        color = green,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.clickable { context.openUrl(SITE_URL) }.padding(vertical = 14.dp),
    )
}

@Composable
private fun WelcomeCard(icon: Int, title: String, subtitle: String, button: @Composable () -> Unit) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ProtonTheme.colors.backgroundSecondary.copy(alpha = 0.8f))
            .border(1.dp, green.copy(alpha = 0.18f), shape)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(green.copy(alpha = 0.12f))
                    .border(1.dp, green.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
            ) {
                Icon(painterResource(icon), contentDescription = null, tint = green, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, color = ProtonTheme.colors.textNorm, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Muted, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        button()
    }
}

@Composable
fun SignInStep(
    state: LoginUiState,
    errorText: String?,
    onEmailLogin: (String, String) -> Unit,
    onForgotPassword: () -> Unit,
    onGoogle: () -> Unit,
    onUseCode: () -> Unit,
    onCreateAccount: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    Spacer(Modifier.height(56.dp))
    AuthShield()
    Spacer(Modifier.height(18.dp))
    AuthTitle(stringResource(R.string.sv_signin_title), stringResource(R.string.sv_signin_subtitle))
    Spacer(Modifier.height(24.dp))
    AuthField(
        label = stringResource(R.string.sv_login_email),
        value = email,
        onValueChange = { email = it },
        placeholder = "you@example.com",
        enabled = !state.isLoading,
        keyboardType = KeyboardType.Email,
    )
    Spacer(Modifier.height(14.dp))
    AuthField(
        label = stringResource(R.string.sv_login_password),
        value = password,
        onValueChange = { password = it },
        password = true,
        enabled = !state.isLoading,
        isError = errorText != null,
        helper = errorText,
        imeAction = ImeAction.Done,
    )
    Text(
        text = stringResource(R.string.sv_signin_forgot),
        color = ProtonTheme.colors.vpnGreen,
        fontSize = 15.sp,
        textAlign = TextAlign.End,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onForgotPassword)
            .padding(top = 10.dp, bottom = 14.dp),
    )
    AuthPrimaryButton(
        text = stringResource(R.string.sv_login_button),
        onClick = { onEmailLogin(email, password) },
        enabled = email.isNotBlank() && password.isNotEmpty(),
        loading = state.isLoading,
    )
    AuthOrDivider()
    AuthOutlinedButton(stringResource(R.string.sv_signin_google), onGoogle, leading = { GoogleGlyph() }, enabled = !state.isLoading)
    // The "Sign in with a login code" link is hidden on purpose; onUseCode stays for the code screen.
    Spacer(Modifier.height(24.dp))
    AuthBottomLink(stringResource(R.string.sv_signin_new), stringResource(R.string.sv_welcome_create_plain), onCreateAccount)
}

/** "Sign in with a code": same look as the email sign-in step. */
@Composable
fun CodeSignInStep(
    state: LoginUiState,
    errorText: String?,
    codeLength: Int,
    onCodeLogin: (String) -> Unit,
    onUseEmail: () -> Unit,
    onBrowserLogin: () -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    Spacer(Modifier.height(56.dp))
    AuthShield()
    Spacer(Modifier.height(18.dp))
    AuthTitle(stringResource(R.string.sv_signin_code_title), stringResource(R.string.sv_signin_code_subtitle))
    Spacer(Modifier.height(24.dp))
    AuthField(
        label = stringResource(R.string.sv_login_code_label),
        value = code,
        onValueChange = { code = it.filter { c -> c.isLetterOrDigit() }.take(codeLength).uppercase() },
        placeholder = "X".repeat(codeLength),
        enabled = !state.isLoading,
        isError = errorText != null,
        helper = errorText ?: stringResource(R.string.sv_signin_code_hint),
        imeAction = ImeAction.Done,
    )
    Spacer(Modifier.height(18.dp))
    AuthPrimaryButton(
        text = stringResource(R.string.sv_login_button),
        onClick = { onCodeLogin(code) },
        enabled = code.length == codeLength,
        loading = state.isLoading,
    )
    AuthOrDivider()
    AuthOutlinedButton(
        stringResource(R.string.sv_login_browser),
        onBrowserLogin,
        leading = {
            Icon(
                painterResource(CoreR.drawable.ic_proton_arrow_out_square),
                contentDescription = null,
                tint = ProtonTheme.colors.vpnGreen,
                modifier = Modifier.size(20.dp),
            )
        },
        enabled = !state.isLoading,
    )
    Text(
        text = stringResource(R.string.sv_login_use_email),
        color = Muted,
        fontSize = 14.sp,
        textDecoration = TextDecoration.Underline,
        modifier = Modifier.clickable(onClick = onUseEmail).padding(top = 18.dp),
    )
    Spacer(Modifier.height(24.dp))
}

@Composable
fun SignUpStep(
    state: LoginUiState,
    errorText: String? = null,
    onCreateAccount: () -> Unit,
    onGoogle: () -> Unit,
    onSignIn: () -> Unit,
) {
    val context = LocalContext.current
    Spacer(Modifier.height(56.dp))
    AuthShield()
    Spacer(Modifier.height(18.dp))
    AuthTitle(stringResource(R.string.sv_signup_title), stringResource(R.string.sv_signup_subtitle))
    Spacer(Modifier.height(24.dp))
    SignUpPoint(CoreR.drawable.ic_proton_globe, stringResource(R.string.sv_signup_point_web))
    SignUpPoint(CoreR.drawable.ic_proton_tag, stringResource(R.string.sv_signup_point_free))
    SignUpPoint(CoreR.drawable.ic_proton_arrow_right_arrow_left, stringResource(R.string.sv_signup_point_auto))
    Spacer(Modifier.height(22.dp))
    AuthPrimaryButton(stringResource(R.string.sv_signup_create), onCreateAccount, loading = state.isLoading)
    if (errorText != null) {
        Text(
            text = errorText,
            color = ProtonTheme.colors.notificationError,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
    AuthOrDivider()
    AuthOutlinedButton(stringResource(R.string.sv_signup_google), onGoogle, leading = { GoogleGlyph() }, enabled = !state.isLoading)
    Text(
        text = buildAnnotatedString {
            append(stringResource(R.string.sv_signup_legal_1) + " ")
            withStyle(SpanStyle(textDecoration = TextDecoration.Underline, color = ProtonTheme.colors.textNorm)) {
                append(stringResource(R.string.sv_signup_terms))
            }
            append(" " + stringResource(R.string.sv_signup_legal_2) + " ")
            withStyle(SpanStyle(textDecoration = TextDecoration.Underline, color = ProtonTheme.colors.textNorm)) {
                append(stringResource(R.string.sv_signup_privacy))
            }
            append(".")
        },
        color = Muted,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.clickable { context.openUrl(SITE_URL) }.padding(top = 16.dp, start = 6.dp, end = 6.dp),
    )
    AuthBottomLink(stringResource(R.string.sv_signup_have_account), stringResource(R.string.sv_signup_sign_in), onSignIn)
}

@Composable
private fun SignUpPoint(@androidx.annotation.DrawableRes icon: Int, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp, horizontal = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(36.dp).clip(CircleShape).background(ProtonTheme.colors.vpnGreen.copy(alpha = 0.16f)),
        ) {
            Icon(painterResource(icon), null, tint = ProtonTheme.colors.vpnGreen, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(text, color = ProtonTheme.colors.textNorm, fontSize = 15.sp)
    }
}

/** Shown while the user finishes sign-up / sign-in in the browser; the app polls the server meanwhile. */
@Composable
fun WebWaitingStep(url: String, expiresAtMs: Long, register: Boolean, onReopen: () -> Unit, onCancel: () -> Unit) {
    val green = ProtonTheme.colors.vpnGreen
    val context = LocalContext.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(expiresAtMs) {
        while (true) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000)
        }
    }
    val left = ((expiresAtMs - now) / 1000L).coerceAtLeast(0L)
    Spacer(Modifier.height(64.dp))
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(84.dp)) {
        CircularProgressIndicator(color = green, trackColor = green.copy(alpha = 0.2f), strokeWidth = 3.dp, modifier = Modifier.fillMaxSize())
        Icon(painterResource(CoreR.drawable.ic_proton_globe), null, tint = green, modifier = Modifier.size(32.dp))
    }
    Spacer(Modifier.height(22.dp))
    AuthTitle(
        stringResource(R.string.sv_web_title),
        stringResource(if (register) R.string.sv_web_wait_register else R.string.sv_web_wait_login),
    )
    Spacer(Modifier.height(22.dp))
    WaitStepRow(done = true, number = 1, text = stringResource(R.string.sv_web_step_opened), current = false)
    WaitStepRow(
        done = false, number = 2, current = true,
        text = stringResource(if (register) R.string.sv_web_step_register else R.string.sv_web_step_login),
    )
    WaitStepRow(done = false, number = 3, text = stringResource(R.string.sv_web_step_back), current = false)
    Spacer(Modifier.height(16.dp))
    Text(
        text = stringResource(R.string.sv_web_expires, left / 60, left % 60),
        color = Muted,
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.18f))
            .padding(12.dp),
    )
    Spacer(Modifier.height(22.dp))
    AuthPrimaryButton(stringResource(R.string.sv_web_reopen), onReopen)
    Spacer(Modifier.height(10.dp))
    AuthOutlinedButton(stringResource(R.string.sv_web_copy_link), {
        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("SyncVPN", url))
        android.widget.Toast.makeText(context, R.string.sv_web_link_copied, android.widget.Toast.LENGTH_SHORT).show()
    })
    Text(
        text = stringResource(R.string.sv_cancel),
        color = Muted,
        fontSize = 16.sp,
        modifier = Modifier.clickable(onClick = onCancel).padding(vertical = 18.dp, horizontal = 24.dp),
    )
}

@Composable
private fun WaitStepRow(done: Boolean, number: Int, text: String, current: Boolean) {
    val green = ProtonTheme.colors.vpnGreen
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp, horizontal = 4.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (done) green else Color.Transparent)
                .border(if (current) 2.dp else 1.dp, if (done || current) green else Muted.copy(alpha = 0.5f), CircleShape),
        ) {
            if (done) Icon(painterResource(CoreR.drawable.ic_proton_checkmark), null, tint = Color.White, modifier = Modifier.size(16.dp))
            else Text("$number", color = if (current) green else Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, color = if (current || done) ProtonTheme.colors.textNorm else Muted, fontSize = 15.sp)
    }
}

/** Brief success screen before the login activity closes. */
@Composable
fun WebDoneStep() {
    val green = ProtonTheme.colors.vpnGreen
    Spacer(Modifier.height(190.dp))
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(84.dp).clip(CircleShape).background(green)) {
        Icon(painterResource(CoreR.drawable.ic_proton_checkmark), null, tint = Color.White, modifier = Modifier.size(44.dp))
    }
    Spacer(Modifier.height(22.dp))
    AuthTitle(stringResource(R.string.sv_web_done_title), stringResource(R.string.sv_web_done_subtitle))
}

@Composable
private fun Stepper() {
    val green = ProtonTheme.colors.vpnGreen
    val labels = listOf(R.string.sv_signup_step_email, R.string.sv_signup_step_signup, R.string.sv_signup_step_plan)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { index, res ->
            val active = index == 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, if (active) green else Muted.copy(alpha = 0.5f), CircleShape),
                ) {
                    Text("${index + 1}", color = if (active) green else Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(res),
                    color = if (active) ProtonTheme.colors.textNorm else Muted,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

// ---- Password recovery ----

/** Length of the recovery verification code that the backend e-mails. */
const val RECOVERY_CODE_LENGTH = 6

@Composable
private fun RecoveryBackRow(label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 28.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 2.dp),
        ) {
            Icon(painterResource(CoreR.drawable.ic_proton_arrow_left), contentDescription = null, tint = Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, color = Muted, fontSize = 15.sp)
        }
    }
}

@Composable
private fun RecoveryIconTile(icon: Int, round: Boolean = false) {
    val green = ProtonTheme.colors.vpnGreen
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(64.dp)
            .clip(if (round) CircleShape else RoundedCornerShape(20.dp))
            .background(green.copy(alpha = 0.16f)),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = green, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun RecoveryHeading(title: String, description: androidx.compose.ui.text.AnnotatedString, center: Boolean = false) {
    val align = if (center) TextAlign.Center else TextAlign.Start
    Text(title, color = ProtonTheme.colors.textNorm, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, textAlign = align, modifier = Modifier.fillMaxWidth())
    Text(
        description,
        color = Muted,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        textAlign = align,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

/** Step 1: ask for the e-mail address. */
@Composable
fun RecoveryEmailStep(
    state: LoginUiState,
    errorText: String?,
    onSend: (String) -> Unit,
    onBack: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxWidth()) {
        RecoveryBackRow(stringResource(R.string.sv_recovery_back_to_signin), onBack)
        RecoveryIconTile(CoreR.drawable.ic_proton_lock)
        Spacer(Modifier.height(18.dp))
        RecoveryHeading(
            stringResource(R.string.sv_recovery_forgot_title),
            androidx.compose.ui.text.AnnotatedString(stringResource(R.string.sv_recovery_email_description)),
        )
        Spacer(Modifier.height(24.dp))
        AuthField(
            label = stringResource(R.string.sv_login_email),
            value = email,
            onValueChange = { email = it },
            enabled = !state.isLoading,
            isError = errorText != null,
            helper = errorText,
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Done,
        )
        Spacer(Modifier.height(20.dp))
        AuthPrimaryButton(
            text = stringResource(R.string.sv_recovery_send_code),
            onClick = { onSend(email) },
            enabled = email.isNotBlank(),
            loading = state.isLoading,
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AuthBottomLink(stringResource(R.string.sv_recovery_remembered), stringResource(R.string.sv_login_button), onBack)
        }
    }
}

/** Step 2: six boxes for the e-mailed verification code. */
@Composable
fun RecoveryCodeStep(
    email: String,
    state: LoginUiState,
    errorText: String?,
    onVerify: (String) -> Unit,
    onResend: () -> Unit,
    onBack: () -> Unit,
) {
    val green = ProtonTheme.colors.vpnGreen
    var code by rememberSaveable { mutableStateOf("") }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(modifier = Modifier.fillMaxWidth()) {
        RecoveryBackRow(stringResource(R.string.sv_recovery_change_email), onBack)
        RecoveryIconTile(CoreR.drawable.ic_proton_envelope)
        Spacer(Modifier.height(18.dp))
        RecoveryHeading(
            stringResource(R.string.sv_recovery_check_title),
            buildAnnotatedString {
                append(stringResource(R.string.sv_recovery_check_prefix))
                append(" ")
                withStyle(SpanStyle(color = ProtonTheme.colors.textNorm, fontWeight = FontWeight.Medium)) { append(email) }
                append(". ")
                append(stringResource(R.string.sv_recovery_check_suffix))
            },
        )
        Spacer(Modifier.height(24.dp))
        BasicTextField(
            value = code,
            onValueChange = { code = it.filter { c -> c.isLetterOrDigit() }.take(RECOVERY_CODE_LENGTH).uppercase() },
            enabled = !state.isLoading,
            singleLine = true,
            textStyle = TextStyle(color = Color.Transparent),
            cursorBrush = SolidColor(Color.Transparent),
            keyboardOptions = KeyboardOptions(
                capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            decorationBox = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    repeat(RECOVERY_CODE_LENGTH) { i ->
                        val active = i == code.length && !state.isLoading
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .clip(shape)
                                .background(ProtonTheme.colors.backgroundSecondary)
                                .border(
                                    1.dp,
                                    when {
                                        errorText != null -> Color(0xFFFF6B6B)
                                        active || i < code.length -> green
                                        else -> green.copy(alpha = 0.25f)
                                    },
                                    shape,
                                ),
                        ) {
                            Text(
                                code.getOrNull(i)?.toString().orEmpty(),
                                color = ProtonTheme.colors.textNorm,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            },
        )
        if (errorText != null) {
            Text(errorText, color = Color(0xFFFF6B6B), fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        }
        Spacer(Modifier.height(20.dp))
        AuthPrimaryButton(
            text = stringResource(R.string.sv_recovery_verify),
            onClick = { onVerify(code) },
            enabled = code.length == RECOVERY_CODE_LENGTH,
            loading = state.isLoading,
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AuthBottomLink(stringResource(R.string.sv_recovery_didnt_get), stringResource(R.string.sv_recovery_resend), onResend)
        }
    }
}

/** Step 3: confirmation. */
@Composable
fun RecoveryDoneStep(onBackToSignIn: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(72.dp))
        RecoveryIconTile(CoreR.drawable.ic_proton_checkmark, round = true)
        Spacer(Modifier.height(18.dp))
        RecoveryHeading(
            stringResource(R.string.sv_recovery_done_title),
            androidx.compose.ui.text.AnnotatedString(stringResource(R.string.sv_recovery_done_desc)),
            center = true,
        )
        Spacer(Modifier.height(28.dp))
        AuthPrimaryButton(text = stringResource(R.string.sv_recovery_back_to_signin), onClick = onBackToSignIn)
    }
}
