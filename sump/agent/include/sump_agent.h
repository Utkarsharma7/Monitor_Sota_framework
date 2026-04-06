#pragma once

#include <cstdint>
#include <cstddef>
#include <functional>

namespace sump {
namespace agent {

enum class MetricCategory : uint8_t {
    LATENCY = 0,
    THROUGHPUT,
    MEMORY,
    CPU,
    GPU,
    POWER_THERMAL,
    MODEL_LOAD,
    QUANTIZATION,
    QUALITY
};

struct MetricSample {
    int64_t timestamp_ns;
    MetricCategory category;
    char key[64];
    double value;
    char unit[16];
    char backend_tag[16];
};

struct AgentConfig {
    int sampling_interval_ms = 50;
    size_t ring_buffer_size_bytes = 4 * 1024 * 1024; // 4 MB
    bool enable_cpu_sampler = true;
    bool enable_memory_sampler = true;
    bool enable_gpu_sampler = true;
    bool enable_thermal_sampler = true;
    bool enable_power_sampler = true;
    int transport_port = 7700;
    bool persist_to_sqlite = true;
};

using MetricCallback = std::function<void(const MetricSample&)>;

void agent_init(const AgentConfig& config);
void agent_start(const char* run_id, const char* backend_tag);
void agent_stop();
void agent_destroy();

void agent_set_callback(MetricCallback callback);

bool agent_is_running();
int agent_get_sample_count();
double agent_get_overhead_pct();

} // namespace agent
} // namespace sump
