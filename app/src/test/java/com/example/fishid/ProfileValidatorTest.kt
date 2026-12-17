package com.example.fishid

import com.example.fishid.ui.components.formatIsoDateToIndonesian
import com.example.fishid.ui.components.formatUserRoleLabel
import com.example.fishid.ui.screens.developer.DeveloperConfig
import com.example.fishid.ui.screens.profile.ProfileValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileValidatorTest {

    @Test
    fun validProfileUpdatePassesValidation() {
        assertNull(
            ProfileValidator.validateProfileUpdate(
                name = "Budi Santoso",
                phone = "081234567890",
                address = "Kolam Blok A, Sleman, Yogyakarta"
            )
        )
        assertNull(
            ProfileValidator.validateProfileUpdate(
                name = "Siti Aminah",
                phone = "",
                address = ""
            )
        )
        assertNull(
            ProfileValidator.validateProfileUpdate(
                name = "Andi Wijaya",
                phone = "+62 812-3456-7890",
                address = "Kabupaten Klaten"
            )
        )
    }

    @Test
    fun invalidProfileUpdateReturnsError() {
        assertNotNull(ProfileValidator.validateProfileUpdate("A", "08123456789", "Sleman"))
        assertNotNull(ProfileValidator.validateProfileUpdate("   ", "08123456789", "Sleman"))
        assertNotNull(ProfileValidator.validateProfileUpdate("a".repeat(101), "08123456789", ""))
        assertNotNull(ProfileValidator.validateProfileUpdate("Budi", "12345", ""))
        assertNotNull(ProfileValidator.validateProfileUpdate("Budi", "abc-0812345", ""))
        assertNotNull(ProfileValidator.validateProfileUpdate("Budi", "08123456789", "x".repeat(256)))
    }

    @Test
    fun validPasswordChangePassesValidation() {
        assertNull(
            ProfileValidator.validatePasswordChange(
                oldPassword = "PasswordLama123",
                newPassword = "PasswordBaru456",
                confirmPassword = "PasswordBaru456"
            )
        )
    }

    @Test
    fun invalidPasswordChangeReturnsError() {
        assertNotNull(ProfileValidator.validatePasswordChange("", "PasswordBaru123", "PasswordBaru123"))
        assertNotNull(ProfileValidator.validatePasswordChange("Lama123", "12345", "12345"))
        assertNotNull(ProfileValidator.validatePasswordChange("Lama123", "a".repeat(101), "a".repeat(101)))
        assertNotNull(ProfileValidator.validatePasswordChange("Lama123", "Baru1234", "Beda1234"))
        assertNotNull(ProfileValidator.validatePasswordChange("Sama1234", "Sama1234", "Sama1234"))
    }

    @Test
    fun dateAndRoleFormattersWorkCleanly() {
        assertEquals("-", formatIsoDateToIndonesian(null))
        assertEquals("-", formatIsoDateToIndonesian("   "))

        val formatted = formatIsoDateToIndonesian("2026-12-09T08:30:00.000000Z")
        assertTrue(formatted.contains("09"))
        assertTrue(formatted.contains("2026"))

        assertEquals("Pembudidaya", formatUserRoleLabel("pembudidaya"))
        assertEquals("Pembudidaya", formatUserRoleLabel(null))
        assertEquals("Pembudidaya", formatUserRoleLabel("  "))
        assertEquals("Administrator", formatUserRoleLabel("ADMIN"))
        assertEquals("Manajer", formatUserRoleLabel("manajer"))
    }

    @Test
    fun developerConfigContainsExactTeamMembersAndAppMetadata() {
        assertEquals("Fishy.id", DeveloperConfig.APP_NAME)
        assertEquals("Tim Pengembang Fishy.id", DeveloperConfig.TEAM_SUBTITLE)
        assertEquals(3, DeveloperConfig.teamMembers.size)
        assertEquals("Syahril Nur Febian", DeveloperConfig.teamMembers[0].name)
        assertEquals("6304240006", DeveloperConfig.teamMembers[0].nim)
        assertEquals("Frontend Developer", DeveloperConfig.teamMembers[0].role)
        assertNotNull(DeveloperConfig.teamMembers[0].photoRes)
        assertEquals("Suci Rahmawati", DeveloperConfig.teamMembers[1].name)
        assertEquals("6304240019", DeveloperConfig.teamMembers[1].nim)
        assertEquals("Backend Developer", DeveloperConfig.teamMembers[1].role)
        assertNotNull(DeveloperConfig.teamMembers[1].photoRes)
        assertEquals("Indri Nabila", DeveloperConfig.teamMembers[2].name)
        assertEquals("6304240020", DeveloperConfig.teamMembers[2].nim)
        assertEquals("Documentation", DeveloperConfig.teamMembers[2].role)
        assertNotNull(DeveloperConfig.teamMembers[2].photoRes)
        assertTrue(DeveloperConfig.teamMembers.all { it.responsibilities.size == 4 })
        assertTrue(DeveloperConfig.COPYRIGHT_TEXT.contains("Fishy.id"))
    }
}
