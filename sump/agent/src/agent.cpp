#include "sump_agent.h"
#include "ring_buffer.h"
#include <thread>
#include <atomic>
#include <chrono>
#include <cstring>
#include <android/log.h>

#define LOG_TAG "SUMP_AGENT"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace sump {
namespace agent {

// Forward declarations from sampler modules
void cpu_sampler_init();
MetricSample cpu_sample_utilisation(const char* run_id, const char* backend);
MetricSample cpu_sample_frequency(const char* backend);
MetricSample cpu_sample_cache_misses(const char* backend);
void cpu_sampler_destroy();

void memory_sampler_init();
MetricSample memory_sample_rss(const char* backend);
MetricSample memory_sample_pss(const char* backend);
void memory_sampler_destroy();

void gpu_sampler_init();
MetricSample gpu_sample_busy(const char* backend);
MetricSample gpu_sample_frequency(const char* backend);
MetricSample gpu_sample_vram(const char* backend);
void gpu_sampler_destroy();

void thermal_sampler_init();
MetricSample thermal_sample_cpu(const char* backend);
MetricSample thermal_sample_gpu(const char* backend);
MetricSample thermal_sample_throttle_events(const char* backend);
void thermal_sampler_destroy();

void power_sampler_init();
MetricSample power_sample_battery_drain(const char* backend);
void power_sampler_destroy();

bool transport_init(int port);
bool transport_send_sample(const MetricSample& sample);
void transport_destroy();

struct AgentRuntime {
    AgentConfig config;
    SpscRingBuffer<MetricSample>* ring_buffer = nullptr;
    std::thread sampler_thread;
    std::thread consumer_thread;
    std::atomic<bool> running{false};
    std::atomic<int> sample_count{0};
    MetricCallback callback;
    char run_id[64] = {};
    char backend_tag[16] = {};
};

static AgentRuntime g_runtime;

static void sampler_loop() {
    LOGI("Sampler thread started (interval=%d ms)", g_runtime.config.sampling_interval_ms);

    while (g_runtime.running.load()) {
        const char* backend = g_runtime.backend_tag;

        if (g_runtime.config.enable_cpu_sampler) {
            auto s = cpu_sample_utilisation(g_runtime.run_id, backend);
            g_runtime.ring_buffer->try_push(s);
            auto f = cpu_sample_frequency(backend);
            g_runtime.ring_buffer->try_push(f);
        }

        if (g_runtime.config.enable_memory_sampler) {
            auto s = memory_sample_rss(backend);
            g_runtime.ring_buffer->try_push(s);
        }

        if (g_runtime.config.enable_gpu_sampler) {
            auto s = gpu_sample_busy(backend);
            g_runtime.ring_buffer->try_push(s);
            auto f = gpu_sample_frequency(backend);
            g_runtime.ring_buffer->try_push(f);
        }

        if (g_runtime.config.enable_thermal_sampler) {
            auto cpu = thermal_sample_cpu(backend);
            g_runtime.ring_buffer->try_push(cpu);
            auto gpu = thermal_sample_gpu(backend);
            g_runtime.ring_buffer->try_push(gpu);
        }

        if (g_runtime.config.enable_power_sampler) {
            auto p = power_sample_battery_drain(backend);
            g_runtime.ring_buffer->try_push(p);
        }

        g_runtime.sample_count.fetch_add(1, std::memory_order_relaxed);

        std::this_thread::sleep_for(
            std::chrono::milliseconds(g_runtime.config.sampling_interval_ms));
    }

    LOGI("Sampler thread stopped");
}

static void consumer_loop() {
    LOGI("Consumer thread started");

    while (g_runtime.running.load() || !g_runtime.ring_buffer->empty()) {
        MetricSample sample;
        while (g_runtime.ring_buffer->try_pop(sample)) {
            if (g_runtime.callback) {
                g_runtime.callback(sample);
            }
            transport_send_sample(sample);
        }

        std::this_thread::sleep_for(std::chrono::milliseconds(10));
    }

    // Drain remaining
    MetricSample sample;
    while (g_runtime.ring_buffer->try_pop(sample)) {
        if (g_runtime.callback) {
            g_runtime.callback(sample);
        }
    }

    LOGI("Consumer thread stopped");
}

void agent_init(const AgentConfig& config) {
    g_runtime.config = config;

    size_t capacity = config.ring_buffer_size_bytes / sizeof(MetricSample);
    g_runtime.ring_buffer = new SpscRingBuffer<MetricSample>(capacity);

    if (config.enable_cpu_sampler) cpu_sampler_init();
    if (config.enable_memory_sampler) memory_sampler_init();
    if (config.enable_gpu_sampler) gpu_sampler_init();
    if (config.enable_thermal_sampler) thermal_sampler_init();
    if (config.enable_power_sampler) power_sampler_init();

    transport_init(config.transport_port);

    LOGI("Agent initialized (ring buffer capacity=%zu samples)", capacity);
}

void agent_start(const char* run_id, const char* backend_tag) {
    strncpy(g_runtime.run_id, run_id, sizeof(g_runtime.run_id) - 1);
    strncpy(g_runtime.backend_tag, backend_tag, sizeof(g_runtime.backend_tag) - 1);
    g_runtime.running.store(true);
    g_runtime.sample_count.store(0);

    g_runtime.sampler_thread = std::thread(sampler_loop);
    g_runtime.consumer_thread = std::thread(consumer_loop);

    LOGI("Agent started for run=%s backend=%s", run_id, backend_tag);
}

void agent_stop() {
    g_runtime.running.store(false);

    if (g_runtime.sampler_thread.joinable()) g_runtime.sampler_thread.join();
    if (g_runtime.consumer_thread.joinable()) g_runtime.consumer_thread.join();

    LOGI("Agent stopped (total samples=%d)", g_runtime.sample_count.load());
}

void agent_destroy() {
    if (g_runtime.config.enable_cpu_sampler) cpu_sampler_destroy();
    if (g_runtime.config.enable_memory_sampler) memory_sampler_destroy();
    if (g_runtime.config.enable_gpu_sampler) gpu_sampler_destroy();
    if (g_runtime.config.enable_thermal_sampler) thermal_sampler_destroy();
    if (g_runtime.config.enable_power_sampler) power_sampler_destroy();

    transport_destroy();

    delete g_runtime.ring_buffer;
    g_runtime.ring_buffer = nullptr;

    LOGI("Agent destroyed");
}

void agent_set_callback(MetricCallback callback) {
    g_runtime.callback = callback;
}

bool agent_is_running() {
    return g_runtime.running.load();
}

int agent_get_sample_count() {
    return g_runtime.sample_count.load();
}

double agent_get_overhead_pct() {
    // Approximate: measure sampler thread CPU time vs total
    return 0.0; // TODO: implement via /proc/self/task/<tid>/stat
}

} // namespace agent
} // namespace sump
