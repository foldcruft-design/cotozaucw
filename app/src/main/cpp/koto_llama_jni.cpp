#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#if defined(__aarch64__) && defined(__linux__)
#include <sys/auxv.h>
#include <asm/hwcap.h>
#endif

#if KOTO_HAS_LLAMA_CPP
#include "llama.h"
#include "ggml.h"
#endif

#define LOG_TAG "KotoLlamaJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::mutex g_mutex;
std::atomic<bool> g_stop_requested{false};
std::atomic<bool> g_backend_initialized{false};

#if KOTO_HAS_LLAMA_CPP
llama_model* g_model = nullptr;
llama_context* g_ctx = nullptr;
const llama_vocab* g_vocab = nullptr;
std::string g_loaded_path;
int g_loaded_ctx = 0;
int g_loaded_threads = 0;
int g_loaded_gpu_layers = 0;
std::string g_loaded_kv_type = "f16";
uint64_t g_model_size_bytes = 0;
double g_last_load_ms = 0.0;
#endif

struct CpuFeatures {
    bool arm64 = false;
    bool neon = false;
    bool fp16 = false;
    bool dotprod = false;
    bool i8mm = false;
};

CpuFeatures detectCpuFeatures() {
    CpuFeatures f{};
#if defined(__aarch64__)
    f.arm64 = true;
    f.neon = true;
#if defined(__linux__)
    unsigned long hwcap = getauxval(AT_HWCAP);
#ifdef HWCAP_FP
    f.fp16 = (hwcap & HWCAP_FP) != 0;
#endif
#ifdef HWCAP_FPHP
    f.fp16 = (hwcap & HWCAP_FPHP) != 0;
#endif
#ifdef HWCAP_ASIMDDP
    f.dotprod = (hwcap & HWCAP_ASIMDDP) != 0;
#endif
#ifdef AT_HWCAP2
    unsigned long hwcap2 = getauxval(AT_HWCAP2);
#ifdef HWCAP2_I8MM
    f.i8mm = (hwcap2 & HWCAP2_I8MM) != 0;
#endif
#endif
#endif
#endif
    return f;
}

std::string jsonEscape(const std::string& input) {
    std::string out;
    out.reserve(input.size() + 8);
    for (unsigned char c : input) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out += static_cast<char>(c);
                }
        }
    }
    return out;
}

/**
 * Checks whether the trailing bytes of a buffer contain an incomplete UTF-8 sequence.
 * Prevents JNI NewStringUTF crashes on Cyrillic/emoji tokens split across subword pieces.
 */
size_t validUtf8PrefixLength(const std::string& buf) {
    size_t len = buf.size();
    if (len == 0) return 0;
    // Walk back up to 4 bytes looking for the leading byte of the last character.
    size_t check = len < 4 ? len : 4;
    for (size_t back = 1; back <= check; ++back) {
        unsigned char b = static_cast<unsigned char>(buf[len - back]);
        if ((b & 0x80) == 0x00) {
            return len; // ASCII byte ends a complete char
        }
        if ((b & 0xC0) == 0xC0) {
            size_t expected = 0;
            if ((b & 0xE0) == 0xC0) expected = 2;
            else if ((b & 0xF0) == 0xE0) expected = 3;
            else if ((b & 0xF8) == 0xF0) expected = 4;
            else return len - back; // invalid lead byte, stop before it
            return (back < expected) ? (len - back) : len;
        }
    }
    return len;
}

#if KOTO_HAS_LLAMA_CPP
ggml_type parseKvType(const std::string& kv) {
    if (kv == "q8_0" || kv == "Q8_0") return GGML_TYPE_Q8_0;
    if (kv == "q4_0" || kv == "Q4_0") return GGML_TYPE_Q4_0;
    return GGML_TYPE_F16;
}

