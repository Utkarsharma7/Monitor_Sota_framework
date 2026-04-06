#include <string>
#include <vector>
#include <chrono>
#include <android/log.h>

#define LOG_TAG "SUMP_ET_TRACER"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

/**
 * ExecuTorch EventTracer integration for capturing operator-level spans.
 *
 * In production, this hooks into ExecuTorch's EventTracer API:
 * - Captures operator start/end events with op name and tensor metadata
 * - Records XNNPACK microkernel selection per operator
 * - Captures QNN HTP delegate compute time and DSP frequency
 * - Memory allocator stats from .pte metadata
 */

struct EventSpan {
    std::string op_name;
    std::string kernel_name;
    double duration_us;
    std::string delegate_info;
    int64_t start_ns;
    int64_t end_ns;
};

static std::vector<EventSpan> g_spans;
static bool g_tracing_active = false;

extern "C" {

void sump_et_start_tracing() {
    g_tracing_active = true;
    g_spans.clear();
    LOGI("EventTracer started");
}

void sump_et_stop_tracing() {
    g_tracing_active = false;
    LOGI("EventTracer stopped, captured %zu spans", g_spans.size());
}

/**
 * Called by ExecuTorch EventTracer for each operator completion.
 * In production: registered via et::EventTracer::set_event_tracer_callback()
 */
void sump_et_on_op_complete(
    const char* op_name,
    const char* delegate_name,
    double duration_us,
    int64_t start_ns,
    int64_t end_ns)
{
    if (!g_tracing_active) return;

    EventSpan span;
    span.op_name = op_name ? op_name : "unknown";
    span.kernel_name = delegate_name ? delegate_name : "";
    span.duration_us = duration_us;
    span.start_ns = start_ns;
    span.end_ns = end_ns;

    g_spans.push_back(std::move(span));
}

/**
 * Records XNNPACK microkernel selection for an operator.
 * Example: qs8-gemm-2x4c8-minmax for quantized GEMM.
 */
void sump_et_on_xnnpack_kernel(
    const char* op_name,
    const char* microkernel_name,
    double duration_us)
{
    if (!g_tracing_active) return;

    EventSpan span;
    span.op_name = op_name ? op_name : "unknown";
    span.kernel_name = microkernel_name ? microkernel_name : "";
    span.duration_us = duration_us;
    span.delegate_info = "xnnpack";
    span.start_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    span.end_ns = span.start_ns + static_cast<int64_t>(duration_us * 1000);

    g_spans.push_back(std::move(span));
}

/**
 * Records Hexagon DSP compute time when QNN HTP delegate is active.
 */
void sump_et_on_htp_compute(
    const char* op_name,
    double dsp_compute_us,
    int dsp_freq_mhz)
{
    if (!g_tracing_active) return;
    LOGI("HTP compute: op=%s, time=%.1f us, freq=%d MHz",
         op_name, dsp_compute_us, dsp_freq_mhz);
}

int sump_et_get_span_count() {
    return static_cast<int>(g_spans.size());
}

void sump_et_clear_spans() {
    g_spans.clear();
}

} // extern "C"
