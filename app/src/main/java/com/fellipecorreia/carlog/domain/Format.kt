package com.fellipecorreia.carlog.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ptBR: Locale = Locale.forLanguageTag("pt-BR")
private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** Valor -> texto para mostrar na tela. */
object Format {
    fun number(value: Int): String = NumberFormat.getIntegerInstance(ptBR).format(value)

    fun km(km: Int): String = "${number(km)} km"

    fun date(date: LocalDate): String = date.format(dateFormatter)

    /** 4590 -> "R$ 45,90". */
    fun money(cents: Long): String = NumberFormat.getCurrencyInstance(ptBR).format(BigDecimal.valueOf(cents, 2))

    /** 4590 -> "45,90", para preencher um campo de edição. Zero vira vazio. */
    fun moneyInput(cents: Long): String =
        if (cents == 0L) "" else BigDecimal.valueOf(cents, 2).toPlainString().replace('.', ',')

    /** 1.0 -> "1", 1.5 -> "1,5". */
    fun decimalInput(value: Double): String =
        BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().replace('.', ',')
}

/** Texto digitado -> valor. Devolve null quando o texto não é um número válido. */
object Parse {
    /** "33.651", "33651", "33 651" -> 33651. */
    fun km(text: String): Int? = text.filter(Char::isDigit).takeIf { it.isNotEmpty() }?.toIntOrNull()

    /**
     * Reais -> centavos. Aceita "45,90", "1.234,56", "R$ 1.234", "45.9".
     * Só com pontos, um grupo final de 3 dígitos é milhar ("1.234" = mil e
     * duzentos); fora isso, o ponto é decimal.
     */
    fun cents(text: String): Long? {
        var s = text.trim().removePrefix("R$").filterNot { it.isWhitespace() }
        if (s.isEmpty()) return null
        s = when {
            ',' in s -> s.replace(".", "").replace(',', '.')
            s.count { it == '.' } > 1 -> s.replace(".", "")
            '.' in s && s.substringAfterLast('.').length == 3 -> s.replace(".", "")
            else -> s
        }
        val value = s.toBigDecimalOrNull() ?: return null
        if (value.signum() < 0) return null
        return value.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
    }

    /** "1,5" ou "1.5" -> 1.5. */
    fun decimal(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()
}
