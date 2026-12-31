package com.neobank.mobile.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceIntegrityRulesTest {

    /** Un vrai téléphone, propre (Pixel 8, build officiel). */
    private val pixel = DeviceSignals(
        buildTags = "release-keys",
        fingerprint = "google/shiba/shiba:15/AP4A.250105.002/12701944:user/release-keys",
        model = "Pixel 8", manufacturer = "Google", brand = "google", device = "shiba",
        product = "shiba", hardware = "shiba",
        existingSuPaths = emptyList(), installedRootPackages = emptyList(),
    )

    @Test
    fun `telephone propre - rien n'est bloque`() {
        val r = DeviceIntegrityRules.evaluate(pixel, enforce = true)
        assertTrue(r.findings.isEmpty())
        assertFalse(r.blocksSensitiveActions)
    }

    @Test
    fun `binaire su present - bloque en release`() {
        val r = DeviceIntegrityRules.evaluate(pixel.copy(existingSuPaths = listOf("/system/xbin/su")), enforce = true)
        assertEquals(setOf(IntegrityFinding.SU_BINARY), r.findings)
        assertTrue(r.blocksSensitiveActions)
    }

    @Test
    fun `magisk installe et build test-keys sont detectes`() {
        val r = DeviceIntegrityRules.evaluate(
            pixel.copy(installedRootPackages = listOf("com.topjohnwu.magisk"), buildTags = "test-keys"), enforce = true,
        )
        assertEquals(setOf(IntegrityFinding.ROOT_APP, IntegrityFinding.TEST_KEYS), r.findings)
    }

    @Test
    fun `emulateur Android Studio detecte`() {
        val emu = pixel.copy(
            fingerprint = "google/sdk_gphone64_x86_64/emu64xa:15/AE3A.240806.005/12228598:user/release-keys",
            model = "sdk_gphone64_x86_64", product = "sdk_gphone64_x86_64", hardware = "ranchu", device = "emu64xa",
        )
        assertTrue(DeviceIntegrityRules.isEmulator(emu))
        assertEquals(setOf(IntegrityFinding.EMULATOR), DeviceIntegrityRules.evaluate(emu, enforce = true).findings)
    }

    @Test
    fun `telephones courants non pris pour des emulateurs`() {
        val samsung = pixel.copy(
            fingerprint = "samsung/a55xnseea/a55x:14/UP1A.231005.007/A556BXXU1AXD1:user/release-keys",
            model = "SM-A556B", manufacturer = "samsung", brand = "samsung", device = "a55x",
            product = "a55xnseea", hardware = "s5e8845",
        )
        val xiaomi = pixel.copy(
            fingerprint = "Redmi/sapphire_global/sapphire:14/UKQ1.230917.001/V816.0.6.0.UMGMIXM:user/release-keys",
            model = "23129RAA4G", manufacturer = "Xiaomi", brand = "Redmi", device = "sapphire",
            product = "sapphire_global", hardware = "qcom",
        )
        assertFalse(DeviceIntegrityRules.isEmulator(samsung))
        assertFalse(DeviceIntegrityRules.isEmulator(xiaomi))
    }

    @Test
    fun `version debug - detecte mais ne bloque pas`() {
        val r = DeviceIntegrityRules.evaluate(pixel.copy(existingSuPaths = listOf("/sbin/su")), enforce = false)
        assertTrue(r.compromised)
        assertFalse(r.blocksSensitiveActions)
    }
}
