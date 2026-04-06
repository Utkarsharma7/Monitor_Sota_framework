package com.sump.core

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Central event bus that all metric producers (backend drivers, NDK agent, etc.)
 * publish into, and all consumers (SQLite writer, ADB transport, dashboard) subscribe to.
 *
 * Uses a SharedFlow with a replay buffer so late subscribers can catch recent events,
 * and an extra buffer to absorb bursts from the NDK ring buffer flush.
 */
class MetricEventBus(
    replaySize: Int = 64,
    extraBufferCapacity: Int = 1024
) {
    private val _metricEvents = MutableSharedFlow<MetricEvent>(
        replay = replaySize,
        extraBufferCapacity = extraBufferCapacity,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private val _perOpEvents = MutableSharedFlow<PerOpEvent>(
        replay = replaySize,
        extraBufferCapacity = extraBufferCapacity,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private val _runLifecycleEvents = MutableSharedFlow<RunLifecycleEvent>(
        replay = 8,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    val metricEvents: SharedFlow<MetricEvent> = _metricEvents.asSharedFlow()
    val perOpEvents: SharedFlow<PerOpEvent> = _perOpEvents.asSharedFlow()
    val runLifecycleEvents: SharedFlow<RunLifecycleEvent> = _runLifecycleEvents.asSharedFlow()

    suspend fun emit(event: MetricEvent) {
        _metricEvents.emit(event)
    }

    suspend fun emitPerOp(event: PerOpEvent) {
        _perOpEvents.emit(event)
    }

    suspend fun emitLifecycle(event: RunLifecycleEvent) {
        _runLifecycleEvents.emit(event)
    }

    fun tryEmit(event: MetricEvent): Boolean = _metricEvents.tryEmit(event)

    fun tryEmitPerOp(event: PerOpEvent): Boolean = _perOpEvents.tryEmit(event)
}

sealed class RunLifecycleEvent {
    data class RunStarted(
        val runConfig: RunConfig,
        val deviceInfo: DeviceInfo
    ) : RunLifecycleEvent()

    data class IterationStarted(
        val iteration: Int,
        val backend: BackendTag
    ) : RunLifecycleEvent()

    data class IterationCompleted(
        val iteration: Int,
        val backend: BackendTag,
        val result: GenerationResult
    ) : RunLifecycleEvent()

    data class RunCompleted(
        val runConfig: RunConfig,
        val totalTimeMs: Double
    ) : RunLifecycleEvent()

    data class RunFailed(
        val error: Throwable
    ) : RunLifecycleEvent()
}
