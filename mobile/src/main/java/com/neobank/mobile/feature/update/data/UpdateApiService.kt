package com.neobank.mobile.feature.update.data

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

interface UpdateApiService {
    @GET("api/releases/check-update")
    suspend fun checkUpdate(
        @Query("versionCode") versionCode: Int,
        @Query("channel") channel: String = "STABLE"
    ): UpdateCheckDto

    @Streaming
    @GET("api/releases/{id}/download")
    suspend fun downloadRelease(@Path("id") id: String): Response<ResponseBody>
}
