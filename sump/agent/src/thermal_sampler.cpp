#include "sump_agent.h"
#include <fstream>
#include <string>
#include <chrono>
#include <dirent.h>
#include <android/log.h>

#define LOG_TAG "SUMP_THERMAL"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace sump {
namespace agent {

/**
 * Thermal sampler reading from Android thermal sysfs.
 * Scans /sys/class/thermal/thermal_zone* for CPU and GPU temperatures.
 * Also detects thermal throttling by monitoring cpufreq scaling.
 */

static const char* THERMAL_BASE = "/sys/class/thermal";

struct ThermalZone {
    std::string path;
    std::string type;
    bool is_cpu = false;
    bool is_gpu = false;
};

static std::vector<ThermalZone> g_zones;
static long g_prev_max_freq = 0;
static int g_throttle_count = 0;

static std::string read_file_str(const std::string& path) {
    std::ifstream f(path);
    std::string val;
    std::getline(f, val);
    return val;
}

void thermal_sampler_init() {
    DIR* dir = opendir(THERMAL_BASE);
    if (!dir) {
        LOGI("Cannot open thermal sysfs");
        return;
    }

    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        std::string name = entry->d_name;
        if (name.find("thermal_zone") != 0) continue;

        ThermalZone zone;
        zone.path = std::string(THERMAL_BASE) + "/" + name;
        zone.type = read_file_str(zone.path + "/type");

        std::string type_lower = zone.type;
        for (auto& c : type_lower) c = tolower(c);

        zone.is_cpu = type_lower.find("cpu") != std::string::npos ||
                      type_lower.find("tsens_tz_sensor") != std::string::npos;
        zone.is_gpu = type_lower.find("gpu") != std::string::npos;

        g_zones.push_back(zone);
    }
    closedir(dir);

    LOGI("Thermal sampler initialized, found %zu zones", g_zones.size());
}

MetricSample thermal_sample_cpu(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::POWER_THERMAL;
    strncpy(sample.key, "cpu_temp_celsius", sizeof(sample.key));
    strncpy(sample.unit, "C", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    double max_temp = 0;
    for (const auto& zone : g_zones) {
        if (!zone.is_cpu) continue;
        std::string temp_str = read_file_str(zone.path + "/temp");
        try {
            double temp = std::stod(temp_str);
            if (temp > 1000) temp /= 1000.0; // millidegrees to degrees
            if (temp > max_temp) max_temp = temp;
        } catch (...) {}
    }

    sample.value = max_temp;
    return sample;
}

MetricSample thermal_sample_gpu(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::POWER_THERMAL;
    strncpy(sample.key, "gpu_temp_celsius", sizeof(sample.key));
    strncpy(sample.unit, "C", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    double max_temp = 0;
    for (const auto& zone : g_zones) {
        if (!zone.is_gpu) continue;
        std::string temp_str = read_file_str(zone.path + "/temp");
        try {
            double temp = std::stod(temp_str);
            if (temp > 1000) temp /= 1000.0;
            if (temp > max_temp) max_temp = temp;
        } catch (...) {}
    }

    sample.value = max_temp;
    return sample;
}

MetricSample thermal_sample_throttle_events(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::POWER_THERMAL;
    strncpy(sample.key, "throttle_events", sizeof(sample.key));
    strncpy(sample.unit, "count", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    std::string max_freq_str = read_file_str(
        "/sys/devices/system/cpu/cpu0/cpufreq/scaling_max_freq");
    try {
        long max_freq = std::stol(max_freq_str);
        if (g_prev_max_freq > 0 && max_freq < g_prev_max_freq) {
            g_throttle_count++;
        }
        g_prev_max_freq = max_freq;
    } catch (...) {}

    sample.value = static_cast<double>(g_throttle_count);
    return sample;
}

void thermal_sampler_destroy() {
    g_zones.clear();
    g_throttle_count = 0;
    g_prev_max_freq = 0;
}

} // namespace agent
} // namespace sump
