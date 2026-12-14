package com.neobank.mobile.feature.notifications

import retrofit2.http.GET
import retrofit2.http.Path

interface NotificationsApiService {

    @GET("api/notifications/{userId}")
    suspend fun getNotifications(
        @Path("userId") userId: String
    ): List<NotificationDto>
}
