#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <mutex>
#include <string>
#include <vector>
#include "llama.h"

namespace {
std::mutex g_mutex;
std::once_flag g_backend_once;
llama_model* g_model = nullptr;
llama_context* g_context = nullptr;
uint32_t g_context_size = 0;

void releaseLocked() {
    if (g_context) {
        llama_free(g_context);
        g_context = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    g_context_size = 0;
}

std::string fromJava(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_abdullahforai_NativeLlm_isAvailable(JNIEnv*, jobject) {
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_abdullahforai_NativeLlm_loadModel(JNIEnv* env, jobject, jstring path, jint contextSize) {
    const std::string modelPath = fromJava(env, path);
    if (modelPath.empty()) return env->NewStringUTF("مسار النموذج فارغ.");

    std::lock_guard<std::mutex> lock(g_mutex);
    std::call_once(g_backend_once, [] { llama_backend_init(); });
    releaseLocked();

    llama_model_params modelParams = llama_model_default_params();
    modelParams.n_gpu_layers = 0;
    g_model = llama_model_load_from_file(modelPath.c_str(), modelParams);
    if (!g_model) {
        return env->NewStringUTF("تعذر تحميل ملف GGUF. تأكد من سلامة الملف وتوافقه.");
    }

    llama_context_params contextParams = llama_context_default_params();
    const int safeContext = std::max(512, std::min(2048, static_cast<int>(contextSize)));
    contextParams.n_ctx = static_cast<uint32_t>(safeContext);
    contextParams.n_batch = static_cast<uint32_t>(safeContext);
    contextParams.n_ubatch = static_cast<uint32_t>(std::min(128, safeContext));
    contextParams.n_threads = 2;
    contextParams.n_threads_batch = 2;
    g_context = llama_init_from_model(g_model, contextParams);

    if (!g_context) {
        releaseLocked();
        return env->NewStringUTF("تم فتح النموذج لكن تعذر إنشاء مساحة التشغيل. قد تكون الذاكرة غير كافية.");
    }
    g_context_size = static_cast<uint32_t>(safeContext);
    return env->NewStringUTF("LOADED");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_abdullahforai_NativeLlm_generate(JNIEnv* env, jobject, jstring promptValue, jint maxTokensValue) {
    const std::string prompt = fromJava(env, promptValue);
    if (prompt.empty()) return env->NewStringUTF("اكتب رسالة أولًا.");

    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_context) {
        return env->NewStringUTF("حمّل نموذج GGUF أولًا من مدير النماذج.");
    }

    llama_memory_clear(llama_get_memory(g_context), true);
    const llama_vocab* vocab = llama_model_get_vocab(g_model);
    const int32_t promptSize = static_cast<int32_t>(std::min<size_t>(prompt.size(), 12000));
    const int32_t required = llama_tokenize(vocab, prompt.c_str(), promptSize, nullptr, 0, true, true);
    if (required >= 0) {
        return env->NewStringUTF("تعذر تقسيم نص الرسالة إلى وحدات النموذج.");
    }

    std::vector<llama_token> tokens(static_cast<size_t>(-required));
    const int32_t tokenCount = llama_tokenize(
        vocab, prompt.c_str(), promptSize, tokens.data(),
        static_cast<int32_t>(tokens.size()), true, true
    );
    if (tokenCount <= 0) {
        return env->NewStringUTF("نص المحادثة طويل جدًا أو غير صالح لهذا النموذج.");
    }

    const int maxTokens = std::max(1, std::min(256, static_cast<int>(maxTokensValue)));
    const int promptCapacity = std::max(1, static_cast<int>(g_context_size) - maxTokens - 8);
    if (tokenCount > promptCapacity) {
        tokens.erase(tokens.begin(), tokens.begin() + (tokenCount - promptCapacity));
    }

    llama_batch batch = llama_batch_get_one(tokens.data(), static_cast<int32_t>(tokens.size()));
    if (llama_decode(g_context, batch) != 0) {
        return env->NewStringUTF("تعذر معالجة نص المحادثة. جرّب تقليل طول المحادثة.");
    }

    llama_sampler* sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!sampler) return env->NewStringUTF("تعذر تهيئة مولّد النص.");
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.90f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.70f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    std::string output;
    for (int i = 0; i < maxTokens; ++i) {
        llama_token token = llama_sampler_sample(sampler, g_context, -1);
        if (llama_vocab_is_eog(vocab, token)) break;

        std::vector<char> piece(256);
        int32_t pieceSize = llama_token_to_piece(vocab, token, piece.data(),
                                                  static_cast<int32_t>(piece.size()), 0, true);
        if (pieceSize < 0) {
            piece.resize(static_cast<size_t>(-pieceSize));
            pieceSize = llama_token_to_piece(vocab, token, piece.data(),
                                              static_cast<int32_t>(piece.size()), 0, true);
        }
        if (pieceSize > 0) output.append(piece.data(), static_cast<size_t>(pieceSize));

        llama_batch next = llama_batch_get_one(&token, 1);
        if (llama_decode(g_context, next) != 0) break;
    }

    llama_sampler_free(sampler);
    if (output.empty()) output = "لم يُنتج النموذج نصًا. تحقق من توافق ملف GGUF مع قالب المحادثة.";
    return env->NewStringUTF(output.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_abdullahforai_NativeLlm_release(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    releaseLocked();
}
