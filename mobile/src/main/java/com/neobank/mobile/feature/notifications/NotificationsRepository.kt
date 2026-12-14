package com.neobank.mobile.feature.notifications

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationsRepository @Inject constructor(
    private val notificationsApiService: NotificationsApiService
) {
    suspend fun getNotifications(userId: String): List<NotificationDto> {
        return notificationsApiService.getNotifications(userId)
    }
}
