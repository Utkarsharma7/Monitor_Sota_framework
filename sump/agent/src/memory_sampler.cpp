#include "sump_agent.h"
#include <fstream>
#include <sstream>
#include <string>
#include <chrono>
#include <android/log.h>

#define LOG_TAG "SUMP_MEM"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace sump {
namespace agent {

struct MemoryInfo {
    long vm_rss_kb = 0;
    long vm_size_kb = 0;
    long vm_peak_kb = 0;
    long vm_swap_kb = 0;
};

static MemoryInfo parse_proc_status() {
    MemoryInfo info;
    std::ifstream status("/proc/self/status");
    std::string line;

    while (std::getline(status, line)) {
        std::istringstream iss(line);
        std::string key;
        long value;
        iss >> key >> value;

        if (key == "VmRSS:") info.vm_rss_kb = value;
        else if (key == "VmSize:") info.vm_size_kb = value;
        else if (key == "VmPeak:") info.vm_peak_kb = value;
        else if (key == "VmSwap:") info.vm_swap_kb = value;
    }

    return info;
}

static long get_pss_kb() {
    std::ifstream smaps("/proc/self/smaps_rollup");
    std::string line;
    while (std::getline(smaps, line)) {
        if (line.find("Pss:") == 0) {
            std::istringstream iss(line);
            std::string key;
            long value;
            iss >> key >> value;
            return value;
        }
    }
    return 0;
}

MetricSample memory_sample_rss(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::MEMORY;
    strncpy(sample.key, "peak_rss_mb", sizeof(sample.key));
    strncpy(sample.unit, "MB", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    MemoryInfo info = parse_proc_status();
    sample.value = info.vm_rss_kb / 1024.0;

    return sample;
}

MetricSample memory_sample_pss(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::MEMORY;
    strncpy(sample.key, "pss_mb", sizeof(sample.key));
    strncpy(sample.unit, "MB", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    sample.value = get_pss_kb() / 1024.0;
    return sample;
}

MetricSample memory_sample_vm_peak(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::MEMORY;
    strncpy(sample.key, "vm_peak_mb", sizeof(sample.key));
    strncpy(sample.unit, "MB", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    MemoryInfo info = parse_proc_status();
    sample.value = info.vm_peak_kb / 1024.0;
    return sample;
}

void memory_sampler_init() {
    LOGI("Memory sampler initialized");
}

void memory_sampler_destroy() {
    LOGI("Memory sampler destroyed");
}

} // namespace agent
} // namespace sump
