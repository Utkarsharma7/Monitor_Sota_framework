#include "sump_agent.h"
#include "ring_buffer.h"
#include <sys/socket.h>
#include <netinet/in.h>
#include <unistd.h>
#include <string>
#include <cstring>
#include <chrono>
#include <android/log.h>

#define LOG_TAG "SUMP_TRANSPORT"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace sump {
namespace agent {

/**
 * TCP transport for streaming MetricSamples to the desktop dashboard.
 * Listens on the configured port (default 7700). The desktop connects
 * via ADB port forwarding: `adb forward tcp:7700 tcp:7700`
 *
 * Protocol: 4-byte big-endian length prefix + JSON payload per event.
 */

struct TransportState {
    int server_fd = -1;
    int client_fd = -1;
    int port = 7700;
    bool running = false;
};

static TransportState g_transport;

static std::string sample_to_json(const MetricSample& s) {
    char buf[512];
    snprintf(buf, sizeof(buf),
        "{\"timestamp_ns\":%lld,\"category\":%d,\"key\":\"%s\","
        "\"value\":%.6f,\"unit\":\"%s\",\"backend\":\"%s\"}",
        (long long)s.timestamp_ns, (int)s.category, s.key,
        s.value, s.unit, s.backend_tag);
    return std::string(buf);
}

bool transport_init(int port) {
    g_transport.port = port;
    g_transport.server_fd = socket(AF_INET, SOCK_STREAM, 0);
    if (g_transport.server_fd < 0) {
        LOGE("Failed to create socket");
        return false;
    }

    int opt = 1;
    setsockopt(g_transport.server_fd, SOL_SOCKET, SO_REUSEADDR, &opt, sizeof(opt));

    struct sockaddr_in addr = {};
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = INADDR_ANY;
    addr.sin_port = htons(port);

    if (bind(g_transport.server_fd, (struct sockaddr*)&addr, sizeof(addr)) < 0) {
        LOGE("Failed to bind to port %d", port);
        close(g_transport.server_fd);
        g_transport.server_fd = -1;
        return false;
    }

    listen(g_transport.server_fd, 1);
    g_transport.running = true;

    LOGI("Transport listening on port %d", port);
    return true;
}

bool transport_accept_client() {
    if (g_transport.server_fd < 0) return false;
    g_transport.client_fd = accept(g_transport.server_fd, nullptr, nullptr);
    if (g_transport.client_fd >= 0) {
        LOGI("Dashboard client connected");
        return true;
    }
    return false;
}

bool transport_send_sample(const MetricSample& sample) {
    if (g_transport.client_fd < 0) return false;

    std::string json = sample_to_json(sample);
    uint32_t len = htonl(static_cast<uint32_t>(json.size()));

    if (write(g_transport.client_fd, &len, 4) != 4) {
        LOGE("Failed to send length header");
        close(g_transport.client_fd);
        g_transport.client_fd = -1;
        return false;
    }

    if (write(g_transport.client_fd, json.c_str(), json.size()) !=
        static_cast<ssize_t>(json.size())) {
        LOGE("Failed to send payload");
        close(g_transport.client_fd);
        g_transport.client_fd = -1;
        return false;
    }

    return true;
}

void transport_destroy() {
    g_transport.running = false;
    if (g_transport.client_fd >= 0) {
        close(g_transport.client_fd);
        g_transport.client_fd = -1;
    }
    if (g_transport.server_fd >= 0) {
        close(g_transport.server_fd);
        g_transport.server_fd = -1;
    }
    LOGI("Transport destroyed");
}

} // namespace agent
} // namespace sump
