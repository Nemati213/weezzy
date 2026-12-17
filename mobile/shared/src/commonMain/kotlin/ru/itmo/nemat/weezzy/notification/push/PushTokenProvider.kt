package ru.itmo.nemat.weezzy.notification.push

interface PushTokenProvider {
    val platform: PushPlatform
    suspend fun currentToken(): String?
    suspend fun deleteToken()
}
