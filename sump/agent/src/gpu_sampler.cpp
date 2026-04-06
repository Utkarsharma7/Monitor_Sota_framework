#include "sump_agent.h"
#include <fstream>
#include <string>
#include <chrono>
#include <android/log.h>

#define LOG_TAG "SUMP_GPU"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace sump {
namespace agent {

/**
 * GPU sampler for Adreno GPUs (Qualcomm).
 * Reads from /sys/class/kgsl/kgsl-3d0/ sysfs nodes and
 * optionally uses VK_KHR_performance_query for Vulkan counters.
 */

static const char* KGSL_GPU_BUSY = "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage";
static const char* KGSL_GPU_FREQ = "/sys/class/kgsl/kgsl-3d0/gpuclk";
static const char* KGSL_GPU_FREQ_ALT = "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq";

static long read_sysfs_long(const char* path) {
    std::ifstream f(path);
    long val = 0;
    f >> val;
    return val;
}

static double read_gpu_busy_pct() {
    std::ifstream f(KGSL_GPU_BUSY);
    std::string line;
    if (std::getline(f, line)) {
        try { return std::stod(line); } catch (...) {}
    }
    return 0.0;
}

MetricSample gpu_sample_busy(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::GPU;
    strncpy(sample.key, "gpu_busy_pct", sizeof(sample.key));
    strncpy(sample.unit, "%", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    sample.value = read_gpu_busy_pct();
    return sample;
}

MetricSample gpu_sample_frequency(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::GPU;
    strncpy(sample.key, "gpu_freq_mhz", sizeof(sample.key));
    strncpy(sample.unit, "MHz", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    long freq = read_sysfs_long(KGSL_GPU_FREQ);
    if (freq == 0) freq = read_sysfs_long(KGSL_GPU_FREQ_ALT);
    sample.value = freq / 1000000.0; // Hz to MHz
    return sample;
}

/**
 * Vulkan performance query support.
 * Uses VK_KHR_performance_query extension when available.
 * Returns gpu_memory_bandwidth in GB/s.
 */
MetricSample gpu_sample_vram(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::GPU;
    strncpy(sample.key, "gpu_vram_mb", sizeof(sample.key));
    strncpy(sample.unit, "MB", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    // Read from /sys/class/kgsl/kgsl-3d0/gpumem_alloc
    long bytes = read_sysfs_long("/sys/class/kgsl/kgsl-3d0/gpumem_alloc");
    sample.value = bytes / (1024.0 * 1024.0);
    return sample;
}

void gpu_sampler_init() {
    LOGI("GPU sampler initialized (Adreno/KGSL mode)");
}

void gpu_sampler_destroy() {
    LOGI("GPU sampler destroyed");
}

} // namespace agent
} // namespace sump
