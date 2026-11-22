package com.example.vellora

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailValidatorTest {
    @Test
    fun acceptsCommonEmailAddresses() {
        assertTrue(EmailValidator.isValid("first.last+tag@gmail.com"))
        assertTrue(EmailValidator.isValid("person@mail.example.co.uk"))
    }

    @Test
    fun rejectsMalformedLocalAndDomainParts() {
        assertFalse(EmailValidator.isValid("first..last@gmail.com"))
        assertFalse(EmailValidator.isValid("first@gmail"))
        assertFalse(EmailValidator.isValid("first@-gmail.com"))
        assertFalse(EmailValidator.isValid("first@gmail.com."))
    }
}
