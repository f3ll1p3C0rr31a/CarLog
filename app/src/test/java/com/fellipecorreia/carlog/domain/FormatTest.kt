package com.fellipecorreia.carlog.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class FormatTest {
    // O formatador de moeda põe espaço não separável entre "R$" e o número.
    private fun String.normalized() = replace(' ', ' ')

    @Test
    fun `km com separador de milhar`() {
        assertEquals("33.651 km", Format.km(33_651))
    }

    @Test
    fun `data no padrao brasileiro`() {
        assertEquals("17/12/2026", Format.date(LocalDate.of(2026, 12, 17)))
    }

    @Test
    fun `dinheiro em reais`() {
        assertEquals("R$ 45,90", Format.money(4_590).normalized())
        assertEquals("R$ 1.234,56", Format.money(123_456).normalized())
    }

    @Test
    fun `valores para campos de edicao`() {
        assertEquals("45,90", Format.moneyInput(4_590))
        assertEquals("", Format.moneyInput(0))
        assertEquals("1", Format.decimalInput(1.0))
        assertEquals("1,5", Format.decimalInput(1.5))
    }

    @Test
    fun `le km com ou sem pontuacao`() {
        assertEquals(33_651, Parse.km("33.651"))
        assertEquals(33_651, Parse.km("33651"))
        assertEquals(33_651, Parse.km(" 33 651 "))
        assertNull(Parse.km(""))
        assertNull(Parse.km("abc"))
    }

    @Test
    fun `le dinheiro nos formatos que se digita`() {
        assertEquals(4_590L, Parse.cents("45,90"))
        assertEquals(4_590L, Parse.cents("45,9"))
        assertEquals(4_590L, Parse.cents("45.9"))
        assertEquals(4_500L, Parse.cents("45"))
        assertEquals(123_456L, Parse.cents("1.234,56"))
        assertEquals(123_400L, Parse.cents("R$ 1.234"))
        assertEquals(123_456_700L, Parse.cents("1.234.567"))
        assertEquals(1_235L, Parse.cents("12,345")) // arredonda
    }

    @Test
    fun `rejeita dinheiro invalido`() {
        assertNull(Parse.cents(""))
        assertNull(Parse.cents("abc"))
        assertNull(Parse.cents("-5"))
        assertNull(Parse.cents("1,2,3"))
    }

    @Test
    fun `le quantidade com virgula ou ponto`() {
        assertEquals(1.5, Parse.decimal("1,5")!!, 0.0)
        assertEquals(1.5, Parse.decimal("1.5")!!, 0.0)
        assertNull(Parse.decimal("x"))
    }

    @Test
    fun `le renavam com 11 digitos e completa os antigos`() {
        assertEquals("01234567890", Parse.renavam("01234567890"))
        assertEquals("01234567890", Parse.renavam(" 0123.456.789-0 "))
        assertEquals("00123456789", Parse.renavam("123456789"))
        assertNull(Parse.renavam(""))
        assertNull(Parse.renavam("12345678"))
        assertNull(Parse.renavam("123456789012"))
        assertNull(Parse.renavam("1234567890A"))
    }

    @Test
    fun `chassi fica em maiusculas e sem espacos`() {
        assertEquals("ABC12345678901234", Parse.chassis(" abc 1234567890 1234 "))
    }
}
