package com.neobank.mobile.feature.update.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val updateApiService: UpdateApiService
) {
    suspend fun checkUpdate(versionCode: Int, channel: String = "STABLE"): UpdateCheckDto {
        return updateApiService.checkUpdate(versionCode, channel)
    }

    suspend fun downloadApk(releaseId: String, onProgress: (Float) -> Unit = {}): DownloadResult = withContext(Dispatchers.IO) {
        val response = updateApiService.downloadRelease(releaseId)
        if (!response.isSuccessful) {
            throw Exception("Failed to download update: HTTP ${response.code()}")
        }
        val body = response.body() ?: throw Exception("Empty response body")
        val headerChecksum = response.headers()["X-Checksum-SHA256"]

        val apkFile = File(context.cacheDir, "update_${System.currentTimeMillis()}.apk")

        body.byteStream().use { input ->
            FileOutputStream(apkFile).use { output ->
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L
                val buffer = ByteArray(8 * 1024)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    output.write(buffer, 0, bytesRead)
                    downloadedBytes += bytesRead
                    if (totalBytes > 0) {
                        onProgress(downloadedBytes.toFloat() / totalBytes.toFloat())
                    }
                }
                output.flush()
            }
        }

        DownloadResult(apkFile, headerChecksum)
    }
}

data class DownloadResult(
    val file: File,
    val headerChecksum: String?
)