void unloadLocked() {
    if (g_ctx != nullptr) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model != nullptr) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    g_vocab = nullptr;
    g_loaded_path.clear();
    g_loaded_ctx = 0;
    g_loaded_threads = 0;
    g_loaded_gpu_layers = 0;
    g_model_size_bytes = 0;
}
#endif

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_koto_companion_data_localai_LlamaBridge_nativeGetCapabilitiesJson(JNIEnv* env, jobject /*thiz*/) {
    CpuFeatures f = detectCpuFeatures();
    bool hasLlama = KOTO_HAS_LLAMA_CPP != 0;
    bool hasVulkan = KOTO_HAS_VULKAN != 0;
    bool gpuOffload = false;
#if KOTO_HAS_LLAMA_CPP
    if (!g_backend_initialized.exchange(true)) {
        llama_backend_init();
    }
    gpuOffload = llama_supports_gpu_offload();
#endif
    std::ostringstream oss;
    oss << "{"
        << "\"hasLlamaCpp\":" << (hasLlama ? "true" : "false") << ","
        << "\"vulkanCompiled\":" << (hasVulkan ? "true" : "false") << ","
        << "\"gpuOffloadSupported\":" << (gpuOffload ? "true" : "false") << ","
        << "\"npuSupported\":false,"
        << "\"arm64\":" << (f.arm64 ? "true" : "false") << ","
        << "\"neon\":" << (f.neon ? "true" : "false") << ","
        << "\"fp16\":" << (f.fp16 ? "true" : "false") << ","
        << "\"dotprod\":" << (f.dotprod ? "true" : "false") << ","
        << "\"i8mm\":" << (f.i8mm ? "true" : "false") << ","
        << "\"llamaTag\":\"b4900\""
        << "}";
    return env->NewStringUTF(oss.str().c_str());
}

JNIEXPORT jstring JNICALL
Java_com_koto_companion_data_localai_LlamaBridge_nativeLoadModel(
        JNIEnv* env,
        jobject /*thiz*/,
        jstring jPath,
        jint nCtx,
        jint nBatch,
        jint nThreads,
        jint nGpuLayers,
        jstring jKvCacheType,
        jboolean useMmap,
        jboolean useMlock) {
#if !KOTO_HAS_LLAMA_CPP
    return env->NewStringUTF("{\"ok\":false,\"error\":\"llama.cpp не скомпилирован в этом APK. Выполните сборку через GitHub Actions (build.yml) или клонируйте ggml-org/llama.cpp b4900 в app/src/main/cpp/llama.cpp.\"}");
#else
    if (jPath == nullptr) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"Путь к GGUF-файлу не задан\"}");
    }
    const char* pathChars = env->GetStringUTFChars(jPath, nullptr);
    std::string path(pathChars ? pathChars : "");
    env->ReleaseStringUTFChars(jPath, pathChars);

    std::string kvType = "f16";
    if (jKvCacheType != nullptr) {
        const char* kvChars = env->GetStringUTFChars(jKvCacheType, nullptr);
        if (kvChars) kvType = kvChars;
        env->ReleaseStringUTFChars(jKvCacheType, kvChars);
    }

    std::lock_guard<std::mutex> lock(g_mutex);
    g_stop_requested.store(false);

    if (!g_backend_initialized.exchange(true)) {
        llama_backend_init();
    }

    unloadLocked();

    auto t0 = std::chrono::steady_clock::now();
    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = (KOTO_HAS_VULKAN && llama_supports_gpu_offload()) ? nGpuLayers : 0;
    mparams.use_mmap = useMmap == JNI_TRUE;
    mparams.use_mlock = useMlock == JNI_TRUE;

    llama_model* model = llama_model_load_from_file(path.c_str(), mparams);
    if (model == nullptr) {
        LOGE("Failed to load GGUF model: %s", path.c_str());
        return env->NewStringUTF("{\"ok\":false,\"error\":\"Не удалось загрузить GGUF-модель (проверьте формат, размер и доступную RAM)\"}");
    }

    int safeCtx = nCtx < 512 ? 512 : (nCtx > 32768 ? 32768 : nCtx);
    int safeBatch = nBatch < 64 ? 64 : (nBatch > 1024 ? 1024 : nBatch);
    if (safeBatch > safeCtx) safeBatch = safeCtx;
    int safeThreads = nThreads < 1 ? 1 : (nThreads > 8 ? 8 : nThreads);

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(safeCtx);
    cparams.n_batch = static_cast<uint32_t>(safeBatch);
    cparams.n_ubatch = static_cast<uint32_t>(safeBatch / 2 < 64 ? 64 : safeBatch / 2);
    cparams.n_threads = safeThreads;
    cparams.n_threads_batch = safeThreads;
    ggml_type ggmlKv = parseKvType(kvType);
    cparams.type_k = ggmlKv;
    cparams.type_v = ggmlKv;

    llama_context* ctx = llama_init_from_model(model, cparams);
    if (ctx == nullptr) {
        llama_model_free(model);
        LOGE("Failed to allocate llama_context for ctx=%d", safeCtx);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"Недостаточно памяти для контекстного окна — уменьшите n_ctx или выберите Q4_K_M модель меньшего размера\"}");
    }

    auto t1 = std::chrono::steady_clock::now();
    g_last_load_ms = std::chrono::duration<double, std::milli>(t1 - t0).count();
    g_model = model;
    g_ctx = ctx;
    g_vocab = llama_model_get_vocab(model);
    g_loaded_path = path;
    g_loaded_ctx = safeCtx;
    g_loaded_threads = safeThreads;
    g_loaded_gpu_layers = mparams.n_gpu_layers;
    g_loaded_kv_type = kvType;
    g_model_size_bytes = llama_model_size(model);

    LOGI("Loaded GGUF %s in %.1f ms (ctx=%d threads=%d gpuLayers=%d kv=%s)",
         path.c_str(), g_last_load_ms, safeCtx, safeThreads, g_loaded_gpu_layers, kvType.c_str());

    std::ostringstream oss;
    oss << "{"
        << "\"ok\":true,"
        << "\"loadMs\":" << static_cast<int64_t>(g_last_load_ms) << ","
        << "\"modelSizeBytes\":" << g_model_size_bytes << ","
        << "\"nCtx\":" << g_loaded_ctx << ","
        << "\"nThreads\":" << g_loaded_threads << ","
        << "\"gpuLayers\":" << g_loaded_gpu_layers << ","
        << "\"kvType\":\"" << jsonEscape(g_loaded_kv_type) << "\""
        << "}";
    return env->NewStringUTF(oss.str().c_str());
