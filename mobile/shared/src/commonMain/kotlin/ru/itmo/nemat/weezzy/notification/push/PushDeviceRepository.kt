package ru.itmo.nemat.weezzy.notification.push

import ru.itmo.nemat.weezzy.network.apiCall

class PushDeviceRepository(private val api: PushDeviceApi) {

    suspend fun register(token: String, platform: PushPlatform): Result<Unit> =
        apiCall { api.register(RegisterPushDeviceRequest(token, platform)) }

    suspend fun unregister(token: String): Result<Unit> =
        apiCall { api.unregister(UnregisterPushDeviceRequest(token)) }
}
