package com.example.fishid

import com.example.fishid.ui.screens.auth.AuthValidator
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AuthValidatorTest {

    @Test
    fun validRegisterInputPassesValidation() {
        assertNull(AuthValidator.validateRegister("Budi Santoso", "budi@fishy.id", "Rahasia123", "08123456789"))
        assertNull(AuthValidator.validateRegister("Siti", "siti@fishy.id", "123456", ""))
    }

    @Test
    fun invalidRegisterInputsReturnHelpfulErrors() {
        assertNotNull(AuthValidator.validateRegister("A", "budi@fishy.id", "Rahasia123", ""))
        assertNotNull(AuthValidator.validateRegister("Budi", "bukan-email", "Rahasia123", ""))
        assertNotNull(AuthValidator.validateRegister("Budi", "budi@fishy.id", "12345", ""))
        assertNotNull(AuthValidator.validateRegister("Budi", "budi@fishy.id", "123456", "0812345678901234567890"))
    }
}
