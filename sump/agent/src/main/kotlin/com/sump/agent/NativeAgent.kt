package com.sump.agent

import com.sump.core.AgentConfig
import com.sump.core.BackendTag
import com.sump.core.MetricCategory
import com.sump.core.MetricEvent
import com.sump.core.MetricEventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Kotlin wrapper around the NDK telemetry agent.
 * Bridges the C++ SPSC ring buffer consumer to the MetricEventBus.
 */
class NativeAgent(
    private val eventBus: MetricEventBus,
    private val config: AgentConfig = AgentConfig()
) {
    private var isInitialized = false

    fun initialize() {
        if (isInitialized) return
        nativeInit(
            config.samplingIntervalMs.toInt(),
            config.ringBufferSizeMb,
            config.enableCpuSampler,
            config.enableMemorySampler,
            config.enableGpuSampler,
            config.enableThermalSampler,
            config.enablePowerSampler,
            config.adbForwardPort
        )
        isInitialized = true
    }

    fun start(runId: UUID, backend: BackendTag, scope: CoroutineScope) {
        if (!isInitialized) initialize()
        nativeStart(runId.toString(), backend.toString())
    }

    fun stop() {
        nativeStop()
    }

    fun destroy() {
        nativeDestroy()
        isInitialized = false
    }

    val isRunning: Boolean get() = nativeIsRunning()
    val sampleCount: Int get() = nativeGetSampleCount()
    val overheadPct: Double get() = nativeGetOverheadPct()

    private external fun nativeInit(
        samplingIntervalMs: Int, ringBufferSizeMb: Int,
        cpu: Boolean, memory: Boolean, gpu: Boolean,
        thermal: Boolean, power: Boolean, port: Int
    )
    private external fun nativeStart(runId: String, backendTag: String)
    private external fun nativeStop()
    private external fun nativeDestroy()
    private external fun nativeIsRunning(): Boolean
    private external fun nativeGetSampleCount(): Int
    private external fun nativeGetOverheadPct(): Double

    companion object {
        init {
            System.loadLibrary("sump_agent_jni")
        }
    }
}
