package com.example.vellora

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class ArabicNumberFormattingTest {

    private fun String.toFrenchDigits(): String = this.map { char ->
        when (char) {
            in '٠'..'٩' -> '0' + (char - '٠')
            in '۰'..'۹' -> '0' + (char - '۰')
            else -> char
        }
    }.joinToString("")

    @Test
    fun convertsEasternArabicDigitsToFrenchDigits() {
        val easternArabicStr = "الخطوة ١ من ٣ · ٢٥٠ مل"
        val expected = "الخطوة 1 من 3 · 250 مل"
        assertEquals(expected, easternArabicStr.toFrenchDigits())
    }

    @Test
    fun preservesStandardFrenchDigits() {
        val standardStr = "2.0 L · 2000 ml"
        assertEquals(standardStr, standardStr.toFrenchDigits())
    }

    @Test
    fun parsesEasternArabicInputsToInteger() {
        val easternInput = "٢٥٠٠"
        val parsedInt = easternInput.toFrenchDigits().toIntOrNull()
        assertEquals(2500, parsedInt)
    }

    @Test
    fun formatsLocaleWithLatinExtension() {
        val locale = Locale.Builder()
            .setLanguage("ar")
            .setRegion("EG")
            .setExtension('u', "nu-latn")
            .build()

        val formatted = String.format(locale, "%.1f", 2.5f).toFrenchDigits()
        assertEquals("2.5", formatted)
    }
}
