package com.fellipecorreia.carlog.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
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

    /** 51.6 centavos por km -> "R$ 0,52/km". */
    fun moneyPerKm(centsPerKm: Double): String =
        NumberFormat.getCurrencyInstance(ptBR)
            .format(BigDecimal.valueOf(centsPerKm).movePointLeft(2).setScale(2, RoundingMode.HALF_UP)) + "/km"

    /** Para eixos: 50000 -> "R$ 500", 150000 -> "R$ 1,5 mil". */
    fun moneyShort(cents: Long): String {
        val reais = cents / 100.0
        return if (reais < 1000) "R$ ${reais.toLong()}" else "R$ ${decimal(reais / 1000, 1)} mil"
    }

    /** "dez". */
    fun monthShort(month: YearMonth): String =
        month.month.getDisplayName(TextStyle.SHORT, ptBR).removeSuffix(".")

    /** "dez/2026". */
    fun monthYear(month: YearMonth): String = "${monthShort(month)}/${month.year}"

    /** 4590 -> "45,90", para preencher um campo de edição. Zero vira vazio. */
    fun moneyInput(cents: Long): String =
        if (cents == 0L) "" else BigDecimal.valueOf(cents, 2).toPlainString().replace('.', ',')

    /** 25.4316 -> "25,432" (até [maxDecimals] casas, sem zeros sobrando). */
    fun decimal(value: Double, maxDecimals: Int): String =
        BigDecimal.valueOf(value).setScale(maxDecimals, RoundingMode.HALF_UP).stripTrailingZeros()
            .toPlainString().replace('.', ',')

    fun liters(value: Double): String = "${decimal(value, 2)} L"

    /** 6.2993 -> "R$ 6,299/L": nos postos o preço tem três casas. */
    fun pricePerLiter(value: Double): String = "R$ ${
        BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).toPlainString().replace('.', ',')
    }/L"

    fun kmPerLiter(value: Double): String = "${decimal(value, 1)} km/L"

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

    /**
     * RENAVAM -> 11 dígitos. Os antigos, de 9, ganham zeros à esquerda, como o
     * Detran os escreve hoje. Aceita pontos e espaços; letra ou outro tamanho é inválido.
     */
    fun renavam(text: String): String? {
        val s = text.filterNot { it.isWhitespace() || it == '.' || it == '-' }
        if (s.isEmpty() || !s.all(Char::isDigit) || s.length !in 9..11) return null
        return s.padStart(11, '0')
    }

    /** Chassi em maiúsculas e sem espaços. Não valida o tamanho: os antigos variam. */
    fun chassis(text: String): String = text.filterNot(Char::isWhitespace).uppercase()
}
