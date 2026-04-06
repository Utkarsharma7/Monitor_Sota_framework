package com.sump.core

import java.util.UUID

enum class MetricCategory {
    LATENCY,
    THROUGHPUT,
    MEMORY,
    CPU,
    GPU,
    POWER_THERMAL,
    MODEL_LOAD,
    QUANTIZATION,
    QUALITY
}

enum class BackendTag {
    MLC,
    EXECUTORCH;

    override fun toString(): String = when (this) {
        MLC -> "mlc"
        EXECUTORCH -> "executorch"
    }

    companion object {
        fun fromString(value: String): BackendTag = when (value.lowercase()) {
            "mlc" -> MLC
            "executorch", "et" -> EXECUTORCH
            else -> throw IllegalArgumentException("Unknown backend: $value")
        }
    }
}

enum class InferencePhase {
    PREFILL,
    DECODE,
    FULL;

    override fun toString(): String = name.lowercase()
}

data class MetricEvent(
    val eventId: Long = 0,
    val runId: UUID,
    val timestampNs: Long,
    val category: MetricCategory,
    val key: String,
    val value: Double,
    val unit: String,
    val backendTag: BackendTag,
    val phase: InferencePhase? = null,
    val metadata: Map<String, String> = emptyMap()
) {
    companion object {
        fun latency(
            runId: UUID,
            key: String,
            valueMs: Double,
            backend: BackendTag,
            phase: InferencePhase? = null
        ) = MetricEvent(
            runId = runId,
            timestampNs = System.nanoTime(),
            category = MetricCategory.LATENCY,
            key = key,
            value = valueMs,
            unit = "ms",
            backendTag = backend,
            phase = phase
        )

        fun throughput(
            runId: UUID,
            tokensPerSecond: Double,
            backend: BackendTag,
            phase: InferencePhase? = null
        ) = MetricEvent(
            runId = runId,
            timestampNs = System.nanoTime(),
            category = MetricCategory.THROUGHPUT,
            key = "tokens_per_second",
            value = tokensPerSecond,
            unit = "tok/s",
            backendTag = backend,
            phase = phase
        )

        fun memory(
            runId: UUID,
            key: String,
            valueMb: Double,
            backend: BackendTag
        ) = MetricEvent(
            runId = runId,
            timestampNs = System.nanoTime(),
            category = MetricCategory.MEMORY,
            key = key,
            value = valueMb,
            unit = "MB",
            backendTag = backend
        )

        fun cpu(
            runId: UUID,
            key: String,
            value: Double,
            unit: String,
            backend: BackendTag
        ) = MetricEvent(
            runId = runId,
            timestampNs = System.nanoTime(),
            category = MetricCategory.CPU,
            key = key,
            value = value,
            unit = unit,
            backendTag = backend
        )

        fun gpu(
            runId: UUID,
            key: String,
            value: Double,
            unit: String,
            backend: BackendTag
        ) = MetricEvent(
            runId = runId,
            timestampNs = System.nanoTime(),
            category = MetricCategory.GPU,
            key = key,
            value = value,
            unit = unit,
            backendTag = backend
        )

        fun powerThermal(
            runId: UUID,
            key: String,
            value: Double,
            unit: String,
            backend: BackendTag
        ) = MetricEvent(
            runId = runId,
            timestampNs = System.nanoTime(),
            category = MetricCategory.POWER_THERMAL,
            key = key,
            value = value,
            unit = unit,
            backendTag = backend
        )
    }
}

data class PerOpEvent(
    val opEventId: Long = 0,
    val runId: UUID,
    val phase: InferencePhase,
    val opName: String,
    val kernelName: String? = null,
    val durationUs: Double,
    val inputShapes: List<List<Int>> = emptyList(),
    val backendTag: BackendTag,
    val timestampNs: Long = System.nanoTime(),
    val metadata: Map<String, String> = emptyMap()
)
