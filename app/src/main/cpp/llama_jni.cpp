#include <jni.h>
#include <string>
#include <atomic>
#include <vector>

// JNI bridge scaffold for llama.cpp C API integration.
// Link against libllama.so (compiled from upstream llama.cpp via CMake)
// to enable native GGUF model execution on Android ARM64 / x86_64.

struct LlamaSessionHandle {
    std::string model_path;
    int n_ctx = 2048;
    int n_threads = 4;
    std::atomic<bool> cancelled{false};
};

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_runtime_LlamaBridge_load(
        JNIEnv *env,
        jobject /* thiz */,
        jstring path,
        jint n_ctx,
        jint n_threads) {
    const char *c_path = env->GetStringUTFChars(path, nullptr);
    auto *session = new LlamaSessionHandle();
    session->model_path = c_path ? c_path : "";
    session->n_ctx = n_ctx;
    session->n_threads = n_threads;
    if (c_path) {
        env->ReleaseStringUTFChars(path, c_path);
    }
    // Upstream wiring point:
    // llama_backend_init();
    // llama_model_load_from_file(...) + llama_init_from_model(...)
    return reinterpret_cast<jlong>(session);
}

JNIEXPORT jfloatArray JNICALL
Java_com_example_runtime_LlamaBridge_eval(
        JNIEnv *env,
        jobject /* thiz */,
        jlong handle,
        jintArray /* tokens */) {
    auto *session = reinterpret_cast<LlamaSessionHandle *>(handle);
    if (!session || session->cancelled.load()) {
        return env->NewFloatArray(0);
    }
    // Upstream wiring point: llama_decode(ctx, batch) -> logits
    return env->NewFloatArray(0);
}

JNIEXPORT void JNICALL
Java_com_example_runtime_LlamaBridge_reset(
        JNIEnv * /* env */,
        jobject /* thiz */,
        jlong handle) {
    auto *session = reinterpret_cast<LlamaSessionHandle *>(handle);
    if (session) {
        session->cancelled.store(false);
        // Upstream wiring point: llama_kv_cache_clear(ctx)
    }
}

JNIEXPORT void JNICALL
Java_com_example_runtime_LlamaBridge_cancel(
        JNIEnv * /* env */,
        jobject /* thiz */,
        jlong handle) {
    auto *session = reinterpret_cast<LlamaSessionHandle *>(handle);
    if (session) {
        session->cancelled.store(true);
    }
}

JNIEXPORT void JNICALL
Java_com_example_runtime_LlamaBridge_unload(
        JNIEnv * /* env */,
        jobject /* thiz */,
        jlong handle) {
    auto *session = reinterpret_cast<LlamaSessionHandle *>(handle);
    delete session;
}

} // extern "C"
