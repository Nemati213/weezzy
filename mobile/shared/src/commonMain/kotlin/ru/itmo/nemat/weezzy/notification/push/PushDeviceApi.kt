package ru.itmo.nemat.weezzy.notification.push

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.setBody

class PushDeviceApi(private val client: HttpClient) {

    suspend fun register(request: RegisterPushDeviceRequest) {
        client.post("api/devices/me") { setBody(request) }
    }

    suspend fun unregister(request: UnregisterPushDeviceRequest) {
        client.delete("api/devices/me") { setBody(request) }
    }
}
