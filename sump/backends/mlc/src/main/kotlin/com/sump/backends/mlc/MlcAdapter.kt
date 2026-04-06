package com.sump.backends.mlc

import com.sump.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * MLC-LLM backend driver. Wraps the mlc_llm Android AAR to provide
 * a unified ModelAdapter interface. Loads model.so via System.loadLibrary,
 * invokes prefill and decode through JNI, and registers metric hooks
 * at the C++ boundary via TVMLogMetric callbacks.
 */
class MlcAdapter : ModelAdapter {

    override val backendTag = BackendTag.MLC
    override var state: AdapterState = AdapterState.Unloaded
        private set

    private var nativeHandle: Long = 0
    private var currentModelInfo: ModelInfo? = null
    private var config: MlcBackendConfig = MlcBackendConfig()

    override suspend fun loadModel(
        modelPath: String,
        config: RunConfig,
        eventBus: MetricEventBus
    ): ModelInfo = withContext(Dispatchers.IO) {
        state = AdapterState.Loading
        this@MlcAdapter.config = config.mlcConfig

        val startTime = System.nanoTime()
        try {
            val modelDir = File(modelPath)
            require(modelDir.exists()) { "Model path does not exist: $modelPath" }

            val coldLoadStart = System.nanoTime()
            nativeHandle = nativeLoadModel(
                modelPath = modelPath,
                gpuBackend = config.mlcConfig.gpuBackend.toString(),
                quantization = config.mlcConfig.quantization,
                numShards = config.mlcConfig.numShards,
                prefillChunkSize = config.mlcConfig.prefillChunkSize,
                maxNumSequence = config.mlcConfig.maxNumSequence,
                maxTotalSequenceLength = config.mlcConfig.maxTotalSequenceLength
            )
            val coldLoadMs = (System.nanoTime() - coldLoadStart) / 1_000_000.0

            eventBus.emit(MetricEvent.latency(
                runId = config.runId,
                key = "cold_load_ms",
                valueMs = coldLoadMs,
                backend = BackendTag.MLC
            ))

            val tokenizerStart = System.nanoTime()
            nativeInitTokenizer(nativeHandle, modelPath)
            val tokenizerMs = (System.nanoTime() - tokenizerStart) / 1_000_000.0

            eventBus.emit(MetricEvent.latency(
                runId = config.runId,
                key = "tokenizer_init_ms",
                valueMs = tokenizerMs,
                backend = BackendTag.MLC
            ))

            val metadata = nativeGetModelMetadata(nativeHandle)
            val modelInfo = ModelInfo(
                name = metadata["model_name"] ?: File(modelPath).name,
                family = metadata["model_family"] ?: "unknown",
                paramCountBillions = metadata["param_count_b"]?.toFloatOrNull() ?: 0f,
                quantizationScheme = metadata["quantization"] ?: config.mlcConfig.quantization,
                weightBits = metadata["weight_bits"]?.toIntOrNull() ?: 4,
                activationBits = metadata["activation_bits"]?.toIntOrNull(),
                fileSizeBytes = modelDir.walkTopDown().sumOf { it.length() }
            )

            currentModelInfo = modelInfo
            state = AdapterState.Loaded(modelInfo)

            val totalLoadMs = (System.nanoTime() - startTime) / 1_000_000.0
            eventBus.emit(MetricEvent.latency(
                runId = config.runId,
                key = "first_token_ready_ms",
                valueMs = totalLoadMs,
                backend = BackendTag.MLC
            ))

            modelInfo
        } catch (e: Exception) {
            state = AdapterState.Error("Failed to load MLC model: ${e.message}", e)
            throw e
        }
    }

    override suspend fun unloadModel() = withContext(Dispatchers.IO) {
        if (nativeHandle != 0L) {
            nativeUnloadModel(nativeHandle)
            nativeHandle = 0
        }
        currentModelInfo = null
        state = AdapterState.Unloaded
    }

