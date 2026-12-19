package com.fellipecorreia.carlog.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ServerRulesTest {
    @Test
    fun `endereco da rede de casa ganha http e o publico ganha https`() {
        assertEquals("http://192.168.0.10:8080", ServerAddress.normalize(" 192.168.0.10:8080/ "))
        assertEquals("http://100.70.1.2", ServerAddress.normalize("100.70.1.2"))
        assertEquals("http://servidor:8080", ServerAddress.normalize("servidor:8080"))
        assertEquals("https://nuvem.exemplo.com.br", ServerAddress.normalize("nuvem.exemplo.com.br"))
        assertEquals("https://exemplo.com/nextcloud", ServerAddress.normalize("https://exemplo.com/nextcloud/"))
    }

    @Test
    fun `link colado de dentro do nextcloud fica so com o endereco`() {
        assertEquals(
            "http://192.168.0.10:8080",
            ServerAddress.normalize("http://192.168.0.10:8080/index.php/apps/files/?dir=/"),
        )
        assertEquals(
            "https://exemplo.com",
            ServerAddress.normalize("https://exemplo.com/remote.php/dav/files/usuario/"),
        )
    }

    @Test
    fun `http so na rede local ou no tailscale`() {
        val error = assertThrows(IllegalArgumentException::class.java) { ServerAddress.normalize("http://exemplo.com") }
        assertEquals(ServerAddress.NOT_LOCAL, error.message)
        assertThrows(IllegalArgumentException::class.java) { ServerAddress.normalize("http://8.8.8.8") }
        assertThrows(IllegalArgumentException::class.java) { ServerAddress.normalize("ftp://192.168.0.10") }
        assertThrows(IllegalArgumentException::class.java) { ServerAddress.normalize("http://u:s@192.168.0.10") }
        assertThrows(IllegalArgumentException::class.java) { ServerAddress.normalize("  ") }
    }

    @Test
    fun `o que conta como rede local`() {
        listOf(
            "192.168.0.10", "10.0.0.1", "172.16.5.4", "172.31.0.1", "100.64.0.1", "100.127.255.1",
            "127.0.0.1", "saturno", "maquina.tail1234.ts.net", "nas.local", "fd7a:115c:a1e0::1",
        ).forEach { assertTrue(it, ServerAddress.isLocal(it)) }
        listOf("8.8.8.8", "172.32.0.1", "100.128.0.1", "192.169.0.1", "exemplo.com", "2001:db8::1", "", "300.1.1.1")
            .forEach { assertFalse(it, ServerAddress.isLocal(it)) }
    }

    @Test
    fun `pasta no nextcloud`() {
        assertEquals("CarLog", ServerFolder.normalize("  "))
        assertEquals("CarLog", ServerFolder.normalize("/CarLog/"))
        assertEquals(
            "02 - Áreas/Documentos Pessoais/Veículos/CarLog",
            ServerFolder.normalize(" /02 - Áreas//Documentos Pessoais/ Veículos /CarLog/"),
        )
        assertThrows(IllegalArgumentException::class.java) { ServerFolder.normalize("../outra") }
    }

    @Test
    fun `retencao guarda os 10 mais novos e um por mes`() {
        // Um backup por dia de 01/01 a 30/04.
        val names = generateSequence(LocalDate.of(2026, 1, 1)) { it.plusDays(1) }
            .takeWhile { it <= LocalDate.of(2026, 4, 30) }
            .map(BackupRetention::nameFor)
            .toList()
        val deleted = BackupRetention.toDelete(names + "outro-arquivo.zip").toSet()
        val kept = names.filterNot { it in deleted }
        assertEquals(
            listOf(
                "carlog-2026-01-31.zip", "carlog-2026-02-28.zip", "carlog-2026-03-31.zip",
            ) + (21..30).map { "carlog-2026-04-$it.zip" },
            kept.sorted(),
        )
        assertFalse("outro-arquivo.zip" in deleted)
    }

    @Test
    fun `retencao sem nada a apagar`() {
        assertEquals(emptyList<String>(), BackupRetention.toDelete(listOf("carlog-2026-12-18.zip")))
        assertEquals(LocalDate.of(2026, 12, 18), BackupRetention.dateOf("carlog-2026-12-18.zip"))
        assertEquals(null, BackupRetention.dateOf("carlog-auto-2026-12-18.zip"))
    }

    @Test
    fun `caminho codificado e decodificado`() {
        assertEquals("CarLog/Documentos/Honda%20ADV/Manuten%C3%A7%C3%B5es", DavPath.encode("CarLog/Documentos/Honda ADV/Manutenções"))
        assertEquals("a%2Bb%20%282%29.pdf", DavPath.encode("a+b (2).pdf"))
        assertEquals("Manutenções/a+b (2).pdf", DavPath.decode("Manuten%C3%A7%C3%B5es/a+b%20(2).pdf"))
        assertEquals("100%", DavPath.decode("100%"))
    }

    @Test
    fun `le a resposta do propfind sem a propria pasta`() {
        val xml = """
            <?xml version="1.0"?>
            <d:multistatus xmlns:d="DAV:" xmlns:oc="http://owncloud.org/ns">
              <d:response>
                <d:href>/remote.php/dav/files/usuario/CarLog/Documentos/Honda%20ADV/</d:href>
                <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
              </d:response>
              <d:response>
                <d:href>/remote.php/dav/files/usuario/CarLog/Documentos/Honda%20ADV/CRLV-e%202024.pdf</d:href>
                <d:propstat><d:prop><d:resourcetype/><d:getcontentlength>82032</d:getcontentlength></d:prop></d:propstat>
              </d:response>
              <d:response>
                <d:href>/remote.php/dav/files/usuario/CarLog/Documentos/Honda%20ADV/Manuten%C3%A7%C3%B5es/</d:href>
                <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
                <d:propstat><d:prop><d:getcontentlength/></d:prop><d:status>HTTP/1.1 404 Not Found</d:status></d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()
        val entries = WebDav.parseMultistatus(
            xml.byteInputStream(),
            "http://192.168.0.10:8080/remote.php/dav/files/usuario/CarLog/Documentos/Honda%20ADV",
        )
        assertEquals(
            listOf(DavEntry("CRLV-e 2024.pdf", false, 82_032), DavEntry("Manutenções", true, null)),
            entries,
        )
    }

    @Test
    fun `mensagens de erro do servidor`() {
        assertEquals("O Nextcloud recusou usuário e senha de app.", WebDav.statusMessage(401, ""))
        assertTrue(WebDav.statusMessage(400, "Access through untrusted domain").contains("trusted_domains"))
        assertEquals("O servidor respondeu 500.", WebDav.statusMessage(500, ""))
    }
}
