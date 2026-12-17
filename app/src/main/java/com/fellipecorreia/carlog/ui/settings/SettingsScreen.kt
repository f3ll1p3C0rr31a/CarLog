package com.fellipecorreia.carlog.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.BuildConfig
import com.fellipecorreia.carlog.backup.BackupManager
import com.fellipecorreia.carlog.backup.BackupSummary
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.components.ConfirmDialog
import com.fellipecorreia.carlog.ui.components.FormScaffold
import kotlinx.coroutines.launch
import java.time.LocalDate

class SettingsViewModel(private val backup: BackupManager) : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var lastBackup by mutableStateOf(backup.lastBackupDate())
        private set

    fun export(uri: Uri) = perform("Backup salvo") { backup.export(uri) }

    fun restore(uri: Uri) = perform("Backup restaurado") { backup.restore(uri) }

    private fun perform(success: String, action: suspend () -> BackupSummary) {
        viewModelScope.launch {
            busy = true
            message = try {
                val summary = action()
                "$success: ${summary.vehicles} veículo(s), ${summary.services} manutenção(ões)."
            } catch (e: Exception) {
                "Falhou: ${e.message ?: e.javaClass.simpleName}"
            }
            lastBackup = backup.lastBackupDate()
            busy = false
        }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm = carLogViewModel { SettingsViewModel(it.backup) }
    val snackbar = remember { SnackbarHostState() }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(vm::export) }
    // Qualquer tipo: muitos gerenciadores de arquivo não marcam .json como JSON.
    // O conteúdo é validado antes de apagar qualquer coisa.
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> pendingRestore = uri }

    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    FormScaffold(title = "Configurações", onBack = onBack, snackbarHostState = snackbar) {
        Text("Backup", style = MaterialTheme.typography.titleLarge)
        Text(
            "Os dados ficam só neste celular. Salve um backup de vez em quando numa pasta " +
                "que saia dele (Nextcloud, Drive) — se o celular for perdido ou o app " +
                "desinstalado, é o que permite recuperar o histórico.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            vm.lastBackup?.let { "Último backup: ${Format.date(it)}" } ?: "Nenhum backup feito ainda.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (vm.lastBackup == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { exportLauncher.launch("carlog-backup-${LocalDate.now()}.json") },
            enabled = !vm.busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.Backup, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Salvar backup")
        }
        OutlinedButton(
            onClick = { restoreLauncher.launch(arrayOf("*/*")) },
            enabled = !vm.busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.Restore, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Restaurar backup")
        }

        Text(
            "CarLog ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(top = 24.dp),
        )
    }

    pendingRestore?.let { uri ->
        ConfirmDialog(
            title = "Restaurar backup?",
            text = "Todos os dados atuais deste celular serão substituídos pelos do arquivo.",
            confirmLabel = "Restaurar",
            onConfirm = {
                pendingRestore = null
                vm.restore(uri)
            },
            onDismiss = { pendingRestore = null },
        )
    }
}
