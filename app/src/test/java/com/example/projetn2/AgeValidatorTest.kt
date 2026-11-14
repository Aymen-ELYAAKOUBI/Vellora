package com.example.projetn2

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AgeValidatorTest {
    private val today = LocalDate.of(2026, 11, 14)

    @Test
    fun rejectsBirthDateOneDayAfterEighteenthBirthday() {
        assertFalse(AgeValidator.isAdult(LocalDate.of(2008, 11, 15), today))
    }

    @Test
    fun acceptsBirthDateOnEighteenthBirthday() {
        assertTrue(AgeValidator.isAdult(LocalDate.of(2008, 11, 14), today))
    }

    @Test
    fun acceptsBirthDateBeforeEighteenthBirthday() {
        assertTrue(AgeValidator.isAdult(LocalDate.of(2008, 11, 13), today))
    }
}
