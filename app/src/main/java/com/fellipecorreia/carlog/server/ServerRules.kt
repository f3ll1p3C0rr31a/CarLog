package com.fellipecorreia.carlog.server

import java.net.URL
import java.time.LocalDate
import java.time.YearMonth

/** O endereço do Nextcloud que o usuário digita, conferido e arrumado. */
object ServerAddress {
    const val NOT_LOCAL =
        "Sem HTTPS, só endereço da rede de casa ou do Tailscale (192.168.x.x, 10.x.x.x, 100.x.x.x)."

    /**
     * "192.168.0.10:8080" vira "http://192.168.0.10:8080". Sem `http://` ou
     * `https://`, endereço da rede local ganha http e o resto, https. Link
     * colado de dentro do Nextcloud (`/index.php/...`) perde o que vem depois.
     */
    fun normalize(input: String): String {
        var text = input.trim().trimEnd('/')
        require(text.isNotEmpty()) { "Informe o endereço do Nextcloud." }
        if ("://" !in text) {
            val host = text.substringBefore('/').substringBefore('@').let {
                if (it.startsWith("[")) it.substringBefore(']') + "]" else it.substringBefore(':')
            }
            text = (if (isLocal(host)) "http://" else "https://") + text
        }
        val url = runCatching { URL(text) }.getOrNull()
        require(url != null && url.host.isNotEmpty()) { "Endereço inválido." }
        require(url.protocol == "http" || url.protocol == "https") { "O endereço começa com http:// ou https://." }
        require(url.userInfo == null) { "Usuário e senha vão nos campos próprios, não no endereço." }
        if (url.protocol == "http") require(isLocal(url.host)) { NOT_LOCAL }
        val path = url.path.substringBefore("/index.php").substringBefore("/remote.php").trimEnd('/')
        return "${url.protocol}://${url.authority}$path"
    }

    /**
     * Rede de casa, Tailscale (100.64.0.0/10 e nomes do MagicDNS) ou o próprio
     * aparelho. É só aí que o app aceita falar sem HTTPS: no Tailscale o túnel
     * já é cifrado, e na rede de casa o tráfego não sai dela.
     */
    fun isLocal(host: String): Boolean {
        val h = host.lowercase().trim('[', ']')
        if (h.isEmpty()) return false
        if (':' in h) return h == "::1" || h.startsWith("fd") || h.startsWith("fc") || h.startsWith("fe80")
        if ('.' !in h) return true // nome curto: MagicDNS do Tailscale, ou "localhost"
        if (LOCAL_SUFFIXES.any { h.endsWith(it) }) return true
        val octets = h.split('.').map { it.toIntOrNull() ?: return false }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return false
        val (a, b) = octets
        return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 100 && b in 64..127)
    }

    private val LOCAL_SUFFIXES = listOf(".ts.net", ".local", ".lan", ".home.arpa", ".internal")
}

/** A pasta do app no Nextcloud, relativa aos arquivos do usuário. */
object ServerFolder {
    const val DEFAULT = "CarLog"

    /** " /Documentos//Veículos/CarLog/ " vira "Documentos/Veículos/CarLog". Vazio vira [DEFAULT]. */
    fun normalize(input: String): String {
        val parts = input.replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() }
        require(parts.none { it == "." || it == ".." }) { "A pasta não pode ter \".\" nem \"..\"." }
        return parts.joinToString("/").ifEmpty { DEFAULT }
    }
}

/** Quais backups ficam no servidor. */
object BackupRetention {
    const val PREFIX = "carlog-"
    private val pattern = Regex("""carlog-(\d{4}-\d{2}-\d{2})\.zip""")

    fun nameFor(date: LocalDate): String = "$PREFIX$date.zip"

    fun dateOf(name: String): LocalDate? =
        pattern.matchEntire(name)?.let { runCatching { LocalDate.parse(it.groupValues[1]) }.getOrNull() }

    /**
     * Guarda os [recent] mais novos e, além deles, o mais novo de cada um dos
     * [months] meses mais recentes. Assim um backup ruim repetido por dias (um
     * celular novo, ainda vazio) não apaga o histórico. Arquivo com outro nome
     * nunca é apagado.
     */
    fun toDelete(names: Collection<String>, recent: Int = 10, months: Int = 12): List<String> {
        val dated = names.mapNotNull { name -> dateOf(name)?.let { name to it } }.sortedByDescending { it.second }
        val keep = dated.take(recent).map { it.first }.toMutableSet()
        dated.groupBy { YearMonth.from(it.second) }
            .entries.sortedByDescending { it.key }
            .take(months)
            .forEach { (_, list) -> keep += list.first().first }
        return dated.map { it.first }.filterNot { it in keep }
    }
}
