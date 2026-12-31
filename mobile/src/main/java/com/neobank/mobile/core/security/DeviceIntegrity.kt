package com.neobank.mobile.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf
import com.neobank.mobile.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Ce qui a été détecté sur l'appareil. */
enum class IntegrityFinding { SU_BINARY, TEST_KEYS, ROOT_APP, EMULATOR }

/**
 * Résultat de la détection. Sur un appareil rooté ou un émulateur, la version release refuse les virements
 * et l'envoi de pièces d'identité (la consultation reste possible). La version debug ne bloque rien
 * (développement sur émulateur).
 *
 * Limite assumée : ces contrôles se contournent sur un appareil que l'attaquant contrôle (Magisk DenyList,
 * Frida). Ils protègent le client honnête ; les vrais contrôles restent côté serveur.
 */
data class IntegrityReport(val findings: Set<IntegrityFinding>, val enforce: Boolean) {
    val compromised: Boolean get() = findings.isNotEmpty()
    val blocksSensitiveActions: Boolean get() = enforce && compromised

    companion object {
        val CLEAN = IntegrityReport(emptySet(), enforce = false)
        const val BLOCK_MESSAGE =
            "Opération refusée : cet appareil semble rooté ou être un émulateur. " +
                "Pour protéger votre argent, les virements et l'envoi de pièces d'identité sont désactivés."
    }
}

/** Valeurs lues sur l'appareil, séparées des règles pour pouvoir tester celles-ci sans Android. */
data class DeviceSignals(
    val buildTags: String?,
    val fingerprint: String,
    val model: String,
    val manufacturer: String,
    val brand: String,
    val device: String,
    val product: String,
    val hardware: String,
    val existingSuPaths: List<String>,
    val installedRootPackages: List<String>,
)

object DeviceIntegrityRules {

    val SU_PATHS = listOf(
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/system/su",
        "/system/bin/.ext/.su", "/system/usr/we-need-root/su-backup", "/system/xbin/mu",
        "/data/local/su", "/data/local/bin/su", "/data/local/xbin/su", "/system/sd/xbin/su",
        "/system/bin/failsafe/su", "/vendor/bin/su", "/cache/su", "/dev/su", "/system/app/Superuser.apk",
    )

    /** Gestionnaires de root et frameworks d'injection (déclarés dans <queries> du manifeste). */
    val ROOT_PACKAGES = listOf(
        "com.topjohnwu.magisk", "io.github.huskydg.magisk", "io.github.vvb2060.magisk",
        "me.weishu.kernelsu", "me.bmax.apatch", "eu.chainfire.supersu", "com.noshufou.android.su",
        "com.koushikdutta.superuser", "com.thirdparty.superuser", "com.yellowes.su",
        "com.kingroot.kinguser", "com.kingo.root", "com.zhiqupk.root.global",
        "com.smedialink.oneclickroot", "com.alephzain.framaroot",
        "de.robv.android.xposed.installer", "org.lsposed.manager",
    )

    fun evaluate(s: DeviceSignals, enforce: Boolean): IntegrityReport {
        val findings = mutableSetOf<IntegrityFinding>()
        if (s.existingSuPaths.isNotEmpty()) findings += IntegrityFinding.SU_BINARY
        if (s.buildTags?.contains("test-keys") == true) findings += IntegrityFinding.TEST_KEYS
        if (s.installedRootPackages.isNotEmpty()) findings += IntegrityFinding.ROOT_APP
        if (isEmulator(s)) findings += IntegrityFinding.EMULATOR
        return IntegrityReport(findings, enforce)
    }

    fun isEmulator(s: DeviceSignals): Boolean =
        s.fingerprint.startsWith("generic") || s.fingerprint.startsWith("unknown") ||
            s.fingerprint.contains("emulator") || s.fingerprint.contains("sdk_gphone") ||
            s.model.contains("google_sdk") || s.model.contains("Emulator") ||
            s.model.contains("Android SDK built for") ||
            s.manufacturer.contains("Genymotion") ||
            (s.brand.startsWith("generic") && s.device.startsWith("generic")) ||
            s.product == "google_sdk" || s.product.startsWith("sdk") || s.product.contains("sdk_gphone") ||
            s.product.contains("emulator") || s.product.contains("simulator") || s.product.contains("vbox86p") ||
            s.hardware in setOf("goldfish", "ranchu", "vbox86")
}

@Singleton
class DeviceIntegrity @Inject constructor(@ApplicationContext private val context: Context) {

    /** Lit les signaux de l'appareil (rapide : quelques tests de fichiers et de paquets). */
    fun check(): IntegrityReport = DeviceIntegrityRules.evaluate(
        DeviceSignals(
            buildTags = Build.TAGS,
            fingerprint = Build.FINGERPRINT,
            model = Build.MODEL,
            manufacturer = Build.MANUFACTURER,
            brand = Build.BRAND,
            device = Build.DEVICE,
            product = Build.PRODUCT,
            hardware = Build.HARDWARE,
            existingSuPaths = DeviceIntegrityRules.SU_PATHS.filter { runCatching { File(it).exists() }.getOrDefault(false) },
            installedRootPackages = DeviceIntegrityRules.ROOT_PACKAGES.filter(::isInstalled),
        ),
        enforce = !BuildConfig.DEBUG,
    )

    private fun isInstalled(packageName: String): Boolean = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }
}

/** Résultat de la détection, disponible dans tous les écrans Compose. */
val LocalDeviceIntegrity = staticCompositionLocalOf { IntegrityReport.CLEAN }
