package com.sump.backends.executorch

import com.sump.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * ExecuTorch backend driver. Links against executorch.aar and loads .pte bundles
 * via the Module API. Captures timing via EventTracer hooks. Delegate selection
 * (XNNPACK vs Hexagon QNN) is configured at adapter init time.
 */
class ExecuTorchAdapter : ModelAdapter {

    override val backendTag = BackendTag.EXECUTORCH
    override var state: AdapterState = AdapterState.Unloaded
        private set

    private var nativeHandle: Long = 0
    private var currentModelInfo: ModelInfo? = null
    private var config: ExecuTorchBackendConfig = ExecuTorchBackendConfig()

    override suspend fun loadModel(
        modelPath: String,
        config: RunConfig,
        eventBus: MetricEventBus
    ): ModelInfo = withContext(Dispatchers.IO) {
        state = AdapterState.Loading
        this@ExecuTorchAdapter.config = config.executorchConfig

        try {
            val modelFile = File(modelPath)
            require(modelFile.exists()) { "Model path does not exist: $modelPath" }

            val coldLoadStart = System.nanoTime()
            nativeHandle = nativeLoadModel(
                modelPath = modelPath,
                delegate = config.executorchConfig.delegate.toString(),
                numThreads = config.executorchConfig.numThreads,
                useFp16 = config.executorchConfig.useFp16,
                htpPerformanceMode = config.executorchConfig.htpPerformanceMode.toString()
            )
            val coldLoadMs = (System.nanoTime() - coldLoadStart) / 1_000_000.0

            eventBus.emit(MetricEvent.latency(
                runId = config.runId, key = "cold_load_ms",
                valueMs = coldLoadMs, backend = BackendTag.EXECUTORCH
            ))

            val tokenizerStart = System.nanoTime()
            nativeInitTokenizer(nativeHandle, modelPath)
            val tokenizerMs = (System.nanoTime() - tokenizerStart) / 1_000_000.0

            eventBus.emit(MetricEvent.latency(
                runId = config.runId, key = "tokenizer_init_ms",
                valueMs = tokenizerMs, backend = BackendTag.EXECUTORCH
            ))

            val metadata = nativeGetModelMetadata(nativeHandle)
            val pteFile = if (modelFile.isFile && modelFile.extension == "pte") modelFile
                else modelFile.walkTopDown().firstOrNull { it.extension == "pte" }

            val modelInfo = ModelInfo(
                name = metadata["model_name"] ?: modelFile.nameWithoutExtension,
                family = metadata["model_family"] ?: "unknown",
                paramCountBillions = metadata["param_count_b"]?.toFloatOrNull() ?: 0f,
                quantizationScheme = metadata["quantization"] ?: "unknown",
                weightBits = metadata["weight_bits"]?.toIntOrNull() ?: 8,
                activationBits = metadata["activation_bits"]?.toIntOrNull(),
                fileSizeBytes = pteFile?.length() ?: 0
            )

            currentModelInfo = modelInfo
            state = AdapterState.Loaded(modelInfo)

            val memoryMeta = nativeGetMemoryStats(nativeHandle)
            memoryMeta["planned_memory_mb"]?.toDoubleOrNull()?.let { mb ->
                eventBus.emit(MetricEvent.memory(
                    runId = config.runId, key = "planned_memory_mb",
                    valueMb = mb, backend = BackendTag.EXECUTORCH
                ))
            }

            modelInfo
        } catch (e: Exception) {
            state = AdapterState.Error("Failed to load ExecuTorch model: ${e.message}", e)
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

        nativeEnableEventTracer(nativeHandle, true)

        val prefillStart = System.nanoTime()
        nativePrefill(nativeHandle, prompt)
        val prefillMs = (System.nanoTime() - prefillStart) / 1_000_000.0

        eventBus.emit(MetricEvent.latency(
            runId = runId, key = "ttft_ms", valueMs = prefillMs,
            backend = BackendTag.EXECUTORCH, phase = InferencePhase.PREFILL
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
                backend = BackendTag.EXECUTORCH, phase = InferencePhase.DECODE
            ))
        }

        val totalDecodeMs = (System.nanoTime() - decodeStart) / 1_000_000.0
        val totalMs = prefillMs + totalDecodeMs
        val tps = if (totalDecodeMs > 0) tokens.size * 1000.0 / totalDecodeMs else 0.0

        eventBus.emit(MetricEvent.throughput(
            runId = runId, tokensPerSecond = tps,
            backend = BackendTag.EXECUTORCH, phase = InferencePhase.DECODE
        ))

        flushEventTracerSpans(runId, eventBus)
        nativeEnableEventTracer(nativeHandle, false)

        val promptTokenCount = nativeTokenize(nativeHandle, prompt)
        nativeResetState(nativeHandle)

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
        nativeResetState(nativeHandle)
        ms
    }

    override fun getBackendMetadata(): Map<String, String> {
        if (nativeHandle == 0L) return emptyMap()
        return nativeGetModelMetadata(nativeHandle) + mapOf(
            "backend" to "executorch",
            "delegate" to config.delegate.toString(),
            "num_threads" to config.numThreads.toString(),
            "use_fp16" to config.useFp16.toString()
        )
    }

    override fun isCompatible(modelPath: String): Boolean {
        val file = File(modelPath)
        if (file.isFile) return file.extension == "pte"
        return file.walkTopDown().any { it.extension == "pte" }
    }

    override fun getQuantizationScheme(modelPath: String): String? {
        val file = File(modelPath)
        val name = if (file.isFile) file.nameWithoutExtension else file.name
        return when {
            "int4" in name || "q4" in name -> "int4"
            "int8" in name || "q8" in name -> "int8"
            "fp16" in name -> "fp16"
            else -> null
        }
    }

    private suspend fun flushEventTracerSpans(runId: UUID, eventBus: MetricEventBus) {
        val spans = nativeGetEventTracerSpans(nativeHandle)
        for (span in spans) {
            val parts = span.split("|")
            if (parts.size >= 3) {
                eventBus.emitPerOp(PerOpEvent(
                    runId = runId,
                    phase = InferencePhase.DECODE,
                    opName = parts[0],
                    kernelName = parts.getOrNull(1),
                    durationUs = parts[2].toDoubleOrNull() ?: 0.0,
                    backendTag = BackendTag.EXECUTORCH
                ))
            }
        }
    }

    // JNI bridge methods — implemented in et_jni_bridge.cpp
    private external fun nativeLoadModel(
        modelPath: String, delegate: String, numThreads: Int,
        useFp16: Boolean, htpPerformanceMode: String
    ): Long

    private external fun nativeUnloadModel(handle: Long)
    private external fun nativeInitTokenizer(handle: Long, modelPath: String)
    private external fun nativePrefill(handle: Long, prompt: String)
    private external fun nativeDecodeStep(handle: Long): String?
    private external fun nativeResetState(handle: Long)
    private external fun nativeTokenize(handle: Long, text: String): Int
    private external fun nativeGetModelMetadata(handle: Long): Map<String, String>
    private external fun nativeGetMemoryStats(handle: Long): Map<String, String>
    private external fun nativeEnableEventTracer(handle: Long, enable: Boolean)
    private external fun nativeGetEventTracerSpans(handle: Long): Array<String>

    companion object {
        init {
            System.loadLibrary("sump_et_bridge")
        }
    }
}
