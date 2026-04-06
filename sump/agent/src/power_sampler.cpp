#include "sump_agent.h"
#include <fstream>
#include <string>
#include <chrono>
#include <android/log.h>

#define LOG_TAG "SUMP_POWER"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace sump {
namespace agent {

/**
 * Power sampler using Android BatteryManager stats and /sys/class/power_supply/.
 * Captures battery drain rate and computes energy-per-token.
 */

static const char* POWER_SUPPLY_BASE = "/sys/class/power_supply/battery";

static std::string read_file_str(const std::string& path) {
    std::ifstream f(path);
    std::string val;
    std::getline(f, val);
    return val;
}

static long read_file_long(const std::string& path) {
    std::ifstream f(path);
    long val = 0;
    f >> val;
    return val;
}

struct PowerState {
    long prev_charge_uah = 0;
    int64_t prev_timestamp_ns = 0;
    int total_tokens = 0;
};

static PowerState g_power_state;

void power_sampler_init() {
    g_power_state.prev_charge_uah = read_file_long(
        std::string(POWER_SUPPLY_BASE) + "/charge_counter");
    g_power_state.prev_timestamp_ns =
        std::chrono::steady_clock::now().time_since_epoch().count();
    g_power_state.total_tokens = 0;
    LOGI("Power sampler initialized");
}

MetricSample power_sample_battery_drain(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::POWER_THERMAL;
    strncpy(sample.key, "battery_drain_ma", sizeof(sample.key));
    strncpy(sample.unit, "mA", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    // Read current_now in microamps (negative = discharging)
    long current_ua = read_file_long(std::string(POWER_SUPPLY_BASE) + "/current_now");
    sample.value = std::abs(current_ua) / 1000.0; // uA to mA

    return sample;
}

MetricSample power_sample_voltage(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::POWER_THERMAL;
    strncpy(sample.key, "battery_voltage_mv", sizeof(sample.key));
    strncpy(sample.unit, "mV", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    long voltage_uv = read_file_long(std::string(POWER_SUPPLY_BASE) + "/voltage_now");
    sample.value = voltage_uv / 1000.0; // uV to mV

    return sample;
}

MetricSample power_sample_energy_per_token(const char* backend, int token_count) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::POWER_THERMAL;
    strncpy(sample.key, "energy_per_token_mj", sizeof(sample.key));
    strncpy(sample.unit, "mJ", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    long current_charge = read_file_long(std::string(POWER_SUPPLY_BASE) + "/charge_counter");
    long voltage_uv = read_file_long(std::string(POWER_SUPPLY_BASE) + "/voltage_now");

    long charge_diff_uah = std::abs(current_charge - g_power_state.prev_charge_uah);
    double energy_uj = charge_diff_uah * (voltage_uv / 1e6) * 3.6; // uAh * V * 3.6 = mJ
    double energy_mj = energy_uj;

    if (token_count > 0) {
        sample.value = energy_mj / token_count;
    }

    g_power_state.prev_charge_uah = current_charge;
    return sample;
}

void power_sampler_destroy() {
    LOGI("Power sampler destroyed");
}

} // namespace agent
} // namespace sump
