#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <mutex>
#include <android/log.h>

#include "llama.h"

#define LOG_TAG "llama_jni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// Real JNI bridge to llama.cpp's public C API (llama.h), fetched and built
// by CMakeLists.txt via FetchContent. Replaces the previous empty-array
// scaffold: load() now actually loads GGUF weights, evalPrompt() actually
// runs a forward pass over the prompt tokens, and generateNext() actually
// samples + decodes one token per call so the Kotlin side can stream it.

namespace {

std::once_flag g_backend_init_once;

void ensureBackendInit() {
  std::call_once(g_backend_init_once, []() {
    llama_backend_init();
    LOGI("llama_backend_init() done, llama.cpp version=%s", llama_version());
  });
}

struct LlamaSessionHandle {
  llama_model *model = nullptr;
  llama_context *ctx = nullptr;
  const llama_vocab *vocab = nullptr;
  llama_sampler *sampler = nullptr;
  int n_ctx = 2048;
  int n_threads = 4;
  std::atomic<bool> cancelled{false};
  std::mutex mu;

  ~LlamaSessionHandle() {
    if (sampler) llama_sampler_free(sampler);
    if (ctx) llama_free(ctx);
    if (model) llama_model_free(model);
  }
};

LlamaSessionHandle *handleOf(jlong h) {
  return reinterpret_cast<LlamaSessionHandle *>(h);
}

std::string jstringToUtf8(JNIEnv *env, jstring s) {
  if (!s) return "";
  const char *chars = env->GetStringUTFChars(s, nullptr);
  std::string result(chars ? chars : "");
  if (chars) env->ReleaseStringUTFChars(s, chars);
  return result;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_runtime_LlamaBridge_nativeLoad(
    JNIEnv *env, jobject /* thiz */, jstring jpath, jint n_ctx, jint n_threads) {
  ensureBackendInit();
  const std::string path = jstringToUtf8(env, jpath);

  llama_model_params mparams = llama_model_default_params();
  mparams.n_gpu_layers = 0;  // CPU-only on-device inference for this scaffold.

  llama_model *model = llama_model_load_from_file(path.c_str(), mparams);
  if (!model) {
    LOGE("llama_model_load_from_file failed for %s", path.c_str());
    return 0;
  }

  llama_context_params cparams = llama_context_default_params();
  cparams.n_ctx = static_cast<uint32_t>(n_ctx > 0 ? n_ctx : 2048);
  cparams.n_batch = cparams.n_ctx;
  cparams.n_threads = n_threads > 0 ? n_threads : 4;
  cparams.n_threads_batch = cparams.n_threads;

  llama_context *ctx = llama_init_from_model(model, cparams);
  if (!ctx) {
    LOGE("llama_init_from_model failed for %s", path.c_str());
    llama_model_free(model);
    return 0;
  }

  auto *session = new LlamaSessionHandle();
  session->model = model;
  session->ctx = ctx;
  session->vocab = llama_model_get_vocab(model);
  session->n_ctx = static_cast<int>(cparams.n_ctx);
  session->n_threads = cparams.n_threads;
  return reinterpret_cast<jlong>(session);
}

JNIEXPORT jintArray JNICALL
Java_com_example_runtime_LlamaBridge_nativeTokenize(
    JNIEnv *env, jobject /* thiz */, jlong handle, jstring jtext, jboolean addSpecial) {
  auto *session = handleOf(handle);
  if (!session || !session->vocab) return env->NewIntArray(0);

  const std::string text = jstringToUtf8(env, jtext);
  // First call with a generous upper bound (text length + special-token
  // slack); llama_tokenize returns a negative required size if it is not
  // enough, matching upstream's documented two-call pattern.
  std::vector<llama_token> tokens(text.size() + 8);
  int n = llama_tokenize(
      session->vocab, text.c_str(), static_cast<int32_t>(text.size()), tokens.data(),
      static_cast<int32_t>(tokens.size()), addSpecial, /*parse_special=*/true);
  if (n < 0) {
    tokens.resize(-n);
    n = llama_tokenize(
        session->vocab, text.c_str(), static_cast<int32_t>(text.size()), tokens.data(),
        static_cast<int32_t>(tokens.size()), addSpecial, true);
  }
  if (n < 0) n = 0;

  jintArray result = env->NewIntArray(n);
  if (n > 0) {
    std::vector<jint> asJint(tokens.begin(), tokens.begin() + n);
    env->SetIntArrayRegion(result, 0, n, asJint.data());
  }
  return result;
}

JNIEXPORT jboolean JNICALL
Java_com_example_runtime_LlamaBridge_nativeEvalPrompt(
    JNIEnv *env, jobject /* thiz */, jlong handle, jintArray jtokens, jfloat temperature,
    jint topK, jfloat topP) {
  auto *session = handleOf(handle);
  if (!session || !session->ctx) return JNI_FALSE;
  std::lock_guard<std::mutex> lock(session->mu);
  session->cancelled.store(false);

  jsize n = env->GetArrayLength(jtokens);
  std::vector<jint> buf(n);
  env->GetIntArrayRegion(jtokens, 0, n, buf.data());
  std::vector<llama_token> tokens(buf.begin(), buf.end());
  if (tokens.empty()) return JNI_FALSE;

  if (session->sampler) {
    llama_sampler_free(session->sampler);
    session->sampler = nullptr;
  }
  llama_sampler_chain_params schain = llama_sampler_chain_default_params();
  session->sampler = llama_sampler_chain_init(schain);
  if (temperature <= 0.05f) {
    llama_sampler_chain_add(session->sampler, llama_sampler_init_greedy());
  } else {
    llama_sampler_chain_add(session->sampler, llama_sampler_init_top_k(topK > 0 ? topK : 40));
    llama_sampler_chain_add(session->sampler, llama_sampler_init_top_p(topP, 1));
    llama_sampler_chain_add(session->sampler, llama_sampler_init_temp(temperature));
    llama_sampler_chain_add(session->sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
  }

  llama_batch batch = llama_batch_get_one(tokens.data(), static_cast<int32_t>(tokens.size()));
  int rc = llama_decode(session->ctx, batch);
  if (rc != 0) {
    LOGE("llama_decode(prompt) failed rc=%d", rc);
    return JNI_FALSE;
  }
  return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_example_runtime_LlamaBridge_nativeGenerateNext(
    JNIEnv * /* env */, jobject /* thiz */, jlong handle) {
  auto *session = handleOf(handle);
  if (!session || !session->ctx || !session->sampler) return -1;
  if (session->cancelled.load()) return -1;

  std::lock_guard<std::mutex> lock(session->mu);
  llama_token next = llama_sampler_sample(session->sampler, session->ctx, -1);
  llama_sampler_accept(session->sampler, next);

  if (llama_vocab_is_eog(session->vocab, next)) {
    return next;  // Caller checks nativeIsEog() and stops without decoding further.
  }

  llama_batch batch = llama_batch_get_one(&next, 1);
  int rc = llama_decode(session->ctx, batch);
  if (rc != 0) {
    LOGE("llama_decode(step) failed rc=%d", rc);
    session->cancelled.store(true);
    return -1;
  }
  return next;
}

JNIEXPORT jstring JNICALL
Java_com_example_runtime_LlamaBridge_nativeTokenToPiece(
    JNIEnv *env, jobject /* thiz */, jlong handle, jint token) {
  auto *session = handleOf(handle);
  if (!session || !session->vocab) return env->NewStringUTF("");

  char buf[256];
  int32_t n = llama_token_to_piece(session->vocab, token, buf, sizeof(buf), 0, true);
  if (n < 0) return env->NewStringUTF("");
  return env->NewStringUTF(std::string(buf, n).c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_example_runtime_LlamaBridge_nativeIsEog(
    JNIEnv * /* env */, jobject /* thiz */, jlong handle, jint token) {
  auto *session = handleOf(handle);
  if (!session || !session->vocab) return JNI_TRUE;
  return llama_vocab_is_eog(session->vocab, token) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_runtime_LlamaBridge_nativeReset(
    JNIEnv * /* env */, jobject /* thiz */, jlong handle) {
  auto *session = handleOf(handle);
  if (!session || !session->ctx) return;
  std::lock_guard<std::mutex> lock(session->mu);
  llama_memory_t mem = llama_get_memory(session->ctx);
  if (mem) llama_memory_clear(mem, /*clear_data=*/true);
  session->cancelled.store(false);
}

JNIEXPORT void JNICALL
Java_com_example_runtime_LlamaBridge_nativeCancel(
    JNIEnv * /* env */, jobject /* thiz */, jlong handle) {
  auto *session = handleOf(handle);
  if (session) session->cancelled.store(true);
}

JNIEXPORT void JNICALL
Java_com_example_runtime_LlamaBridge_nativeUnload(
    JNIEnv * /* env */, jobject /* thiz */, jlong handle) {
  auto *session = handleOf(handle);
  delete session;  // destructor frees sampler/ctx/model.
}

}  // extern "C"