#endif
}

JNIEXPORT void JNICALL
Java_com_koto_companion_data_localai_LlamaBridge_nativeUnloadModel(JNIEnv* /*env*/, jobject /*thiz*/) {
    g_stop_requested.store(true);
#if KOTO_HAS_LLAMA_CPP
    std::lock_guard<std::mutex> lock(g_mutex);
    unloadLocked();
#endif
}

JNIEXPORT void JNICALL
Java_com_koto_companion_data_localai_LlamaBridge_nativeStop(JNIEnv* /*env*/, jobject /*thiz*/) {
    g_stop_requested.store(true);
}

JNIEXPORT void JNICALL
Java_com_koto_companion_data_localai_LlamaBridge_nativeClearKvCache(JNIEnv* /*env*/, jobject /*thiz*/) {
#if KOTO_HAS_LLAMA_CPP
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_ctx != nullptr) {
        llama_kv_cache_clear(g_ctx);
    }
#endif
}

JNIEXPORT jboolean JNICALL
Java_com_koto_companion_data_localai_LlamaBridge_nativeIsModelLoaded(JNIEnv* /*env*/, jobject /*thiz*/) {
#if KOTO_HAS_LLAMA_CPP
    std::lock_guard<std::mutex> lock(g_mutex);
    return (g_model != nullptr && g_ctx != nullptr) ? JNI_TRUE : JNI_FALSE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jstring JNICALL
Java_com_koto_companion_data_localai_LlamaBridge_nativeGenerateStream(
        JNIEnv* env,
        jobject /*thiz*/,
        jstring jPrompt,
        jint maxTokens,
        jfloat temperature,
        jfloat topP,
        jint topK,
        jfloat minP,
        jint seed,
        jobject callback) {
#if !KOTO_HAS_LLAMA_CPP
    return env->NewStringUTF("{\"ok\":false,\"error\":\"llama.cpp не скомпилирован в этом APK\"}");
#else
    if (jPrompt == nullptr || callback == nullptr) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"Пустой запрос или callback\"}");
    }
    const char* pChars = env->GetStringUTFChars(jPrompt, nullptr);
    std::string prompt(pChars ? pChars : "");
    env->ReleaseStringUTFChars(jPrompt, pChars);

    jclass cbClass = env->GetObjectClass(callback);
    jmethodID onTokenMethod = env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;)V");
    if (onTokenMethod == nullptr) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"JNI callback onToken не найден\"}");
    }

    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model == nullptr || g_ctx == nullptr || g_vocab == nullptr) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"Модель не загружена в RAM\"}");
    }

    g_stop_requested.store(false);
    llama_kv_cache_clear(g_ctx);

    const int nCtx = static_cast<int>(llama_n_ctx(g_ctx));
    const int nBatch = static_cast<int>(llama_n_batch(g_ctx));

    // Tokenize prompt
    int maxPromptTokens = static_cast<int>(prompt.size()) + 16;
    std::vector<llama_token> promptTokens(maxPromptTokens);
    int nPrompt = llama_tokenize(
            g_vocab,
            prompt.c_str(),
            static_cast<int32_t>(prompt.size()),
            promptTokens.data(),
            maxPromptTokens,
            true,
            true);
    if (nPrompt < 0) {
        promptTokens.resize(-nPrompt);
        nPrompt = llama_tokenize(
                g_vocab,
                prompt.c_str(),
                static_cast<int32_t>(prompt.size()),
                promptTokens.data(),
                static_cast<int32_t>(promptTokens.size()),
                true,
                true);
    }
    if (nPrompt <= 0) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"Не удалось токенизировать запрос\"}");
    }
    promptTokens.resize(nPrompt);

    // Reserve headroom for completion inside context window
    int allowedPrompt = nCtx - 64;
    if (nPrompt > allowedPrompt) {
        promptTokens.erase(promptTokens.begin(), promptTokens.begin() + (nPrompt - allowedPrompt));
        nPrompt = allowedPrompt;
    }

    auto tPrefillStart = std::chrono::steady_clock::now();
    llama_batch batch = llama_batch_init(nBatch, 0, 1);

    // Prefill prompt in chunks of nBatch
    for (int pos = 0; pos < nPrompt; pos += nBatch) {
        if (g_stop_requested.load()) {
            llama_batch_free(batch);
            return env->NewStringUTF("{\"ok\":true,\"stopped\":true,\"generatedTokens\":0}");
        }
        int chunk = (pos + nBatch <= nPrompt) ? nBatch : (nPrompt - pos);
        batch.n_tokens = chunk;
        for (int i = 0; i < chunk; ++i) {
            batch.token[i] = promptTokens[pos + i];
            batch.pos[i] = pos + i;
            batch.n_seq_id[i] = 1;
            batch.seq_id[i][0] = 0;
            batch.logits[i] = (pos + i == nPrompt - 1) ? 1 : 0;
        }
        if (llama_decode(g_ctx, batch) != 0) {
            llama_batch_free(batch);
            return env->NewStringUTF("{\"ok\":false,\"error\":\"Сбой prefill в llama_decode\"}");
        }
    }
    auto tPrefillEnd = std::chrono::steady_clock::now();

    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    llama_sampler* smpl = llama_sampler_chain_init(sparams);
    if (temperature <= 0.01f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(topK > 0 ? topK : 40));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(topP, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_min_p(minP, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(static_cast<uint32_t>(seed)));
    }

    int generated = 0;
    int curPos = nPrompt;
    int limit = maxTokens > 0 ? maxTokens : 512;
    if (curPos + limit > nCtx) limit = nCtx - curPos;

    std::string pendingUtf8;
    char pieceBuf[256];
    auto tGenStart = std::chrono::steady_clock::now();

    while (generated < limit && !g_stop_requested.load()) {
        llama_token token = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(g_vocab, token)) {
            break;
        }

        int nBytes = llama_token_to_piece(g_vocab, token, pieceBuf, sizeof(pieceBuf), 0, true);
        if (nBytes > 0) {
            pendingUtf8.append(pieceBuf, static_cast<size_t>(nBytes));
            size_t emitLen = validUtf8PrefixLength(pendingUtf8);
            if (emitLen > 0) {
                std::string chunkStr = pendingUtf8.substr(0, emitLen);
                pendingUtf8.erase(0, emitLen);
                jstring jPiece = env->NewStringUTF(chunkStr.c_str());
                env->CallVoidMethod(callback, onTokenMethod, jPiece);
                env->DeleteLocalRef(jPiece);
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                    break;
                }
            }
        }

        batch.n_tokens = 1;
        batch.token[0] = token;
        batch.pos[0] = curPos;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = 1;
        if (llama_decode(g_ctx, batch) != 0) {
            break;
        }
        curPos++;
        generated++;
    }

    if (!pendingUtf8.empty()) {
        size_t emitLen = validUtf8PrefixLength(pendingUtf8);
        if (emitLen > 0) {
            std::string chunkStr = pendingUtf8.substr(0, emitLen);
            jstring jPiece = env->NewStringUTF(chunkStr.c_str());
            env->CallVoidMethod(callback, onTokenMethod, jPiece);
            env->DeleteLocalRef(jPiece);
        }
    }

    auto tGenEnd = std::chrono::steady_clock::now();
    llama_sampler_free(smpl);
    llama_batch_free(batch);

    double prefillSec = std::chrono::duration<double>(tPrefillEnd - tPrefillStart).count();
    double genSec = std::chrono::duration<double>(tGenEnd - tGenStart).count();
    double prefillTps = prefillSec > 0.001 ? nPrompt / prefillSec : 0.0;
    double decodeTps = genSec > 0.001 ? generated / genSec : 0.0;

    std::ostringstream oss;
    oss << "{"
        << "\"ok\":true,"
        << "\"stopped\":" << (g_stop_requested.load() ? "true" : "false") << ","
        << "\"promptTokens\":" << nPrompt << ","
        << "\"generatedTokens\":" << generated << ","
        << "\"prefillTokPerSec\":" << prefillTps << ","
        << "\"decodeTokPerSec\":" << decodeTps
        << "}";
    return env->NewStringUTF(oss.str().c_str());
