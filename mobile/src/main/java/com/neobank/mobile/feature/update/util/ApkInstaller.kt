package com.neobank.mobile.feature.update.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ApkInstaller @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun verifyAndInstall(apkFile: File, expectedSha256: String?, headerChecksum: String?) {
        val computedHash = computeSha256(apkFile)

        if (!expectedSha256.isNullOrBlank() && !computedHash.equals(expectedSha256, ignoreCase = true)) {
            apkFile.delete()
            throw SecurityException("SHA-256 checksum mismatch with latest release record! Expected: $expectedSha256, Computed: $computedHash")
        }

        if (!headerChecksum.isNullOrBlank() && !computedHash.equals(headerChecksum, ignoreCase = true)) {
            apkFile.delete()
            throw SecurityException("SHA-256 checksum mismatch with X-Checksum-SHA256 header! Expected: $headerChecksum, Computed: $computedHash")
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { fis ->
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (fis.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
