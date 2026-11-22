package com.example.vellora

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal object AccountSecurity {
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256

    fun createSalt(): String {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }

    fun hashPassword(password: String, salt: String): String {
        val specification = PBEKeySpec(password.toCharArray(), Base64.decode(salt, Base64.NO_WRAP), ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(specification)
                .encoded
            Base64.encodeToString(hash, Base64.NO_WRAP)
        } finally {
            specification.clearPassword()
        }
    }

    fun passwordMatches(password: String, salt: String, expectedHash: String): Boolean {
        val actualHash = Base64.decode(hashPassword(password, salt), Base64.NO_WRAP)
        return MessageDigest.isEqual(actualHash, Base64.decode(expectedHash, Base64.NO_WRAP))
    }
}

internal object AgeValidator {
    fun isAdult(birthDate: LocalDate, today: LocalDate = LocalDate.now()): Boolean =
        !birthDate.isAfter(today.minusYears(18))
}

internal object EmailValidator {
    private val addressPattern = Regex(
        "^[A-Z0-9](?:[A-Z0-9._%+-]{0,62}[A-Z0-9])?@(?:[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?\\.)+[A-Z]{2,63}$",
        RegexOption.IGNORE_CASE
    )

    fun isValid(email: String): Boolean {
        if (email.length > 254 || !addressPattern.matches(email)) return false
        val localPart = email.substringBefore('@')
        return localPart.length <= 64 && !localPart.startsWith('.') &&
            !localPart.endsWith('.') && ".." !in localPart
    }
}
