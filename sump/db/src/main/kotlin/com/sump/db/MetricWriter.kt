package com.sump.db

import com.sump.core.MetricEvent
import com.sump.core.MetricEventBus
import com.sump.core.PerOpEvent
import com.sump.db.entities.MetricEventEntity
import com.sump.db.entities.PerOpEventEntity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

/**
 * Subscribes to the MetricEventBus and persists all events to SQLite.
 * Batches writes for efficiency — flushes every 100 events or 500ms, whichever comes first.
 */
class MetricWriter(
    private val database: SumpDatabase,
    private val eventBus: MetricEventBus,
    private val batchSize: Int = 100,
    private val flushIntervalMs: Long = 500
) {
    private var writerJob: Job? = null
    private val metricBuffer = mutableListOf<MetricEventEntity>()
    private val perOpBuffer = mutableListOf<PerOpEventEntity>()

    fun start(scope: CoroutineScope) {
        writerJob = scope.launch(Dispatchers.IO) {
            launch { collectMetricEvents() }
            launch { collectPerOpEvents() }
            launch { periodicFlush() }
        }
    }

    private suspend fun collectMetricEvents() {
        eventBus.metricEvents.collect { event ->
            synchronized(metricBuffer) {
                metricBuffer.add(event.toEntity())
                if (metricBuffer.size >= batchSize) {
                    flushMetrics()
                }
            }
        }
    }

    private suspend fun collectPerOpEvents() {
        eventBus.perOpEvents.collect { event ->
            synchronized(perOpBuffer) {
                perOpBuffer.add(event.toEntity())
                if (perOpBuffer.size >= batchSize) {
                    flushPerOps()
                }
            }
        }
    }

    private suspend fun periodicFlush() {
        while (true) {
            delay(flushIntervalMs)
            flush()
        }
    }

    suspend fun flush() {
        flushMetrics()
        flushPerOps()
    }

    private suspend fun flushMetrics() {
        val batch: List<MetricEventEntity>
        synchronized(metricBuffer) {
            batch = metricBuffer.toList()
            metricBuffer.clear()
        }
        if (batch.isNotEmpty()) {
            database.metricEventDao().insertAll(batch)
        }
    }

    private suspend fun flushPerOps() {
        val batch: List<PerOpEventEntity>
        synchronized(perOpBuffer) {
            batch = perOpBuffer.toList()
            perOpBuffer.clear()
        }
        if (batch.isNotEmpty()) {
            database.perOpEventDao().insertAll(batch)
        }
    }

    fun stop() {
        writerJob?.cancel()
    }

    private fun MetricEvent.toEntity() = MetricEventEntity(
        runId = runId.toString(),
        timestampNs = timestampNs,
        category = category.name,
        key = key,
        value = value,
        unit = unit,
        backendTag = backendTag.toString(),
        phase = phase?.toString(),
        metadataJson = if (metadata.isEmpty()) "{}" else
            metadata.entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" }
    )

    private fun PerOpEvent.toEntity() = PerOpEventEntity(
        runId = runId.toString(),
        phase = phase.toString(),
        opName = opName,
        kernelName = kernelName,
        durationUs = durationUs,
        inputShapesJson = inputShapes.toString(),
        backendTag = backendTag.toString(),
        timestampNs = timestampNs,
        metadataJson = if (metadata.isEmpty()) "{}" else
            metadata.entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" }
    )
}
