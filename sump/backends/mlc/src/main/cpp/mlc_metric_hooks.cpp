#include <string>
#include <vector>
#include <chrono>
#include <android/log.h>

#define LOG_TAG "SUMP_MLC_METRICS"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

/**
 * TVM metric hook callbacks for capturing per-op timing data from MLC-LLM.
 *
 * These hooks are registered with the TVM runtime via TVMLogMetric and capture:
 * - Per-operator latency with kernel names and input shapes
 * - Memory pool allocation events from TVM's PoolAllocator
 * - Vulkan pipeline creation and command buffer submission timestamps
 * - KV-cache size per layer
 */

struct OpMetric {
    std::string op_name;
    std::string kernel_name;
    double duration_us;
    std::vector<std::vector<int>> input_shapes;
    int64_t timestamp_ns;
};

static std::vector<OpMetric> g_op_metrics;
static bool g_metrics_enabled = false;

extern "C" {

void sump_mlc_enable_metrics(bool enable) {
    g_metrics_enabled = enable;
    if (!enable) {
        g_op_metrics.clear();
    }
    LOGI("MLC metrics %s", enable ? "enabled" : "disabled");
}

/**
 * Called by TVM runtime for each operator execution.
 * In production, registered via: TVMLogMetric::RegisterCallback(sump_mlc_on_op_complete)
 */
void sump_mlc_on_op_complete(
    const char* op_name,
    const char* kernel_name,
    double duration_us,
    const int* input_shapes,
    int num_dims,
    int num_inputs)
{
    if (!g_metrics_enabled) return;

    OpMetric metric;
    metric.op_name = op_name ? op_name : "unknown";
    metric.kernel_name = kernel_name ? kernel_name : "";
    metric.duration_us = duration_us;
    metric.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();

    int idx = 0;
    for (int i = 0; i < num_inputs && input_shapes; i++) {
        int ndim = input_shapes[idx++];
        std::vector<int> shape;
        for (int d = 0; d < ndim; d++) {
            shape.push_back(input_shapes[idx++]);
        }
        metric.input_shapes.push_back(shape);
    }

    g_op_metrics.push_back(std::move(metric));
}

void sump_mlc_on_memory_alloc(const char* pool_name, size_t bytes) {
    if (!g_metrics_enabled) return;
    LOGI("Memory alloc: pool=%s, bytes=%zu", pool_name, bytes);
}

void sump_mlc_on_vulkan_submit(double cmd_buffer_ms) {
    if (!g_metrics_enabled) return;
    LOGI("Vulkan cmd buffer submit: %.3f ms", cmd_buffer_ms);
}

int sump_mlc_get_op_metrics_count() {
    return static_cast<int>(g_op_metrics.size());
}

void sump_mlc_clear_op_metrics() {
    g_op_metrics.clear();
}

} // extern "C"
