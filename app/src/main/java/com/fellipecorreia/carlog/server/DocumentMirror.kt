package com.fellipecorreia.carlog.server

import com.fellipecorreia.carlog.backup.BackupData
import com.fellipecorreia.carlog.data.db.Attachment
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.ui.displayName
import com.fellipecorreia.carlog.ui.label
import com.fellipecorreia.carlog.ui.yearText
import java.security.MessageDigest

/** De onde sai um arquivo da cópia legível. */
sealed interface MirrorSource {
    /** Chave que muda quando o conteúdo muda: é ela que diz se é preciso enviar de novo. */
    val key: String

    /** Um anexo do app. O arquivo nunca muda depois de entrar, então o nome basta. */
    data class File(val fileName: String) : MirrorSource {
        override val key: String get() = "file:$fileName"
    }

    data class Text(val content: String) : MirrorSource {
        override val key: String
            get() = "sha256:" + MessageDigest.getInstance("SHA-256").digest(content.toByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}

/**
 * A cópia dos documentos que fica no servidor para ser aberta sem o app (se o
 * celular se perder, por exemplo). Um arquivo por anexo, com nome legível:
 *
 * ```
 * Honda ADV/CRLV-e 2024.pdf
 * Honda ADV/Dados do veículo.txt
 * Honda ADV/Manutenções/2025-11-06 Troca dos 2 pneus.jpg
 * Habilitação/CNH Fulano.pdf
 * ```
 */
object DocumentMirror {
    const val VEHICLE_INFO = "Dados do veículo.txt"

    /** Caminho relativo à pasta de documentos -> conteúdo. */
    fun plan(data: BackupData): Map<String, MirrorSource> {
        val result = linkedMapOf<String, MirrorSource>()
        val taken = mutableSetOf<String>()
        fun add(folder: String, base: String, extension: String, source: MirrorSource) {
            val stem = safeName(base).ifEmpty { "Documento" }
            var path = "$folder/$stem$extension"
            var n = 2
            while (path.lowercase() in taken) path = "$folder/$stem (${n++})$extension"
            taken += path.lowercase()
            result[path] = source
        }

        val folders = vehicleFolders(data.vehicles)
        val services = data.services.associateBy { it.id }
        for (vehicle in data.vehicles.sortedBy { it.id }) {
            val folder = folders.getValue(vehicle.id)
            add(folder, VEHICLE_INFO.removeSuffix(".txt"), ".txt", MirrorSource.Text(vehicleInfo(vehicle)))

            val own = data.attachments.filter { it.vehicleId == vehicle.id }
            val seen = mutableSetOf<String>()
            own.filter { it.serviceId == null }.sortedWith(compareBy<Attachment>({ it.addedOn }, { it.fileName }))
                .forEach { a ->
                    if (seen.add(a.fileName)) add(folder, a.title ?: "Documento ${a.addedOn}", a.extension, MirrorSource.File(a.fileName))
                }
            // Um arquivo ligado a várias manutenções (um orçamento único, por
            // exemplo) vai uma vez só, com a data da primeira.
            own.filter { it.serviceId != null }
                .mapNotNull { a -> services[a.serviceId]?.let { a to it } }
                .sortedWith(compareBy({ it.second.date }, { it.first.fileName }))
                .forEach { (a, service) ->
                    if (seen.add(a.fileName)) {
                        add("$folder/Manutenções", "${service.date} ${a.title ?: service.title}", a.extension, MirrorSource.File(a.fileName))
                    }
                }
        }
        data.licenses.sortedBy { it.id }.forEach { license ->
            val file = license.fileName ?: return@forEach
            add("Habilitação", "CNH ${license.holder}", extensionOf(file), MirrorSource.File(file))
        }
        return result
    }

    /** O nome de cada veículo como pasta; nomes repetidos ganham a placa ou o número. */
    private fun vehicleFolders(vehicles: List<Vehicle>): Map<Long, String> {
        val counts = vehicles.groupingBy { safeName(it.displayName).lowercase() }.eachCount()
        return vehicles.associate { v ->
            val name = safeName(v.displayName).ifEmpty { "Veículo ${v.id}" }
            val unique = if ((counts[name.lowercase()] ?: 0) > 1) "$name (${v.plate?.takeIf { it.isNotBlank() } ?: v.id})" else name
            v.id to safeName(unique)
        }
    }

    /** O essencial do veículo em texto, para consultar sem o app (ex.: num boletim de ocorrência). */
    internal fun vehicleInfo(v: Vehicle): String = buildString {
        appendLine("${v.brand} ${v.model}".trim())
        appendLine(listOfNotNull(v.type.label, v.yearText, v.fuel.label).joinToString(" · "))
        appendLine()
        v.plate?.takeIf { it.isNotBlank() }?.let { appendLine("Placa: $it") }
        v.renavam?.takeIf { it.isNotBlank() }?.let { appendLine("RENAVAM: $it") }
        v.chassis?.takeIf { it.isNotBlank() }?.let { appendLine("Chassi: $it") }
        v.color?.takeIf { it.isNotBlank() }?.let { appendLine("Cor: $it") }
        val purchase = listOfNotNull(v.purchasedOn?.let(Format::date), v.initialOdometerKm?.let { "com ${Format.km(it)}" })
        if (purchase.isNotEmpty()) appendLine("Compra: " + purchase.joinToString(", "))
        v.notes?.takeIf { it.isNotBlank() }?.let {
            appendLine()
            appendLine(it.trim())
        }
    }

    /** Tira o que o Nextcloud ou o Windows não aceitam num nome de arquivo. */
    internal fun safeName(name: String): String =
        name.map { if (it in "/\\:*?\"<>|" || it.isISOControl()) '-' else it }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')
            .take(MAX_NAME)
            .trim()

    private const val MAX_NAME = 120

    private val Attachment.extension: String get() = extensionOf(fileName)

    private fun extensionOf(fileName: String): String =
        fileName.substringAfterLast('.', "").takeIf { it.isNotEmpty() }?.let { ".${it.lowercase()}" }.orEmpty()
}
