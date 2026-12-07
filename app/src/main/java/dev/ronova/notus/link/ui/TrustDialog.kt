package dev.ronova.notus.link.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ronova.notus.link.MainViewModel
import dev.ronova.notus.link.R
import dev.ronova.notus.link.net.Pinning

/** Shown whenever a server is about to be saved: this is where the certificate fingerprint gets confirmed (pinned). */
@Composable
fun TrustDialog(vm: MainViewModel) {
    val p = vm.trustPrompt ?: return
    AlertDialog(
        onDismissRequest = { vm.dismissTrust() },
        title = { Text(stringResource(R.string.trust_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium)
                Text(p.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (p.fp.isNotEmpty()) {
                    Text(stringResource(R.string.trust_fp), style = MaterialTheme.typography.labelMedium)
                    Text(Pinning.prettyLines(p.fp), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp)
                    Text(
                        stringResource(if (p.fromQr) R.string.trust_qr else R.string.trust_manual),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(stringResource(R.string.trust_plain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.confirmTrust() }) { Text(stringResource(R.string.trust_confirm)) } },
        dismissButton = { TextButton(onClick = { vm.dismissTrust() }) { Text(stringResource(R.string.cancel)) } },
    )
}
