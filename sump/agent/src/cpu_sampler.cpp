#include "sump_agent.h"
#include <fstream>
#include <sstream>
#include <string>
#include <vector>
#include <chrono>
#include <android/log.h>
#include <unistd.h>
#include <linux/perf_event.h>
#include <sys/syscall.h>

#define LOG_TAG "SUMP_CPU"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace sump {
namespace agent {

struct CpuTimes {
    long user = 0, nice = 0, system = 0, idle = 0;
    long iowait = 0, irq = 0, softirq = 0, steal = 0;

    long total() const { return user + nice + system + idle + iowait + irq + softirq + steal; }
    long active() const { return total() - idle - iowait; }
};

struct CpuSamplerState {
    CpuTimes prev_total;
    std::vector<CpuTimes> prev_per_core;
    int perf_fd_cache_misses = -1;
    int perf_fd_ctx_switches = -1;
};

static CpuSamplerState g_state;

static CpuTimes parse_cpu_line(const std::string& line) {
    CpuTimes t;
    std::istringstream iss(line);
    std::string label;
    iss >> label >> t.user >> t.nice >> t.system >> t.idle
        >> t.iowait >> t.irq >> t.softirq >> t.steal;
    return t;
}

static int perf_event_open(struct perf_event_attr *attr, pid_t pid,
                            int cpu, int group_fd, unsigned long flags) {
    return syscall(__NR_perf_event_open, attr, pid, cpu, group_fd, flags);
}

void cpu_sampler_init() {
    // Set up perf_event for L3 cache misses (no root required on Android 9+)
    struct perf_event_attr pe = {};
    pe.type = PERF_TYPE_HARDWARE;
    pe.size = sizeof(pe);
    pe.config = PERF_COUNT_HW_CACHE_MISSES;
    pe.disabled = 1;
    pe.exclude_kernel = 1;
    pe.exclude_hv = 1;

    g_state.perf_fd_cache_misses = perf_event_open(&pe, 0, -1, -1, 0);
    if (g_state.perf_fd_cache_misses >= 0) {
        ioctl(g_state.perf_fd_cache_misses, PERF_EVENT_IOC_ENABLE, 0);
    }

    // Context switches
    pe.config = PERF_COUNT_SW_CONTEXT_SWITCHES;
    pe.type = PERF_TYPE_SOFTWARE;
    g_state.perf_fd_ctx_switches = perf_event_open(&pe, 0, -1, -1, 0);
    if (g_state.perf_fd_ctx_switches >= 0) {
        ioctl(g_state.perf_fd_ctx_switches, PERF_EVENT_IOC_ENABLE, 0);
    }

    LOGI("CPU sampler initialized (perf_event cache_misses fd=%d, ctx_switches fd=%d)",
         g_state.perf_fd_cache_misses, g_state.perf_fd_ctx_switches);
}

MetricSample cpu_sample_utilisation(const char* run_id, const char* backend) {
    std::ifstream proc_stat("/proc/stat");
    std::string line;

    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::CPU;
    strncpy(sample.unit, "%", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    if (std::getline(proc_stat, line)) {
        CpuTimes curr = parse_cpu_line(line);
        long total_diff = curr.total() - g_state.prev_total.total();
        long active_diff = curr.active() - g_state.prev_total.active();

        double utilisation = (total_diff > 0) ? (100.0 * active_diff / total_diff) : 0.0;

        strncpy(sample.key, "cpu_utilisation_pct", sizeof(sample.key));
        sample.value = utilisation;
        g_state.prev_total = curr;
    }

    return sample;
}

MetricSample cpu_sample_frequency(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::CPU;
    strncpy(sample.key, "cpu_freq_mhz", sizeof(sample.key));
    strncpy(sample.unit, "MHz", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    std::ifstream freq_file("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq");
    long freq_khz = 0;
    if (freq_file >> freq_khz) {
        sample.value = freq_khz / 1000.0;
    }

    return sample;
}

MetricSample cpu_sample_cache_misses(const char* backend) {
    MetricSample sample = {};
    sample.timestamp_ns = std::chrono::steady_clock::now().time_since_epoch().count();
    sample.category = MetricCategory::CPU;
    strncpy(sample.key, "cache_misses_l3", sizeof(sample.key));
    strncpy(sample.unit, "count", sizeof(sample.unit));
    strncpy(sample.backend_tag, backend, sizeof(sample.backend_tag));

    if (g_state.perf_fd_cache_misses >= 0) {
        long long count = 0;
        read(g_state.perf_fd_cache_misses, &count, sizeof(count));
        sample.value = static_cast<double>(count);
    }

    return sample;
}

void cpu_sampler_destroy() {
    if (g_state.perf_fd_cache_misses >= 0) close(g_state.perf_fd_cache_misses);
    if (g_state.perf_fd_ctx_switches >= 0) close(g_state.perf_fd_ctx_switches);
    g_state.perf_fd_cache_misses = -1;
    g_state.perf_fd_ctx_switches = -1;
}

} // namespace agent
} // namespace sump
