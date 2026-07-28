package cl.labi.cedulanfc.mrz

import cl.labi.cedulanfc.model.MrzAccessKey

object Td1MrzParser {
    private val nonMrz = Regex("[^A-Z0-9<]")
    private val weights = intArrayOf(7, 3, 1)

    fun parse(rawText: String): MrzAccessKey? {
        val originalLines = rawText
            .uppercase()
            .lineSequence()
            .map(::sanitize)
            .filter { it.length >= 20 }
            .toList()

        val candidates = linkedSetOf<String>()
        originalLines.forEach { line ->
            if (line.length == 30) {
                candidates += line
            } else if (line.length > 30) {
                for (start in 0..line.length - 30) {
                    candidates += line.substring(start, start + 30)
                }
            }
        }

        val compact = sanitize(rawText.uppercase())
        for (start in 0..(compact.length - 60).coerceAtLeast(-1)) {
            if (start < 0 || start + 60 > compact.length) break
            val possibleLine1 = compact.substring(start, start + 30)
            if (looksLikeLine1(possibleLine1)) {
                candidates += possibleLine1
                candidates += compact.substring(start + 30, start + 60)
            }
        }

        val line1 = candidates.firstOrNull(::looksLikeLine1) ?: return null
        val line2 = candidates.firstOrNull(::looksLikeLine2) ?: return null

        val documentNumber = line1.substring(5, 14).trimEnd('<')
        val birth = cleanNumeric(line2.substring(0, 6))
        val expiry = cleanNumeric(line2.substring(8, 14))
        if (documentNumber.isBlank()) return null

        return MrzAccessKey(
            documentNumber = documentNumber,
            dateOfBirth = birth,
            dateOfExpiry = expiry,
            line1 = line1,
            line2 = line2,
        )
    }

    internal fun looksLikeLine1(line: String): Boolean {
        if (line.length != 30 || line.substring(2, 5) != "CHL") return false
        val documentField = line.substring(5, 14)
        val observedCheckDigit = cleanCheckDigit(line[14]) ?: return false
        return checkDigit(documentField) == observedCheckDigit
    }

    internal fun looksLikeLine2(line: String): Boolean {
        if (line.length != 30) return false
        val birth = cleanNumeric(line.substring(0, 6))
        val expiry = cleanNumeric(line.substring(8, 14))
        if (!birth.all(Char::isDigit) || !expiry.all(Char::isDigit)) return false

        val birthCheck = cleanCheckDigit(line[6]) ?: return false
        val expiryCheck = cleanCheckDigit(line[14]) ?: return false
        if (checkDigit(birth) != birthCheck || checkDigit(expiry) != expiryCheck) return false

        return line[7] in charArrayOf('M', 'F', 'X', '<') &&
            line.substring(15, 18).all { it in 'A'..'Z' || it == '<' }
    }

    internal fun checkDigit(value: String): Int {
        return value.foldIndexed(0) { index, total, char ->
            total + mrzValue(char) * weights[index % weights.size]
        } % 10
    }

    private fun mrzValue(char: Char): Int = when (char) {
        in '0'..'9' -> char - '0'
        in 'A'..'Z' -> char - 'A' + 10
        '<' -> 0
        else -> 0
    }

    private fun cleanCheckDigit(char: Char): Int? {
        return when (char) {
            in '0'..'9' -> char - '0'
            'O', 'D', 'Q' -> 0
            'I', 'L' -> 1
            'Z' -> 2
            'S' -> 5
            'G' -> 6
            'B' -> 8
            else -> null
        }
    }

    private fun cleanNumeric(value: String): String {
        return value.map { char ->
            when (char) {
                'O', 'D', 'Q' -> '0'
                'I', 'L' -> '1'
                'Z' -> '2'
                'S' -> '5'
                'G' -> '6'
                'B' -> '8'
                else -> char
            }
        }.joinToString("")
    }

    private fun sanitize(value: String): String = value.replace(nonMrz, "")
}
