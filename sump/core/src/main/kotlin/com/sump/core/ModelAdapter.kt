package com.sump.core

import java.util.UUID

data class ModelInfo(
    val modelId: UUID = UUID.randomUUID(),
    val name: String,
    val family: String,
    val paramCountBillions: Float,
    val quantizationScheme: String,
    val weightBits: Int,
    val activationBits: Int? = null,
    val sourceUrl: String? = null,
    val sha256: String? = null,
    val fileSizeBytes: Long = 0
)

data class GenerationResult(
    val outputText: String,
    val outputTokens: Int,
    val promptTokens: Int,
    val ttftMs: Double,
    val totalTimeMs: Double,
    val tokensPerSecond: Double,
    val perTokenLatenciesMs: List<Double> = emptyList()
)

sealed class AdapterState {
    data object Unloaded : AdapterState()
    data object Loading : AdapterState()
    data class Loaded(val modelInfo: ModelInfo) : AdapterState()
    data class Error(val message: String, val cause: Throwable? = null) : AdapterState()
}

/**
 * Common interface for both MLC-LLM and ExecuTorch backend drivers.
 * Each backend implements this to provide a unified control surface.
 */
interface ModelAdapter {

    val backendTag: BackendTag
    val state: AdapterState

    /**
     * Load a model from the given path with the specified configuration.
     * Emits MODEL_LOAD metric events for cold_load_ms, tokenizer_init_ms, etc.
     */
    suspend fun loadModel(
        modelPath: String,
        config: RunConfig,
        eventBus: MetricEventBus
    ): ModelInfo

    /**
     * Unload the current model and free all resources.
     */
    suspend fun unloadModel()

    /**
     * Run inference on a single prompt. Returns generation output plus timing info.
     * Emits per-token LATENCY and THROUGHPUT events via the eventBus.
     */
    suspend fun generate(
        prompt: String,
        maxTokens: Int,
        runId: UUID,
        eventBus: MetricEventBus
    ): GenerationResult

    /**
     * Run the prefill phase only (useful for isolated prefill benchmarking).
     */
    suspend fun prefill(
        prompt: String,
        runId: UUID,
        eventBus: MetricEventBus
    ): Double // returns prefill time in ms

    /**
     * Retrieve backend-specific metadata (quantization config, compile info, etc.)
     */
    fun getBackendMetadata(): Map<String, String>

    /**
     * Check if the model format at the given path is compatible with this backend.
     */
    fun isCompatible(modelPath: String): Boolean

    /**
     * Retrieve the quantization scheme from model metadata.
     */
    fun getQuantizationScheme(modelPath: String): String?
}
