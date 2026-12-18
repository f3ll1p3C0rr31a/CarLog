package com.fellipecorreia.carlog.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.BuildConfig
import com.fellipecorreia.carlog.backup.BackupManager
import com.fellipecorreia.carlog.backup.BackupSummary
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.components.ConfirmDialog
import com.fellipecorreia.carlog.ui.components.FormScaffold
import com.fellipecorreia.carlog.work.AutoBackup
import com.fellipecorreia.carlog.work.Notifications
import com.fellipecorreia.carlog.work.Reminders
import kotlinx.coroutines.launch
import java.time.LocalDate

class SettingsViewModel(
    private val backup: BackupManager,
    private val autoBackup: AutoBackup,
    private val reminders: Reminders,
) : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var lastBackup by mutableStateOf(backup.lastBackupDate())
        private set
    var autoFolder by mutableStateOf<String?>(null)
        private set
    var autoEnabled by mutableStateOf(false)
        private set
    var autoLastSaved by mutableStateOf<LocalDate?>(null)
        private set
    var autoError by mutableStateOf<String?>(null)
        private set

    init {
        refresh()
    }

    private fun refresh() {
        lastBackup = backup.lastBackupDate()
        autoEnabled = autoBackup.folder != null
        autoFolder = autoBackup.folderName()
        autoLastSaved = autoBackup.lastSaved
        autoError = autoBackup.lastError
    }

    fun export(uri: Uri) = perform { "Backup salvo: " + backup.export(uri).text + "." }

    fun restore(uri: Uri) = perform { "Backup restaurado: " + backup.restore(uri).text + "." }

    fun importAdding(uri: Uri) = perform {
        val added: BackupSummary = backup.importAdding(uri)
        if (added.isEmpty) "Nada novo: tudo o que está no arquivo já estava no app."
        else "Importado: " + added.text + " novos."
    }

    fun enableAuto(uri: Uri) = perform {
        autoBackup.enable(uri)
        describe(autoBackup.run(), "Backup automático ligado")
    }

    fun runAutoNow() = perform { describe(autoBackup.run(), "Backup automático") }

    fun disableAuto() = perform {
        autoBackup.disable()
        "Backup automático desligado."
    }

    fun checkReminders() = perform {
        reminders.check()
        "Lembretes verificados."
    }

    private fun describe(outcome: AutoBackup.Outcome, prefix: String) = when (outcome) {
        is AutoBackup.Outcome.Saved -> "$prefix: ${outcome.fileName} salvo."
        AutoBackup.Outcome.Unchanged -> "$prefix: nada mudou desde o último."
        AutoBackup.Outcome.Disabled -> "$prefix: escolha uma pasta."
        is AutoBackup.Outcome.Failed -> "$prefix falhou: ${outcome.message}"
    }

    private fun perform(action: suspend () -> String) {
        viewModelScope.launch {
            busy = true
            message = try {
                action()
            } catch (e: Exception) {
                "Falhou: ${e.message ?: e.javaClass.simpleName}"
            }
            refresh()
            busy = false
        }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm = carLogViewModel { SettingsViewModel(it.backup, it.autoBackup, it.reminders) }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }
    var notificationsOn by remember { mutableStateOf(Notifications.canPost(context)) }
    // Volta das configurações do Android com a permissão talvez mudada.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notificationsOn = Notifications.canPost(context) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> uri?.let(vm::export) }
    // Qualquer tipo: muitos gerenciadores de arquivo não marcam .zip e .json
    // direito. O conteúdo é validado antes de mexer em qualquer dado.
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> pendingRestore = uri }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(vm::importAdding) }
    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let(vm::enableAuto) }

    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    FormScaffold(title = "Configurações", onBack = onBack, snackbarHostState = snackbar) {
        Text("Backup automático", style = MaterialTheme.typography.titleLarge)
        Text(
            "Uma vez por dia, se algo mudou, o app salva um backup (.zip, com os anexos) na pasta " +
                "escolhida e guarda os 10 mais recentes. Escolha uma pasta que saia do celular, " +
                "como uma sincronizada com o Nextcloud ou o Syncthing.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (vm.autoEnabled) {
            Text(
                listOfNotNull(
                    "Pasta: ${vm.autoFolder ?: "(sem acesso)"}",
                    vm.autoLastSaved?.let { "Último automático: ${Format.date(it)}" },
                ).joinToString("\n"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            vm.autoError?.let {
                Text("Último erro: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = vm::runAutoNow, enabled = !vm.busy) { Text("Salvar agora") }
                OutlinedButton(onClick = { folderLauncher.launch(null) }, enabled = !vm.busy) { Text("Trocar pasta") }
            }
            TextButton(onClick = vm::disableAuto, enabled = !vm.busy) { Text("Desligar backup automático") }
        } else {
            Text("Desligado.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            WideButton(Icons.Outlined.CreateNewFolder, "Escolher pasta e ligar", enabled = !vm.busy, primary = true) {
                folderLauncher.launch(null)
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Backup manual", style = MaterialTheme.typography.titleLarge)
        Text(
            vm.lastBackup?.let { "Último backup (manual ou automático): ${Format.date(it)}" }
                ?: "Nenhum backup feito ainda.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (vm.lastBackup == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        WideButton(Icons.Outlined.Backup, "Salvar backup", enabled = !vm.busy, primary = !vm.autoEnabled) {
            exportLauncher.launch("carlog-backup-${LocalDate.now()}.zip")
        }
        WideButton(Icons.Outlined.Restore, "Restaurar backup", enabled = !vm.busy) {
            restoreLauncher.launch(arrayOf("*/*"))
        }
        WideButton(Icons.Outlined.PlaylistAdd, "Importar e somar", enabled = !vm.busy) {
            importLauncher.launch(arrayOf("*/*"))
        }
        Text(
            "Restaurar troca tudo pelo que está no arquivo. Importar e somar só acrescenta: " +
                "o que já existe fica, e registros iguais não se repetem.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Lembretes", style = MaterialTheme.typography.titleLarge)
        Text(
            if (notificationsOn) {
                "Todo dia de manhã o app confere as manutenções programadas e a validade das CNHs, e avisa o que está " +
                    "perto de vencer ou vencido."
            } else {
                "As notificações estão desligadas: os avisos só aparecem dentro do app."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (notificationsOn) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
        )
        if (notificationsOn) {
            OutlinedButton(onClick = vm::checkReminders, enabled = !vm.busy) { Text("Verificar agora") }
        } else {
            WideButton(Icons.Outlined.NotificationsActive, "Ligar notificações", enabled = true) {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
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
            text = "Todos os dados atuais deste celular, inclusive os anexos, serão substituídos pelos do arquivo.",
            confirmLabel = "Restaurar",
            onConfirm = {
                pendingRestore = null
                vm.restore(uri)
            },
            onDismiss = { pendingRestore = null },
        )
    }
}

@Composable
private fun WideButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val content: @Composable () -> Unit = {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
    if (primary) {
        Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) { content() }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) { content() }
    }
}
