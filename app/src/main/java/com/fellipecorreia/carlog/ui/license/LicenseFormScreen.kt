package com.fellipecorreia.carlog.ui.license

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.data.AttachmentDraft
import com.fellipecorreia.carlog.data.AttachmentStore
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.db.DriverLicense
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.components.AttachmentSection
import com.fellipecorreia.carlog.ui.components.AttachmentViewer
import com.fellipecorreia.carlog.ui.components.ConfirmDialog
import com.fellipecorreia.carlog.ui.components.DateField
import com.fellipecorreia.carlog.ui.components.FormError
import com.fellipecorreia.carlog.ui.components.FormScaffold
import com.fellipecorreia.carlog.ui.components.FormTextField
import kotlinx.coroutines.launch
import java.time.LocalDate

class LicenseFormViewModel(
    private val repository: CarLogRepository,
    private val files: AttachmentStore,
    private val licenseId: Long,
) : ViewModel() {
    val isNew = licenseId == 0L
    var holder by mutableStateOf("")
    var number by mutableStateOf("")
    var categories by mutableStateOf("")
    var expiresOn by mutableStateOf(LocalDate.now())
    var notes by mutableStateOf("")
    /** Um arquivo só: escolher outro substitui. O antigo sai do disco ao salvar. */
    var file by mutableStateOf<AttachmentDraft?>(null)
        private set
    var importing by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(isNew)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var saving = false

    init {
        if (!isNew) {
            viewModelScope.launch {
                repository.getLicense(licenseId)?.let { l ->
                    holder = l.holder
                    number = l.number.orEmpty()
                    categories = l.categories.orEmpty()
                    expiresOn = l.expiresOn
                    notes = l.notes.orEmpty()
                    file = l.fileName?.let { AttachmentDraft(it, FILE_TITLE) }
                }
                loaded = true
            }
        }
    }

    fun setFile(uri: Uri) {
        viewModelScope.launch {
            importing = true
            try {
                file = AttachmentDraft(files.import(uri), FILE_TITLE)
            } catch (e: Exception) {
                error = "Não foi possível anexar: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                importing = false
            }
        }
    }

    fun removeFile() {
        file = null
    }

    fun save(onSaved: () -> Unit) {
        if (saving || importing) return
        if (holder.isBlank()) {
            error = "Informe o nome do titular."
            return
        }
        val license = DriverLicense(
            id = licenseId,
            holder = holder.trim(),
            number = number.filterNot(Char::isWhitespace).ifEmpty { null },
            categories = categories.filter(Char::isLetter).uppercase().ifEmpty { null },
            expiresOn = expiresOn,
            fileName = file?.fileName,
            notes = notes.trim().ifEmpty { null },
        )
        saving = true
        error = null
        viewModelScope.launch {
            repository.saveLicense(license)
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteLicense(licenseId)
            onDeleted()
        }
    }

    private companion object {
        const val FILE_TITLE = "CNH"
    }
}

@Composable
fun LicenseFormScreen(licenseId: Long, onDone: () -> Unit) {
    val vm = carLogViewModel { LicenseFormViewModel(it.repository, it.files, licenseId) }
    var confirmDelete by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<AttachmentDraft?>(null) }

    FormScaffold(
        title = if (vm.isNew) "Nova CNH" else "Editar CNH",
        onBack = onDone,
        actions = {
            if (!vm.isNew) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Excluir CNH")
                }
            }
        },
    ) {
        if (vm.loaded) {
            FormTextField(vm.holder, { vm.holder = it }, "Titular", capitalization = KeyboardCapitalization.Words)
            FormTextField(
                vm.number, { vm.number = it }, "Nº de registro (opcional)",
                keyboardType = KeyboardType.Number,
                supportingText = "Campo 5 da CNH. Serve para consultar pontos e multas.",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormTextField(
                    vm.categories, { vm.categories = it }, "Categoria", Modifier.weight(1f),
                    capitalization = KeyboardCapitalization.Characters,
                )
                DateField("Validade", vm.expiresOn, { vm.expiresOn = it }, Modifier.weight(1f))
            }
            Text(
                "Documento",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                "O PDF da CNH digital ou uma foto. Um arquivo só: escolher outro substitui.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AttachmentSection(listOfNotNull(vm.file), vm.importing, onAdd = vm::setFile, onOpen = { viewing = it })
            FormTextField(vm.notes, { vm.notes = it }, "Observações", singleLine = false)
            FormError(vm.error)
            Button(onClick = { vm.save(onDone) }, modifier = Modifier.fillMaxWidth()) { Text("Salvar") }
        }
    }

    viewing?.let { item ->
        AttachmentViewer(
            item,
            onDismiss = { viewing = null },
            onDelete = {
                vm.removeFile()
                viewing = null
            },
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Excluir CNH?",
            text = "Apaga os dados e o arquivo desta CNH. Não dá para desfazer.",
            confirmLabel = "Excluir",
            onConfirm = {
                confirmDelete = false
                vm.delete(onDone)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
