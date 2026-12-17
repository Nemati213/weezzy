package ru.itmo.nemat.weezzy.notification.push

import kotlinx.serialization.Serializable

@Serializable
enum class PushPlatform { ANDROID, IOS }

@Serializable
data class RegisterPushDeviceRequest(val token: String, val platform: PushPlatform)

@Serializable
data class UnregisterPushDeviceRequest(val token: String)
