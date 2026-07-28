package cl.labi.cedulanfc.mrz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Td1MrzParserTest {
    @Test
    fun parsesValidChileanTd1() {
        val document = "123456789"
        val birth = "990101"
        val expiry = "301231"
        val line1 = "INCHL$document${Td1MrzParser.checkDigit(document)}" + "<".repeat(15)
        val optional = "12345678K<<"
        val line2 = birth +
            Td1MrzParser.checkDigit(birth) +
            "M" +
            expiry +
            Td1MrzParser.checkDigit(expiry) +
            "CHL" +
            optional +
            "0"
        val line3 = "PEREZ<GONZALEZ<<JUAN<PABLO<<<".take(30).padEnd(30, '<')

        val result = Td1MrzParser.parse("$line1\n$line2\n$line3")

        requireNotNull(result)
        assertEquals(document, result.documentNumber)
        assertEquals(birth, result.dateOfBirth)
        assertEquals(expiry, result.dateOfExpiry)
    }

    @Test
    fun toleratesCommonOcrErrorsInNumericFields() {
        val document = "123456789"
        val birth = "990101"
        val expiry = "301231"
        val line1 = "INCHL$document${Td1MrzParser.checkDigit(document)}" + "<".repeat(15)
        val line2 = (
            birth +
                Td1MrzParser.checkDigit(birth) +
                "F" +
                expiry +
                Td1MrzParser.checkDigit(expiry) +
                "CHL" +
                "12345678K<<" +
                "0"
            ).replaceFirst("301", "3O1")

        val result = Td1MrzParser.parse("$line1\n$line2")

        requireNotNull(result)
        assertEquals(expiry, result.dateOfExpiry)
    }

    @Test
    fun rejectsInvalidDocumentCheckDigit() {
        val line1 = "INCHL1234567890" + "<".repeat(15)
        val line2 = "9901018M3012319CHL12345678K<<0"

        assertNull(Td1MrzParser.parse("$line1\n$line2"))
    }
}
