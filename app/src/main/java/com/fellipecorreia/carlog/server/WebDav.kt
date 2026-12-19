package com.fellipecorreia.carlog.server

import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory

/** Um item de uma pasta do servidor. */
data class DavEntry(val name: String, val isFolder: Boolean, val size: Long?)

/** Falha ao falar com o servidor, já com a mensagem para mostrar. */
class ServerException(message: String, val unreachable: Boolean = false, cause: Throwable? = null) :
    IOException(message, cause)

/**
 * O mínimo de WebDAV que o app usa, falando com a pasta de arquivos de um
 * usuário do Nextcloud (`/remote.php/dav/files/<usuário>/`). Os caminhos são
 * relativos a ela, com `/` entre as pastas e sem codificar: `CarLog/Backups`.
 * Tudo aqui bloqueia: chame fora da thread principal.
 */
class WebDav(serverUrl: String, private val user: String, password: String) {
    private val base = "${serverUrl.trimEnd('/')}/remote.php/dav/files/${DavPath.encode(user)}/"
    private val authorization = "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray())

    /** Confere endereço, usuário e senha. */
    fun check() {
        request("PROPFIND", "", headers = mapOf("Depth" to "0")) { it.expect(207) }
    }

    /** O conteúdo de uma pasta, sem ela mesma; null se ela não existe. */
    fun list(folder: String): List<DavEntry>? =
        request("PROPFIND", folder.trimEnd('/') + "/", body = PROPFIND_BODY, headers = mapOf("Depth" to "1")) { c ->
            if (c.responseCode == 404) return@request null
            c.expect(207)
            c.inputStream.use { parseMultistatus(it, base + DavPath.encode(folder.trimEnd('/'))) }
        }

    /** Cria a pasta; se ela já existe, não faz nada. */
    fun createFolder(folder: String) {
        request("MKCOL", folder.trimEnd('/') + "/") { c ->
            // 405: já existe.
            if (c.responseCode != 405) c.expect(201)
        }
    }

    /** Cria [path] e as pastas acima dele, menos as de [existing], que já se sabe que existem. */
    fun createFolders(path: String, existing: String = "") {
        val parts = path.trim('/').split('/')
        val skip = existing.trim('/').split('/').filter { it.isNotEmpty() }.size
        (skip until parts.size).forEach { i -> createFolder(parts.take(i + 1).joinToString("/")) }
    }

    fun upload(path: String, file: File) {
        request("PUT", path, contentType = "application/octet-stream", upload = file) { it.expect(201, 204) }
    }

    fun upload(path: String, bytes: ByteArray, contentType: String) {
        request("PUT", path, body = bytes, contentType = contentType) { it.expect(201, 204) }
    }

    fun download(path: String, target: File) {
        request("GET", path) { c ->
            c.expect(200)
            c.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
        }
    }

    /** Apaga arquivo ou pasta; se não existe, não faz nada. */
    fun delete(path: String) {
        request("DELETE", path) { c -> if (c.responseCode != 404) c.expect(204, 200) }
    }

    /** Move, substituindo o destino se ele já existir. */
    fun move(from: String, to: String) {
        request(
            "MOVE", from,
            headers = mapOf("Destination" to base + DavPath.encode(to), "Overwrite" to "T"),
        ) { it.expect(201, 204) }
    }

    private fun <T> request(
        method: String,
        path: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        contentType: String = "application/xml; charset=utf-8",
        upload: File? = null,
        handle: (HttpURLConnection) -> T,
    ): T {
        val connection = (URL(base + DavPath.encode(path)).openConnection() as HttpURLConnection)
        try {
            setMethod(connection, method)
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Authorization", authorization)
            // O Nextcloud recusa alguns pedidos sem isto (proteção contra CSRF).
            connection.setRequestProperty("OCS-APIRequest", "true")
            headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
            when {
                upload != null -> {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", contentType)
                    // Em pedaços de tamanho conhecido: o arquivo não vai inteiro para a memória.
                    connection.setFixedLengthStreamingMode(upload.length())
                    upload.inputStream().use { input -> connection.outputStream.use { input.copyTo(it) } }
                }
                body != null -> {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", contentType)
                    connection.setFixedLengthStreamingMode(body.size)
                    connection.outputStream.use { it.write(body) }
                }
            }
            val result = handle(connection)
            // Resposta lida até o fim: a conexão volta para o pool e serve ao próximo pedido.
            drain(connection)
            return result
        } catch (e: ServerException) {
            connection.disconnect()
            throw e
        } catch (e: IOException) {
            connection.disconnect()
            throw translate(e)
        }
    }

