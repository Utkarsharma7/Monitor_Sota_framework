package com.sump.core

import java.util.UUID

data class RunConfig(
    val runId: UUID = UUID.randomUUID(),
    val backends: List<BackendTag>,
    val modelPath: String,
    val modelName: String = "",
    val numRuns: Int = 10,
    val warmupRuns: Int = 3,
    val maxTokens: Int = 256,
    val promptFile: String? = null,
    val prompts: List<String> = emptyList(),
    val outputDir: String = "./results",
    val mlcConfig: MlcBackendConfig = MlcBackendConfig(),
    val executorchConfig: ExecuTorchBackendConfig = ExecuTorchBackendConfig(),
    val agentConfig: AgentConfig = AgentConfig(),
    val deviceFilter: String? = null,
    val tags: Map<String, String> = emptyMap()
) {
    fun effectivePrompts(): List<String> = prompts.ifEmpty {
        listOf("The meaning of life is")
    }
}

data class MlcBackendConfig(
    val gpuBackend: GpuBackend = GpuBackend.VULKAN,
    val quantization: String = "q4f16_1",
    val numShards: Int = 1,
    val prefillChunkSize: Int = 512,
    val maxNumSequence: Int = 1,
    val kvCachePageSize: Int = 16,
    val maxTotalSequenceLength: Int = 4096
)

enum class GpuBackend {
    VULKAN,
    OPENCL;

    override fun toString(): String = name.lowercase()
}

data class ExecuTorchBackendConfig(
    val delegate: ExecuTorchDelegate = ExecuTorchDelegate.XNNPACK,
    val numThreads: Int = 4,
    val useFp16: Boolean = false,
    val htpPerformanceMode: HtpPerformanceMode = HtpPerformanceMode.BALANCED,
    val xnnpackFlags: Int = 0
)

enum class ExecuTorchDelegate {
    XNNPACK,
    QNN_HTP;

    override fun toString(): String = name.lowercase()
}

enum class HtpPerformanceMode {
    BURST,
    SUSTAINED_HIGH_PERFORMANCE,
    BALANCED;

    override fun toString(): String = name.lowercase()
}

data class AgentConfig(
    val samplingIntervalMs: Long = 50,
    val ringBufferSizeMb: Int = 4,
    val enableCpuSampler: Boolean = true,
    val enableMemorySampler: Boolean = true,
    val enableGpuSampler: Boolean = true,
    val enableThermalSampler: Boolean = true,
    val enablePowerSampler: Boolean = true,
    val adbForwardPort: Int = 7700,
    val persistToSqlite: Boolean = true
)

data class DeviceInfo(
    val deviceId: UUID = UUID.randomUUID(),
    val adbSerial: String,
    val model: String,
    val manufacturer: String,
    val socModel: String,
    val androidApi: Int,
    val cpuClusters: List<CpuCluster>,
    val gpuModel: String,
    val totalRamMb: Long,
    val vulkanVersion: String? = null
)

data class CpuCluster(
    val name: String,
    val cores: List<Int>,
    val maxFreqMhz: Int,
    val architecture: String
)
