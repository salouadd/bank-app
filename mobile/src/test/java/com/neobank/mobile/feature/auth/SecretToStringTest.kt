package com.neobank.mobile.feature.auth

import com.neobank.mobile.feature.coach.TotpCodeRequest
import com.neobank.mobile.feature.coach.TotpEnrollmentDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les secrets ne doivent jamais apparaître dans toString(), mais doivent toujours partir dans le JSON. */
class SecretToStringTest {

    @Test
    fun `les secrets sont masques dans toString`() {
        val textes = listOf(
            LoginRequest("a@test.ma", "MotDePasse-Secret1"),
            RegisterRequest(email = "a@test.ma", password = "MotDePasse-Secret1", firstName = "A", lastName = "B"),
            LoginResponse(accessToken = "eyJ.jeton.secret", expiresIn = 900),
            TotpEnrollmentDto(secret = "JBSWY3DPEHPK3PXP", otpauthUri = "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP"),
            TotpCodeRequest("123456"),
        ).map { it.toString() }
        for (t in textes) {
            assertFalse(t, t.contains("MotDePasse-Secret1") || t.contains("eyJ") || t.contains("JBSWY3DPEHPK3PXP") || t.contains("123456"))
            assertTrue(t, t.contains("***"))
        }
    }

    @Test
    fun `le JSON envoye au serveur contient toujours le mot de passe`() {
        val json = Json.encodeToString(LoginRequest("a@test.ma", "MotDePasse-Secret1"))
        assertTrue(json, json.contains("\"password\":\"MotDePasse-Secret1\""))
    }
}
