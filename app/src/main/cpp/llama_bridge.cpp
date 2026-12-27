#include <jni.h>
#include <string>
#include <mutex>
#include "llama.h"

namespace {
std::mutex g_mutex;
llama_model* g_model = nullptr;
llama_context* g_context = nullptr;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_abdullahforai_NativeLlm_isAvailable(JNIEnv*, jclass) {
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_abdullahforai_NativeLlm_loadModel(JNIEnv* env, jclass, jstring path, jint contextSize) {
    const char* rawPath = env->GetStringUTFChars(path, nullptr);
    std::string modelPath(rawPath ? rawPath : "");
    if (rawPath) env->ReleaseStringUTFChars(path, rawPath);

    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_context) { llama_free(g_context); g_context = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }

    llama_model_params modelParams = llama_model_default_params();
    g_model = llama_model_load_from_file(modelPath.c_str(), modelParams);
    if (!g_model) return env->NewStringUTF("تعذر تحميل النموذج. تحقق من الملف وتوافقه.");

    llama_context_params contextParams = llama_context_default_params();
    contextParams.n_ctx = contextSize > 0 ? static_cast<uint32_t>(contextSize) : 512;
    contextParams.n_threads = 2;
    contextParams.n_threads_batch = 2;
    g_context = llama_init_from_model(g_model, contextParams);
    if (!g_context) {
        llama_model_free(g_model);
        g_model = nullptr;
        return env->NewStringUTF("تم العثور على النموذج لكن تعذر إنشاء سياق التشغيل.");
    }
    return env->NewStringUTF("LOADED");
}

extern "C" JNIEXPORT void JNICALL
Java_com_abdullahforai_NativeLlm_release(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_context) { llama_free(g_context); g_context = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}
