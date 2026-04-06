#include <jni.h>
#include <string>
#include <android/log.h>
#include <unordered_map>
#include <memory>
#include <vector>

#define LOG_TAG "SUMP_ET"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/**
 * ExecuTorch JNI Bridge
 *
 * Wraps the ExecuTorch C++ Module API. In production, links against the
 * ExecuTorch runtime and loads .pte bundles. EventTracer hooks capture
 * operator-level spans with op names, kernel selections, and tensor metadata.
 */

struct EtModelContext {
    std::string model_path;
    std::string delegate;
    int num_threads;
    bool use_fp16;
    std::string htp_perf_mode;
    bool is_loaded = false;
    bool event_tracer_enabled = false;
    std::vector<std::string> event_spans;
    // In production: executorch::runtime::Module*, tokenizer handle, etc.
};

static std::unordered_map<jlong, std::unique_ptr<EtModelContext>> g_contexts;
static jlong g_next_handle = 1;

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeLoadModel(
    JNIEnv *env, jobject thiz,
    jstring model_path, jstring delegate, jint num_threads,
    jboolean use_fp16, jstring htp_perf_mode)
{
    const char *path = env->GetStringUTFChars(model_path, nullptr);
    const char *del = env->GetStringUTFChars(delegate, nullptr);
    const char *htp = env->GetStringUTFChars(htp_perf_mode, nullptr);

    LOGI("Loading ExecuTorch model from %s (delegate=%s, threads=%d)", path, del, num_threads);

    auto ctx = std::make_unique<EtModelContext>();
    ctx->model_path = path;
    ctx->delegate = del;
    ctx->num_threads = num_threads;
    ctx->use_fp16 = use_fp16;
    ctx->htp_perf_mode = htp;

    // TODO: Link against ExecuTorch runtime:
    // auto module = std::make_unique<executorch::runtime::Module>(path);
    // Configure delegate (XNNPACK or QNN HTP)
    // if (delegate == "xnnpack") { module->load_method("forward", xnnpack_backend); }

    ctx->is_loaded = true;

    env->ReleaseStringUTFChars(model_path, path);
    env->ReleaseStringUTFChars(delegate, del);
    env->ReleaseStringUTFChars(htp_perf_mode, htp);

    jlong handle = g_next_handle++;
    g_contexts[handle] = std::move(ctx);

    LOGI("ExecuTorch model loaded, handle=%lld", (long long)handle);
    return handle;
}

JNIEXPORT void JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeUnloadModel(
    JNIEnv *env, jobject thiz, jlong handle)
{
    auto it = g_contexts.find(handle);
    if (it != g_contexts.end()) {
        LOGI("Unloading ExecuTorch model, handle=%lld", (long long)handle);
        g_contexts.erase(it);
    }
}

JNIEXPORT void JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeInitTokenizer(
    JNIEnv *env, jobject thiz, jlong handle, jstring model_path)
{
    LOGI("Initializing tokenizer for ET handle=%lld", (long long)handle);
    // TODO: Load tokenizer (sentencepiece or HF tokenizer)
}

JNIEXPORT void JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativePrefill(
    JNIEnv *env, jobject thiz, jlong handle, jstring prompt)
{
    const char *prompt_str = env->GetStringUTFChars(prompt, nullptr);
    LOGI("ET Prefill: %s", prompt_str);
    // TODO: module->execute("prefill", input_tensor)
    env->ReleaseStringUTFChars(prompt, prompt_str);
}

JNIEXPORT jstring JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeDecodeStep(
    JNIEnv *env, jobject thiz, jlong handle)
{
    // TODO: module->execute("decode") and convert output token ID to string
    return nullptr;
}

JNIEXPORT void JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeResetState(
    JNIEnv *env, jobject thiz, jlong handle)
{
    auto it = g_contexts.find(handle);
    if (it != g_contexts.end()) {
        it->second->event_spans.clear();
    }
}

JNIEXPORT jint JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeTokenize(
    JNIEnv *env, jobject thiz, jlong handle, jstring text)
{
    return 0;
}

JNIEXPORT jobject JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeGetModelMetadata(
    JNIEnv *env, jobject thiz, jlong handle)
{
    jclass mapClass = env->FindClass("java/util/HashMap");
    jmethodID mapInit = env->GetMethodID(mapClass, "<init>", "()V");
    jmethodID mapPut = env->GetMethodID(mapClass, "put",
        "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;");

    jobject map = env->NewObject(mapClass, mapInit);

    auto it = g_contexts.find(handle);
    if (it != g_contexts.end()) {
        auto &ctx = it->second;
        auto putStr = [&](const char *key, const std::string &val) {
            env->CallObjectMethod(map, mapPut,
                env->NewStringUTF(key), env->NewStringUTF(val.c_str()));
        };
        putStr("backend", "executorch");
        putStr("delegate", ctx->delegate);
        putStr("model_path", ctx->model_path);
    }

    return map;
}

JNIEXPORT jobject JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeGetMemoryStats(
    JNIEnv *env, jobject thiz, jlong handle)
{
    jclass mapClass = env->FindClass("java/util/HashMap");
    jmethodID mapInit = env->GetMethodID(mapClass, "<init>", "()V");
    jobject map = env->NewObject(mapClass, mapInit);
    // TODO: Extract memory stats from .pte metadata
    return map;
}

JNIEXPORT void JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeEnableEventTracer(
    JNIEnv *env, jobject thiz, jlong handle, jboolean enable)
{
    auto it = g_contexts.find(handle);
    if (it != g_contexts.end()) {
        it->second->event_tracer_enabled = enable;
        if (!enable) {
            it->second->event_spans.clear();
        }
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_sump_backends_executorch_ExecuTorchAdapter_nativeGetEventTracerSpans(
    JNIEnv *env, jobject thiz, jlong handle)
{
    auto it = g_contexts.find(handle);
    std::vector<std::string> spans;
    if (it != g_contexts.end()) {
        spans = it->second->event_spans;
    }

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(spans.size(), stringClass, nullptr);
    for (size_t i = 0; i < spans.size(); i++) {
        env->SetObjectArrayElement(arr, i, env->NewStringUTF(spans[i].c_str()));
    }
    return arr;
}

} // extern "C"
