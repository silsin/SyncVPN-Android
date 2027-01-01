package com.protonvpn.android.syncvpn

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.protonvpn.android.R
import me.proton.core.compose.theme.ProtonTheme

/** Asks the user to confirm before signing out. */
@Composable
fun SyncVpnLogoutDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ProtonTheme.colors.backgroundSecondary,
        title = { Text(stringResource(R.string.sv_logout_confirm_title), color = ProtonTheme.colors.textNorm) },
        text = { Text(stringResource(R.string.sv_logout_confirm_message), color = ProtonTheme.colors.textWeak) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.sv_settings_logout), color = ProtonTheme.colors.notificationError)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = ProtonTheme.colors.textNorm)
            }
        },
    )
}