    private fun drain(connection: HttpURLConnection) {
        val stream = runCatching { if (connection.responseCode >= 400) connection.errorStream else connection.inputStream }
            .getOrNull() ?: return
        runCatching {
            stream.use { input ->
                val buffer = ByteArray(8192)
                while (input.read(buffer) >= 0) Unit
            }
        }
    }

    private fun HttpURLConnection.expect(vararg ok: Int) {
        val code = responseCode
        if (code in ok) return
        val detail = runCatching { errorStream?.use { it.readAtMost(4096) } }.getOrNull().orEmpty()
        throw ServerException(statusMessage(code, detail))
    }

    private fun translate(e: IOException): ServerException = when (e) {
        is ConnectException, is NoRouteToHostException, is SocketTimeoutException, is UnknownHostException ->
            ServerException(UNREACHABLE, unreachable = true, cause = e)
        else -> ServerException("Falha na conexão com o servidor: ${e.message ?: e.javaClass.simpleName}", cause = e)
    }

    private fun InputStream.readAtMost(limit: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (out.size() < limit) {
            val n = read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        const val UNREACHABLE = "Servidor fora de alcance. Confira o endereço e se o Tailscale está ligado."
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 120_000
        private val PROPFIND_BODY = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>
        """.trimIndent().toByteArray()

        internal fun statusMessage(code: Int, body: String): String = when {
            code == 401 -> "O Nextcloud recusou usuário e senha de app."
            code == 400 && "trusted" in body.lowercase() ->
                "O Nextcloud não aceita este endereço: falta incluí-lo em trusted_domains."
            code == 404 -> "Pasta não encontrada no servidor. Confira o usuário."
            code == 507 -> "Sem espaço no Nextcloud."
            code in 300..399 -> "O servidor redirecionou o pedido ($code). Confira o endereço."
            else -> "O servidor respondeu $code."
        }

        /**
         * O HttpURLConnection só aceita os métodos do HTTP/1.1; os do WebDAV
         * (PROPFIND, MKCOL, MOVE) entram pelo campo interno, como fazem os
         * clientes WebDAV que não trazem biblioteca de HTTP.
         */
        private fun setMethod(connection: HttpURLConnection, method: String) {
            try {
                connection.requestMethod = method
            } catch (e: java.net.ProtocolException) {
                val field = HttpURLConnection::class.java.getDeclaredField("method")
                field.isAccessible = true
                field.set(connection, method)
            }
        }

        /**
         * Lê a resposta de um PROPFIND. [folderUrl] é a pasta pedida, que vem
         * na própria resposta e fica de fora.
         */
        fun parseMultistatus(input: InputStream, folderUrl: String): List<DavEntry> {
            val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            // Nada de DOCTYPE nem entidade externa.
            runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            val doc = factory.newDocumentBuilder().parse(input)
            val folderPath = DavPath.decode(URL(folderUrl).path).trimEnd('/')
            val responses = doc.getElementsByTagNameNS(DAV, "response")
            return (0 until responses.length).mapNotNull { i ->
                val response = responses.item(i) as Element
                val href = response.child("href")?.textContent?.trim() ?: return@mapNotNull null
                // O href pode vir como caminho ou como URL completa.
                val path = DavPath.decode(if ("://" in href) URL(href).path else href).trimEnd('/')
                if (path == folderPath) return@mapNotNull null
                val isFolder = response.getElementsByTagNameNS(DAV, "collection").length > 0
                val size = response.getElementsByTagNameNS(DAV, "getcontentlength").item(0)
                    ?.textContent?.trim()?.toLongOrNull()
                DavEntry(path.substringAfterLast('/'), isFolder, size)
            }
        }

        private const val DAV = "DAV:"

        private fun Element.child(localName: String): Element? {
            val nodes = getElementsByTagNameNS(DAV, localName)
            return (0 until nodes.length).map { nodes.item(it) as Element }.firstOrNull { it.parentNode == this }
        }
    }
}

/** Codificação de caminho de URL: cada pasta e nome com `%XX`, menos as letras e `-._~`. */
object DavPath {
    fun encode(path: String): String = path.split('/').joinToString("/") { segment ->
        buildString {
            segment.toByteArray(Charsets.UTF_8).forEach { b ->
                val c = (b.toInt() and 0xFF).toChar()
                if (c.isLetterOrDigit() && c.code < 128 || c in "-._~") append(c)
                else append('%').append("%02X".format(b.toInt() and 0xFF))
            }
        }
    }

    /** O inverso: `%XX` vira o byte. `+` fica `+` (em caminho, não é espaço). */
    fun decode(path: String): String {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < path.length) {
            val c = path[i]
            if (c == '%' && i + 2 < path.length) {
                val byte = path.substring(i + 1, i + 3).toIntOrNull(16)
                if (byte != null) {
                    out.write(byte)
                    i += 3
                    continue
                }
            }
            out.write(c.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
