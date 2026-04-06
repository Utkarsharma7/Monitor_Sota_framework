package com.sump.core

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import java.io.OutputStream
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streams MetricEvents over a TCP socket for ADB forwarding.
 * Desktop dashboard connects via: adb forward tcp:7700 tcp:7700
 * Protocol: length-prefixed JSON lines over TCP.
 */
class AdbTransport(
    private val eventBus: MetricEventBus,
    private val port: Int = 7700
) {
    private var serverSocket: ServerSocket? = null
    private var transportJob: Job? = null

    fun start(scope: CoroutineScope) {
        transportJob = scope.launch(Dispatchers.IO) {
            serverSocket = ServerSocket(port)
            while (isActive) {
                try {
                    val client = serverSocket?.accept() ?: break
                    launch {
                        streamToClient(client.getOutputStream())
                    }
                } catch (_: Exception) {
                    if (!isActive) break
                }
            }
        }
    }

    private suspend fun streamToClient(output: OutputStream) {
        try {
            eventBus.metricEvents.collectLatest { event ->
                val json = serializeEvent(event)
                val bytes = json.toByteArray(Charsets.UTF_8)
                val header = ByteBuffer.allocate(4)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putInt(bytes.size)
                    .array()
                output.write(header)
                output.write(bytes)
                output.flush()
            }
        } catch (_: Exception) {
            // Client disconnected
        }
    }

    private fun serializeEvent(event: MetricEvent): String {
        return buildString {
            append("{")
            append("\"event_id\":${event.eventId},")
            append("\"run_id\":\"${event.runId}\",")
            append("\"timestamp_ns\":${event.timestampNs},")
            append("\"category\":\"${event.category}\",")
            append("\"key\":\"${event.key}\",")
            append("\"value\":${event.value},")
            append("\"unit\":\"${event.unit}\",")
            append("\"backend\":\"${event.backendTag}\"")
            event.phase?.let { append(",\"phase\":\"$it\"") }
            append("}")
        }
    }

    fun stop() {
        transportJob?.cancel()
        serverSocket?.close()
    }
}