#endif
}

JNIEXPORT jstring JNICALL
Java_com_koto_companion_data_localai_LlamaBridge_nativeRunBenchmark(
        JNIEnv* env,
        jobject /*thiz*/,
        jint promptTokensTarget,
        jint genTokensTarget) {
#if !KOTO_HAS_LLAMA_CPP
    return env->NewStringUTF("{\"ok\":false,\"error\":\"llama.cpp не скомпилирован\"}");
#else
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model == nullptr || g_ctx == nullptr || g_vocab == nullptr) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"Сначала загрузите локальную модель GGUF\"}");
    }

    g_stop_requested.store(false);
    llama_kv_cache_clear(g_ctx);

    int nCtx = static_cast<int>(llama_n_ctx(g_ctx));
    int nBatch = static_cast<int>(llama_n_batch(g_ctx));
    int ppTarget = promptTokensTarget < 16 ? 16 : (promptTokensTarget > nCtx / 2 ? nCtx / 2 : promptTokensTarget);
    int tgTarget = genTokensTarget < 8 ? 8 : (genTokensTarget > 256 ? 256 : genTokensTarget);

    std::string seedText = "Привет, Koto! Выполни короткий тест скорости инференса на ARM64. ";
    std::string prompt;
    while (static_cast<int>(prompt.size()) < ppTarget * 4) {
        prompt += seedText;
    }
    std::vector<llama_token> tokens(prompt.size() + 16);
    int nPrompt = llama_tokenize(g_vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                                 tokens.data(), static_cast<int32_t>(tokens.size()), true, false);
    if (nPrompt <= 0) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"Ошибка токенизации benchmark\"}");
    }
    if (nPrompt > ppTarget) nPrompt = ppTarget;
    tokens.resize(nPrompt);

    llama_batch batch = llama_batch_init(nBatch, 0, 1);
    auto t0 = std::chrono::steady_clock::now();
    for (int pos = 0; pos < nPrompt; pos += nBatch) {
        int chunk = (pos + nBatch <= nPrompt) ? nBatch : (nPrompt - pos);
        batch.n_tokens = chunk;
        for (int i = 0; i < chunk; ++i) {
            batch.token[i] = tokens[pos + i];
            batch.pos[i] = pos + i;
            batch.n_seq_id[i] = 1;
            batch.seq_id[i][0] = 0;
            batch.logits[i] = (pos + i == nPrompt - 1) ? 1 : 0;
        }
        if (llama_decode(g_ctx, batch) != 0) {
            llama_batch_free(batch);
            return env->NewStringUTF("{\"ok\":false,\"error\":\"Ошибка prefill benchmark\"}");
        }
    }
    auto t1 = std::chrono::steady_clock::now();

    llama_sampler* smpl = llama_sampler_init_greedy();
    int genCount = 0;
    int curPos = nPrompt;
    for (int i = 0; i < tgTarget && curPos < nCtx && !g_stop_requested.load(); ++i) {
        llama_token tok = llama_sampler_sample(smpl, g_ctx, -1);
        batch.n_tokens = 1;
        batch.token[0] = tok;
        batch.pos[0] = curPos++;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = 1;
        if (llama_decode(g_ctx, batch) != 0) break;
        genCount++;
    }
    auto t2 = std::chrono::steady_clock::now();
    llama_sampler_free(smpl);
    llama_batch_free(batch);
    llama_kv_cache_clear(g_ctx);

    double ppSec = std::chrono::duration<double>(t1 - t0).count();
    double tgSec = std::chrono::duration<double>(t2 - t1).count();
    double ppTps = ppSec > 0.001 ? nPrompt / ppSec : 0.0;
    double tgTps = tgSec > 0.001 ? genCount / tgSec : 0.0;

    std::ostringstream oss;
    oss << "{"
        << "\"ok\":true,"
        << "\"promptTokens\":" << nPrompt << ","
        << "\"genTokens\":" << genCount << ","
        << "\"prefillTokPerSec\":" << ppTps << ","
        << "\"decodeTokPerSec\":" << tgTps << ","
        << "\"loadMs\":" << static_cast<int64_t>(g_last_load_ms) << ","
        << "\"modelSizeBytes\":" << g_model_size_bytes << ","
        << "\"gpuLayers\":" << g_loaded_gpu_layers
        << "}";
    return env->NewStringUTF(oss.str().c_str());
#endif
}

} // extern "C"
