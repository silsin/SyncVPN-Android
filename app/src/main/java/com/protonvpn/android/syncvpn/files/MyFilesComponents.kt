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
package com.protonvpn.android.syncvpn.files

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protonvpn.android.base.ui.vpnGreen
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR

internal val FieldShape = RoundedCornerShape(18.dp)
internal val Amber = Color(0xFFE0A33A)

@Composable
internal fun filesGreen() = ProtonTheme.colors.vpnGreen

@Composable
internal fun cardColor() = ProtonTheme.colors.backgroundSecondary

@Composable
internal fun cardBorder(alpha: Float = 0.18f) = BorderStroke(1.dp, filesGreen().copy(alpha = alpha))

/** Big green pill used for the main action of every screen ("Continue", "Unlock", "Upload"). */
@Composable
internal fun PrimaryPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: Int? = null,
    height: Dp = 60.dp,
) {
    val green = filesGreen()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) green else green.copy(alpha = 0.4f))
            .clickable(enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 28.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(color = Color(0xFF04130A), strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
        } else {
            if (icon != null) {
                Icon(painterResource(icon), null, tint = Color(0xFF04130A), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, color = Color(0xFF04130A), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** Dark pill with a green hairline ("New folder", "Save recovery file"). */
@Composable
internal fun OutlinePill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (() -> Unit)? = null,
    height: Dp = 60.dp,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(cardColor())
            .border(cardBorder(0.3f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(10.dp))
        }
        Text(text, color = ProtonTheme.colors.textNorm, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Labelled text field in the SyncVPN dark style. */
@Composable
internal fun VaultField(
    label: String?,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    password: Boolean = false,
    focusedLook: Boolean = false,
    enabled: Boolean = true,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
    onDone: (() -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null,
    singleLine: Boolean = true,
    minHeight: Dp = 52.dp,
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    val green = filesGreen()
    val borderColor = when {
        isError -> ProtonTheme.colors.notificationError
        focusedLook -> green
        else -> green.copy(alpha = 0.2f)
    }
    Column(modifier) {
        if (label != null) {
            Text(label, color = ProtonTheme.colors.textNorm, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = TextStyle(color = ProtonTheme.colors.textNorm, fontSize = 16.sp),
            cursorBrush = SolidColor(green),
            visualTransformation = if (password && !visible) PasswordVisualTransformation('●') else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
                imeAction = imeAction,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }, onGo = { onDone?.invoke() }),
            decorationBox = { inner ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(minHeight)
                        .clip(FieldShape)
                        .background(cardColor())
                        .border(1.dp, borderColor, FieldShape)
                        .padding(horizontal = 20.dp),
                ) {
                    if (leading != null) {
                        leading()
                        Spacer(Modifier.width(14.dp))
                    }
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) {
                            Text(placeholder, color = ProtonTheme.colors.textWeak, fontSize = 16.sp)
                        }
                        inner()
                    }
                    if (password) {
                        Icon(
                            painter = painterResource(if (visible) CoreR.drawable.ic_proton_eye_slash else CoreR.drawable.ic_proton_eye),
                            contentDescription = null,
                            tint = ProtonTheme.colors.textWeak,
                            modifier = Modifier
                                .size(24.dp)
                                .clickable { visible = !visible },
                        )
                    }
                }
            },
        )
    }
}

/** Rounded square with a green icon (the lock tile of the setup and unlock screens). */
@Composable
internal fun LockTile(size: Dp, iconSize: Dp, modifier: Modifier = Modifier) {
    val green = filesGreen()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.27f))
            .background(cardColor())
            .border(1.dp, green.copy(alpha = 0.22f), RoundedCornerShape(size * 0.27f)),
    ) {
        Icon(painterResource(CoreR.drawable.ic_proton_lock), null, tint = green, modifier = Modifier.size(iconSize))
    }
}

/** Header row used by every screen: back arrow plus the "My Files" title. */
@Composable
internal fun BackTitleRow(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Icon(
            painter = painterResource(CoreR.drawable.ic_proton_arrow_left),
            contentDescription = null,
            tint = ProtonTheme.colors.textNorm,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onBack),
        )
        Spacer(Modifier.width(18.dp))
        Text(title, color = ProtonTheme.colors.textNorm, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Three vertical dots, drawn (no icon resource for it in the icon set). */
@Composable
internal fun MoreIcon(tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(24.dp)
            .drawBehind {
                val r = 2.2.dp.toPx()
                val cx = size.width / 2
                listOf(0.2f, 0.5f, 0.8f).forEach { f -> drawCircle(tint, r, Offset(cx, size.height * f)) }
            }
    )
}

/** Folder with a small plus, drawn on top of the folder icon. */
@Composable
internal fun FolderPlusIcon(tint: Color, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(26.dp)) {
        Icon(painterResource(CoreR.drawable.ic_proton_folder), null, tint = tint, modifier = Modifier.size(26.dp))
        Box(
            Modifier
                .size(26.dp)
                .drawBehind {
                    val c = Offset(size.width / 2, size.height * 0.58f)
                    val l = 4.5.dp.toPx()
                    val w = 2.dp.toPx()
                    drawLine(tint, Offset(c.x - l, c.y), Offset(c.x + l, c.y), w, StrokeCap.Round)
                    drawLine(tint, Offset(c.x, c.y - l), Offset(c.x, c.y + l), w, StrokeCap.Round)
                }
        )
    }
}

/** Thin green progress bar on a dark track. */
@Composable
internal fun ThinProgress(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp, color: Color = filesGreen()) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF12261C))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0.01f, 1f))
                .height(height)
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(color, color.copy(alpha = 0.85f))))
        )
    }
}

@Composable
internal fun ErrorText(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    Text(text, color = ProtonTheme.colors.notificationError, fontSize = 14.sp, modifier = modifier.padding(top = 8.dp))
}
