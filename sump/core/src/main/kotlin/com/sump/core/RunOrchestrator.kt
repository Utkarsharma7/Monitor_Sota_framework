package com.sump.core

import kotlinx.coroutines.*
import java.util.UUID

data class RunSummary(
    val runId: UUID,
    val backend: BackendTag,
    val modelName: String,
    val numIterations: Int,
    val warmupIterations: Int,
    val results: List<GenerationResult>,
    val totalTimeMs: Double,
    val avgTtftMs: Double,
    val avgTpsTokens: Double,
    val p50TtftMs: Double,
    val p95TtftMs: Double,
    val p99TtftMs: Double,
    val p50Tps: Double
)

/**
 * Backend-agnostic orchestrator that drives benchmark runs.
 * It calls ModelAdapter.generate() in a loop, manages warmup vs measured iterations,
 * and publishes lifecycle events so consumers can track progress.
 */
class RunOrchestrator(
    private val eventBus: MetricEventBus,
    private val adapters: Map<BackendTag, ModelAdapter>
) {
    suspend fun executeRun(
        config: RunConfig,
        deviceInfo: DeviceInfo,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Map<BackendTag, RunSummary> {
        val results = mutableMapOf<BackendTag, RunSummary>()
        val prompts = config.effectivePrompts()
        val startTime = System.currentTimeMillis()

        eventBus.emitLifecycle(RunLifecycleEvent.RunStarted(config, deviceInfo))

        try {
            for (backend in config.backends) {
                val adapter = adapters[backend]
                    ?: throw IllegalStateException("No adapter registered for $backend")

                onProgress(0f, "Loading model on $backend...")
                val modelInfo = adapter.loadModel(config.modelPath, config, eventBus)

                val warmupResults = runWarmup(adapter, config, prompts)
                onProgress(0.1f, "$backend warmup complete (${warmupResults.size} runs)")

                val measuredResults = runMeasured(adapter, config, prompts, backend) { iteration ->
                    val progress = 0.1f + 0.9f * (iteration.toFloat() / config.numRuns)
                    onProgress(progress, "$backend iteration $iteration/${config.numRuns}")
                }

                adapter.unloadModel()

                results[backend] = buildSummary(config, backend, modelInfo, measuredResults)
            }

            val totalTime = (System.currentTimeMillis() - startTime).toDouble()
            eventBus.emitLifecycle(RunLifecycleEvent.RunCompleted(config, totalTime))

        } catch (e: Exception) {
            eventBus.emitLifecycle(RunLifecycleEvent.RunFailed(e))
            throw e
        }

        return results
    }

    private suspend fun runWarmup(
        adapter: ModelAdapter,
        config: RunConfig,
        prompts: List<String>
    ): List<GenerationResult> {
        val results = mutableListOf<GenerationResult>()
        repeat(config.warmupRuns) { i ->
            val prompt = prompts[i % prompts.size]
            val warmupRunId = UUID.randomUUID()
            results += adapter.generate(prompt, config.maxTokens, warmupRunId, eventBus)
        }
        return results
    }

    private suspend fun runMeasured(
        adapter: ModelAdapter,
        config: RunConfig,
        prompts: List<String>,
        backend: BackendTag,
        onIteration: (Int) -> Unit
    ): List<GenerationResult> {
        val results = mutableListOf<GenerationResult>()

        repeat(config.numRuns) { i ->
            val prompt = prompts[i % prompts.size]

            eventBus.emitLifecycle(RunLifecycleEvent.IterationStarted(i + 1, backend))

            val result = adapter.generate(prompt, config.maxTokens, config.runId, eventBus)
            results += result

            eventBus.emitLifecycle(RunLifecycleEvent.IterationCompleted(i + 1, backend, result))
            onIteration(i + 1)
        }

        return results
    }

    private fun buildSummary(
        config: RunConfig,
        backend: BackendTag,
        modelInfo: ModelInfo,
        results: List<GenerationResult>
    ): RunSummary {
        val ttfts = results.map { it.ttftMs }.sorted()
        val tps = results.map { it.tokensPerSecond }.sorted()

        return RunSummary(
            runId = config.runId,
            backend = backend,
            modelName = modelInfo.name,
            numIterations = config.numRuns,
            warmupIterations = config.warmupRuns,
            results = results,
            totalTimeMs = results.sumOf { it.totalTimeMs },
            avgTtftMs = ttfts.average(),
            avgTpsTokens = tps.average(),
            p50TtftMs = percentile(ttfts, 50.0),
            p95TtftMs = percentile(ttfts, 95.0),
            p99TtftMs = percentile(ttfts, 99.0),
            p50Tps = percentile(tps, 50.0)
        )
    }

    companion object {
        fun percentile(sorted: List<Double>, p: Double): Double {
            if (sorted.isEmpty()) return 0.0
            val index = (p / 100.0 * (sorted.size - 1))
            val lower = index.toInt()
            val upper = (lower + 1).coerceAtMost(sorted.size - 1)
            val fraction = index - lower
            return sorted[lower] + fraction * (sorted[upper] - sorted[lower])
        }
    }
}
