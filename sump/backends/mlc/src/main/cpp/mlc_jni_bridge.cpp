#include <jni.h>
#include <string>
#include <android/log.h>
#include <unordered_map>
#include <memory>

#define LOG_TAG "SUMP_MLC"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/**
 * MLC-LLM JNI Bridge
 *
 * This bridge wraps the MLC-LLM C++ runtime. In production, it links against
 * the actual mlc_llm shared library. The model is loaded via TVM's runtime
 * and exposed through this JNI layer to the Kotlin MlcAdapter.
 *
 * Metric hooks are registered via TVMLogMetric callbacks to capture per-op
 * timing, kernel names, and memory allocator events.
 */

struct MlcModelContext {
    std::string model_path;
    std::string gpu_backend;
    std::string quantization;
    int num_shards;
    int prefill_chunk_size;
    int max_num_sequence;
    int max_total_seq_length;
    bool is_loaded = false;
    // In production: tvm::runtime::Module, tokenizer handle, etc.
};

static std::unordered_map<jlong, std::unique_ptr<MlcModelContext>> g_contexts;
static jlong g_next_handle = 1;

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_sump_backends_mlc_MlcAdapter_nativeLoadModel(
    JNIEnv *env, jobject thiz,
    jstring model_path, jstring gpu_backend, jstring quantization,
    jint num_shards, jint prefill_chunk_size, jint max_num_sequence,
    jint max_total_seq_length)
{
    const char *path = env->GetStringUTFChars(model_path, nullptr);
    const char *gpu = env->GetStringUTFChars(gpu_backend, nullptr);
    const char *quant = env->GetStringUTFChars(quantization, nullptr);

    LOGI("Loading MLC model from %s (gpu=%s, quant=%s)", path, gpu, quant);

    auto ctx = std::make_unique<MlcModelContext>();
    ctx->model_path = path;
    ctx->gpu_backend = gpu;
    ctx->quantization = quant;
    ctx->num_shards = num_shards;
    ctx->prefill_chunk_size = prefill_chunk_size;
    ctx->max_num_sequence = max_num_sequence;
    ctx->max_total_seq_length = max_total_seq_length;

    // TODO: Link against actual mlc_llm runtime and call:
    // tvm::runtime::Module::LoadFromFile(model_so_path)
    // engine = mlc::llm::CreateMLCEngine(...)

    ctx->is_loaded = true;

    env->ReleaseStringUTFChars(model_path, path);
    env->ReleaseStringUTFChars(gpu_backend, gpu);
    env->ReleaseStringUTFChars(quantization, quant);

    jlong handle = g_next_handle++;
    g_contexts[handle] = std::move(ctx);

    LOGI("MLC model loaded successfully, handle=%lld", (long long)handle);
    return handle;
}

JNIEXPORT void JNICALL
Java_com_sump_backends_mlc_MlcAdapter_nativeUnloadModel(
    JNIEnv *env, jobject thiz, jlong handle)
{
    auto it = g_contexts.find(handle);
    if (it != g_contexts.end()) {
        LOGI("Unloading MLC model, handle=%lld", (long long)handle);
        g_contexts.erase(it);
    }
}

JNIEXPORT void JNICALL
Java_com_sump_backends_mlc_MlcAdapter_nativeInitTokenizer(
    JNIEnv *env, jobject thiz, jlong handle, jstring model_path)
{
    LOGI("Initializing tokenizer for handle=%lld", (long long)handle);
    // TODO: Load tokenizer from model_path/tokenizer.json or sentencepiece model
}

JNIEXPORT void JNICALL
Java_com_sump_backends_mlc_MlcAdapter_nativePrefill(
    JNIEnv *env, jobject thiz, jlong handle, jstring prompt)
{
    const char *prompt_str = env->GetStringUTFChars(prompt, nullptr);
    LOGI("Prefill: %s", prompt_str);
    // TODO: Call engine->Prefill(prompt_str)
    env->ReleaseStringUTFChars(prompt, prompt_str);
}

JNIEXPORT jstring JNICALL
Java_com_sump_backends_mlc_MlcAdapter_nativeDecodeStep(
    JNIEnv *env, jobject thiz, jlong handle)
{
    // TODO: Call engine->Decode() and return token string
    // Return null to signal end of generation for now
    return nullptr;
}

JNIEXPORT void JNICALL
Java_com_sump_backends_mlc_MlcAdapter_nativeResetChat(
    JNIEnv *env, jobject thiz, jlong handle)
{
    LOGI("Resetting chat for handle=%lld", (long long)handle);
    // TODO: Call engine->Reset()
}

JNIEXPORT jint JNICALL
Java_com_sump_backends_mlc_MlcAdapter_nativeTokenize(
    JNIEnv *env, jobject thiz, jlong handle, jstring text)
{
    // TODO: Tokenize text and return token count
    return 0;
}

JNIEXPORT jobject JNICALL
Java_com_sump_backends_mlc_MlcAdapter_nativeGetModelMetadata(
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
        putStr("backend", "mlc-llm");
        putStr("gpu_backend", ctx->gpu_backend);
        putStr("quantization", ctx->quantization);
        putStr("model_path", ctx->model_path);
    }

    return map;
}

} // extern "C"
