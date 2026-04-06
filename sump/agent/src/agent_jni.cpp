#include <jni.h>
#include "sump_agent.h"
#include <string>

extern "C" {

JNIEXPORT void JNICALL
Java_com_sump_agent_NativeAgent_nativeInit(
    JNIEnv *env, jobject thiz,
    jint sampling_interval_ms, jint ring_buffer_size_mb,
    jboolean cpu, jboolean memory, jboolean gpu,
    jboolean thermal, jboolean power, jint port)
{
    sump::agent::AgentConfig config;
    config.sampling_interval_ms = sampling_interval_ms;
    config.ring_buffer_size_bytes = ring_buffer_size_mb * 1024 * 1024;
    config.enable_cpu_sampler = cpu;
    config.enable_memory_sampler = memory;
    config.enable_gpu_sampler = gpu;
    config.enable_thermal_sampler = thermal;
    config.enable_power_sampler = power;
    config.transport_port = port;

    sump::agent::agent_init(config);
}

JNIEXPORT void JNICALL
Java_com_sump_agent_NativeAgent_nativeStart(
    JNIEnv *env, jobject thiz, jstring run_id, jstring backend_tag)
{
    const char *rid = env->GetStringUTFChars(run_id, nullptr);
    const char *tag = env->GetStringUTFChars(backend_tag, nullptr);
    sump::agent::agent_start(rid, tag);
    env->ReleaseStringUTFChars(run_id, rid);
    env->ReleaseStringUTFChars(backend_tag, tag);
}

JNIEXPORT void JNICALL
Java_com_sump_agent_NativeAgent_nativeStop(JNIEnv *env, jobject thiz) {
    sump::agent::agent_stop();
}

JNIEXPORT void JNICALL
Java_com_sump_agent_NativeAgent_nativeDestroy(JNIEnv *env, jobject thiz) {
    sump::agent::agent_destroy();
}

JNIEXPORT jboolean JNICALL
Java_com_sump_agent_NativeAgent_nativeIsRunning(JNIEnv *env, jobject thiz) {
    return sump::agent::agent_is_running();
}

JNIEXPORT jint JNICALL
Java_com_sump_agent_NativeAgent_nativeGetSampleCount(JNIEnv *env, jobject thiz) {
    return sump::agent::agent_get_sample_count();
}

JNIEXPORT jdouble JNICALL
Java_com_sump_agent_NativeAgent_nativeGetOverheadPct(JNIEnv *env, jobject thiz) {
    return sump::agent::agent_get_overhead_pct();
}

} // extern "C"