    override suspend fun generate(
        prompt: String,
        maxTokens: Int,
        runId: UUID,
        eventBus: MetricEventBus
    ): GenerationResult = withContext(Dispatchers.IO) {
        require(nativeHandle != 0L) { "Model not loaded" }

        val prefillStart = System.nanoTime()
        nativePrefill(nativeHandle, prompt)
        val prefillMs = (System.nanoTime() - prefillStart) / 1_000_000.0

        eventBus.emit(MetricEvent.latency(
            runId = runId, key = "ttft_ms", valueMs = prefillMs,
            backend = BackendTag.MLC, phase = InferencePhase.PREFILL
        ))

        val perTokenLatencies = mutableListOf<Double>()
        val tokens = mutableListOf<String>()
        val decodeStart = System.nanoTime()

        repeat(maxTokens) {
            val tokenStart = System.nanoTime()
            val token = nativeDecodeStep(nativeHandle)
            val tokenMs = (System.nanoTime() - tokenStart) / 1_000_000.0

            if (token == null || token == "<eos>" || token == "</s>") return@repeat

            tokens.add(token)
            perTokenLatencies.add(tokenMs)

            eventBus.emit(MetricEvent.latency(
                runId = runId, key = "tpot_ms_per_token", valueMs = tokenMs,
                backend = BackendTag.MLC, phase = InferencePhase.DECODE
            ))
        }

        val totalDecodeMs = (System.nanoTime() - decodeStart) / 1_000_000.0
        val totalMs = prefillMs + totalDecodeMs
        val tps = if (totalDecodeMs > 0) tokens.size * 1000.0 / totalDecodeMs else 0.0

        eventBus.emit(MetricEvent.throughput(
            runId = runId, tokensPerSecond = tps,
            backend = BackendTag.MLC, phase = InferencePhase.DECODE
        ))

        val promptTokenCount = nativeTokenize(nativeHandle, prompt)

        nativeResetChat(nativeHandle)

        GenerationResult(
            outputText = tokens.joinToString(""),
            outputTokens = tokens.size,
            promptTokens = promptTokenCount,
            ttftMs = prefillMs,
            totalTimeMs = totalMs,
            tokensPerSecond = tps,
            perTokenLatenciesMs = perTokenLatencies
        )
    }

    override suspend fun prefill(
        prompt: String,
        runId: UUID,
        eventBus: MetricEventBus
    ): Double = withContext(Dispatchers.IO) {
        require(nativeHandle != 0L) { "Model not loaded" }
        val start = System.nanoTime()
        nativePrefill(nativeHandle, prompt)
        val ms = (System.nanoTime() - start) / 1_000_000.0
        nativeResetChat(nativeHandle)
        ms
    }

    override fun getBackendMetadata(): Map<String, String> {
        if (nativeHandle == 0L) return emptyMap()
        return nativeGetModelMetadata(nativeHandle) + mapOf(
            "backend" to "mlc-llm",
            "gpu_backend" to config.gpuBackend.toString(),
            "num_shards" to config.numShards.toString(),
            "prefill_chunk_size" to config.prefillChunkSize.toString()
        )
    }

    override fun isCompatible(modelPath: String): Boolean {
        val dir = File(modelPath)
        if (!dir.isDirectory) return false
        return dir.listFiles()?.any { it.extension == "so" || it.name.endsWith(".so") } == true
    }

    override fun getQuantizationScheme(modelPath: String): String? {
        val configFile = File(modelPath, "mlc-chat-config.json")
        if (!configFile.exists()) return null
        val content = configFile.readText()
        val regex = """"quantization"\s*:\s*"([^"]+)"""".toRegex()
        return regex.find(content)?.groupValues?.get(1)
    }

    // JNI bridge methods — implemented in mlc_jni_bridge.cpp
    private external fun nativeLoadModel(
        modelPath: String, gpuBackend: String, quantization: String,
        numShards: Int, prefillChunkSize: Int, maxNumSequence: Int,
        maxTotalSequenceLength: Int
    ): Long

    private external fun nativeUnloadModel(handle: Long)
    private external fun nativeInitTokenizer(handle: Long, modelPath: String)
    private external fun nativePrefill(handle: Long, prompt: String)
    private external fun nativeDecodeStep(handle: Long): String?
    private external fun nativeResetChat(handle: Long)
    private external fun nativeTokenize(handle: Long, text: String): Int
    private external fun nativeGetModelMetadata(handle: Long): Map<String, String>

    companion object {
        init {
            System.loadLibrary("sump_mlc_bridge")
        }
    }
}
