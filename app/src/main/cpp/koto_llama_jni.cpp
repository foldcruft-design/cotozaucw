#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <cctype>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <deque>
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

#ifndef KOTO_LLAMA_TAG
#define KOTO_LLAMA_TAG "b5401"
#endif

#ifndef KOTO_LLAMA_HAS_MEMORY_CLEAR
#define KOTO_LLAMA_HAS_MEMORY_CLEAR 0
#endif

#ifndef KOTO_LLAMA_HAS_KV_SELF_CLEAR
#define KOTO_LLAMA_HAS_KV_SELF_CLEAR 0
#endif

#ifndef KOTO_LLAMA_HAS_MODEL_CHAT_TEMPLATE
#define KOTO_LLAMA_HAS_MODEL_CHAT_TEMPLATE 0
#endif

#ifndef KOTO_LLAMA_HAS_META_VAL_STR
#define KOTO_LLAMA_HAS_META_VAL_STR 0
#endif

#ifndef KOTO_LLAMA_HAS_PENALTIES
#define KOTO_LLAMA_HAS_PENALTIES 0
#endif

#define LOG_TAG "KotoLlamaJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::mutex g_mutex;
std::mutex g_log_mutex;
std::deque<std::string> g_log_ring;
constexpr size_t kMaxLogLines = 32;

std::atomic<bool> g_stop_requested{false};
std::atomic<bool> g_is_busy{false};
std::atomic<bool> g_backend_initialized{false};

void clearCapturedLogs() {
    std::lock_guard<std::mutex> lk(g_log_mutex);
    g_log_ring.clear();
}

std::string getCapturedLogsJoined(size_t maxChars = 480) {
    std::lock_guard<std::mutex> lk(g_log_mutex);
    std::string combined;
    for (const auto& line : g_log_ring) {
        if (!combined.empty()) combined += " | ";
        combined += line;
    }
    if (combined.size() > maxChars) {
        combined = combined.substr(combined.size() - maxChars);
    }
    return combined;
}

#if KOTO_HAS_LLAMA_CPP
llama_model* g_model = nullptr;
llama_context* g_ctx = nullptr;
const llama_vocab* g_vocab = nullptr;
std::string g_loaded_path;
std::string g_loaded_arch;
std::string g_loaded_template;
int g_loaded_ctx = 0;
int g_loaded_threads = 0;
int g_loaded_gpu_layers = 0;
std::string g_loaded_kv_type = "f16";
uint64_t g_model_size_bytes = 0;
double g_last_load_ms = 0.0;

void kotoLlamaLogCallback(enum ggml_log_level level, const char* text, void* /*user_data*/) {
    if (text == nullptr) return;
    std::string msg(text);
    while (!msg.empty() && (msg.back() == '\n' || msg.back() == '\r' || msg.back() == ' ')) {
        msg.pop_back();
    }
    if (msg.empty()) return;

    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) {
        {
            std::lock_guard<std::mutex> lk(g_log_mutex);
            if (g_log_ring.size() >= kMaxLogLines) g_log_ring.pop_front();
            g_log_ring.push_back(msg);
        }
        if (level == GGML_LOG_LEVEL_ERROR) {
            LOGE("%s", msg.c_str());
        } else {
            LOGW("%s", msg.c_str());
        }
    }
}

void clearKvMemory(llama_context* ctx) {
    if (ctx == nullptr) return;
#if KOTO_LLAMA_HAS_MEMORY_CLEAR
    llama_memory_clear(llama_get_memory(ctx), true);
#elif KOTO_LLAMA_HAS_KV_SELF_CLEAR
    llama_kv_self_clear(ctx);
#else
    llama_kv_cache_clear(ctx);
#endif
}

std::string toLowerCopy(const std::string& s) {
    std::string out = s;
    std::transform(out.begin(), out.end(), out.begin(), [](unsigned char c) {
        return static_cast<char>(std::tolower(c));
    });
    return out;
}

struct ClassifiedError {
    std::string code;
    std::string message;
};

ClassifiedError classifyLlamaError(const std::string& rawLog, bool ctxStage) {
    std::string l = toLowerCopy(rawLog);
    if (l.find("unknown model architecture") != std::string::npos ||
        l.find("unsupported architecture") != std::string::npos ||
        l.find("not supported") != std::string::npos) {
        return {
            "ARCH_UNSUPPORTED",
            "Архитектура модели не поддерживается данной сборкой llama.cpp (" KOTO_LLAMA_TAG ")."
        };
    }
    if (l.find("out of memory") != std::string::npos ||
        l.find("failed to allocate") != std::string::npos ||
        l.find("bad_alloc") != std::string::npos ||
        l.find("cannot allocate") != std::string::npos) {
        return {
            ctxStage ? "CONTEXT_ALLOC" : "OOM_RAM",
            ctxStage
                ? "Недостаточно оперативной памяти для KV-кэша. Уменьшите n_ctx или выберите более лёгкую квантизацию."
                : "Недостаточно свободной RAM для загрузки весов модели."
        };
    }
    if (l.find("failed to open") != std::string::npos ||
        l.find("no such file") != std::string::npos ||
        l.find("permission denied") != std::string::npos) {
        return {
            "FILE_UNREADABLE",
            "Файл GGUF недоступен для чтения. Проверьте путь и разрешения."
        };
    }
    if (l.find("invalid magic") != std::string::npos ||
        l.find("corrupt") != std::string::npos ||
        l.find("truncated") != std::string::npos ||
        l.find("tensor") != std::string::npos ||
        l.find("gguf_init_from_file") != std::string::npos) {
        return {
            "CORRUPT_GGUF",
            "Файл GGUF повреждён или скачан не полностью. Перекачайте или проверьте SHA-256."
        };
    }
    if (ctxStage) {
        return {
            "CONTEXT_ALLOC",
            "Не удалось инициализировать контекст модели (попробуйте уменьшить n_ctx и отключить GPU)."
        };
    }
    return {
        "UNKNOWN",
        "Не удалось загрузить GGUF-модель (проверьте архитектуру, целостность файла и свободную RAM)."
    };
}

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
    g_loaded_arch.clear();
    g_loaded_template.clear();
    g_loaded_ctx = 0;
    g_loaded_threads = 0;
    g_loaded_gpu_layers = 0;
    g_loaded_kv_type = "f16";
    g_model_size_bytes = 0;
}

std::string readModelMetaString(const llama_model* model, const char* key) {
#if KOTO_LLAMA_HAS_META_VAL_STR
    if (model == nullptr || key == nullptr) return "";
    char buf[256];
    int32_t n = llama_model_meta_val_str(model, key, buf, sizeof(buf));
    if (n > 0) {
        return std::string(buf, static_cast<size_t>(std::min<int32_t>(n, static_cast<int32_t>(sizeof(buf) - 1))));
    }
#else
    (void)model;
    (void)key;
#endif
    return "";
}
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
    size_t check = len < 4 ? len : 4;
    for (size_t back = 1; back <= check; ++back) {
        unsigned char b = static_cast<unsigned char>(buf[len - back]);
        if ((b & 0x80) == 0x00) {
            return len;
        }
        if ((b & 0xC0) == 0xC0) {
            size_t expected = 0;
            if ((b & 0xE0) == 0xC0) expected = 2;
            else if ((b & 0xF0) == 0xE0) expected = 3;
            else if ((b & 0xF8) == 0xF0) expected = 4;
            else return len - back;
            return (back < expected) ? (len - back) : len;
        }
    }
    return len;
}

struct BusyGuard {
    std::atomic<bool>& flag;
    bool acquired = false;
    explicit BusyGuard(std::atomic<bool>& f) : flag(f) {
        bool expected = false;
        acquired = flag.compare_exchange_strong(expected, true);
    }
    ~BusyGuard() {
        if (acquired) flag.store(false);
    }
};

std::string buildErrorJson(const std::string& code, const std::string& message, const std::string& rawLog = "") {
    std::ostringstream oss;
    oss << "{\"ok\":false,"
        << "\"errorCode\":\"" << jsonEscape(code) << "\","
        << "\"error\":\"" << jsonEscape(message) << "\"";
    if (!rawLog.empty()) {
        oss << ",\"nativeLog\":\"" << jsonEscape(rawLog) << "\"";
    }
    oss << "}";
    return oss.str();
}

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
        llama_log_set(kotoLlamaLogCallback, nullptr);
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
        << "\"llamaTag\":\"" << KOTO_LLAMA_TAG << "\""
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
    return env->NewStringUTF(buildErrorJson(
        "NO_LLAMA_CPP",
        "llama.cpp не скомпилирован в этом APK. Выполните сборку через GitHub Actions (build.yml) с тегом " KOTO_LLAMA_TAG "."
    ).c_str());
#else
    if (jPath == nullptr) {
        return env->NewStringUTF(buildErrorJson("FILE_UNREADABLE", "Путь к GGUF-файлу не задан.").c_str());
    }
    BusyGuard busy(g_is_busy);
    if (!busy.acquired) {
        return env->NewStringUTF(buildErrorJson("BUSY", "Движок занят другой операцией загрузки или генерации.").c_str());
    }

    const char* pathChars = env->GetStringUTFChars(jPath, nullptr);
    std::string path(pathChars ? pathChars : "");
    env->ReleaseStringUTFChars(jPath, pathChars);

    std::string kvType = "f16";
    if (jKvCacheType != nullptr) {
        const char* kvChars = env->GetStringUTFChars(jKvCacheType, nullptr);
        if (kvChars && kvChars[0] != '\0') kvType = kvChars;
        env->ReleaseStringUTFChars(jKvCacheType, kvChars);
    }

    // Verify readability before passing to llama.cpp
    FILE* probe = std::fopen(path.c_str(), "rb");
    if (probe == nullptr) {
        return env->NewStringUTF(buildErrorJson("FILE_UNREADABLE", "Файл модели не найден или недоступен для чтения.").c_str());
    }
    char magic[4] = {0, 0, 0, 0};
    size_t readMagic = std::fread(magic, 1, 4, probe);
    std::fclose(probe);
    if (readMagic != 4 || magic[0] != 'G' || magic[1] != 'G' || magic[2] != 'U' || magic[3] != 'F') {
        return env->NewStringUTF(buildErrorJson("CORRUPT_GGUF", "Файл не содержит корректный заголовок GGUF.").c_str());
    }

    std::lock_guard<std::mutex> lock(g_mutex);
    g_stop_requested.store(false);
    clearCapturedLogs();

    if (!g_backend_initialized.exchange(true)) {
        llama_log_set(kotoLlamaLogCallback, nullptr);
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
        std::string logs = getCapturedLogsJoined();
        auto err = classifyLlamaError(logs, false);
        LOGE("Failed to load GGUF model [%s]: %s | logs=%s", err.code.c_str(), path.c_str(), logs.c_str());
        return env->NewStringUTF(buildErrorJson(err.code, err.message, logs).c_str());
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
        std::string logs = getCapturedLogsJoined();
        llama_model_free(model);
        auto err = classifyLlamaError(logs, true);
        LOGE("Failed to allocate llama_context [%s] ctx=%d logs=%s", err.code.c_str(), safeCtx, logs.c_str());
        return env->NewStringUTF(buildErrorJson(err.code, err.message, logs).c_str());
    }

    auto t1 = std::chrono::steady_clock::now();
    g_last_load_ms = std::chrono::duration<double, std::milli>(t1 - t0).count();
    g_model = model;
    g_ctx = ctx;
    g_vocab = llama_model_get_vocab(model);
    g_loaded_path = path;
    g_loaded_arch = readModelMetaString(model, "general.architecture");
    g_loaded_ctx = safeCtx;
    g_loaded_threads = safeThreads;
    g_loaded_gpu_layers = mparams.n_gpu_layers;
    g_loaded_kv_type = kvType;
    g_model_size_bytes = llama_model_size(model);

#if KOTO_LLAMA_HAS_MODEL_CHAT_TEMPLATE
    const char* tmpl = llama_model_chat_template(model, nullptr);
    g_loaded_template = (tmpl != nullptr) ? tmpl : "";
#else
    g_loaded_template.clear();
#endif

    LOGI("Loaded GGUF %s arch=%s in %.1f ms (ctx=%d threads=%d gpuLayers=%d kv=%s hasTemplate=%d)",
         path.c_str(), g_loaded_arch.c_str(), g_last_load_ms, safeCtx, safeThreads,
         g_loaded_gpu_layers, kvType.c_str(), g_loaded_template.empty() ? 0 : 1);

    std::ostringstream oss;
    oss << "{"
        << "\"ok\":true,"
        << "\"loadMs\":" << static_cast<int64_t>(g_last_load_ms) << ","
        << "\"modelSizeBytes\":" << g_model_size_bytes << ","
        << "\"nCtx\":" << g_loaded_ctx << ","
        << "\"nThreads\":" << g_loaded_threads << ","
        << "\"gpuLayers\":" << g_loaded_gpu_layers << ","
        << "\"kvType\":\"" << jsonEscape(g_loaded_kv_type) << "\","
        << "\"archName\":\"" << jsonEscape(g_loaded_arch) << "\","
        << "\"hasChatTemplate\":" << (g_loaded_template.empty() ? "false" : "true")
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
    if (g_is_busy.load()) return;
    std::lock_guard<std::mutex> lock(g_mutex);
    clearKvMemory(g_ctx);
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
Java_com_koto_companion_data_localai_LlamaBridge_nativeFormatChatTemplate(
        JNIEnv* env,
        jobject /*thiz*/,
        jobjectArray jRoles,
        jobjectArray jContents,
        jboolean addAssistant) {
#if !KOTO_HAS_LLAMA_CPP
    (void)jRoles; (void)jContents; (void)addAssistant;
    return nullptr;
#else
    if (jRoles == nullptr || jContents == nullptr) return nullptr;
    jsize n = env->GetArrayLength(jRoles);
    if (n <= 0 || env->GetArrayLength(jContents) != n) return nullptr;

    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model == nullptr || g_loaded_template.empty()) return nullptr;

    std::vector<std::string> rolesOwned(static_cast<size_t>(n));
    std::vector<std::string> contentsOwned(static_cast<size_t>(n));
    std::vector<llama_chat_message> msgs(static_cast<size_t>(n));

    for (jsize i = 0; i < n; ++i) {
        auto jr = static_cast<jstring>(env->GetObjectArrayElement(jRoles, i));
        auto jc = static_cast<jstring>(env->GetObjectArrayElement(jContents, i));
        if (jr != nullptr) {
            const char* rc = env->GetStringUTFChars(jr, nullptr);
            if (rc) rolesOwned[i] = rc;
            env->ReleaseStringUTFChars(jr, rc);
            env->DeleteLocalRef(jr);
        }
        if (jc != nullptr) {
            const char* cc = env->GetStringUTFChars(jc, nullptr);
            if (cc) contentsOwned[i] = cc;
            env->ReleaseStringUTFChars(jc, cc);
            env->DeleteLocalRef(jc);
        }
        msgs[i].role = rolesOwned[i].c_str();
        msgs[i].content = contentsOwned[i].c_str();
    }

    int32_t needed = llama_chat_apply_template(
            g_loaded_template.c_str(),
            msgs.data(),
            msgs.size(),
            addAssistant == JNI_TRUE,
            nullptr,
            0);
    if (needed <= 0) {
        return nullptr;
    }

    std::vector<char> buf(static_cast<size_t>(needed) + 1, '\0');
    int32_t written = llama_chat_apply_template(
            g_loaded_template.c_str(),
            msgs.data(),
            msgs.size(),
            addAssistant == JNI_TRUE,
            buf.data(),
            static_cast<int32_t>(buf.size()));
    if (written <= 0) {
        return nullptr;
    }
    return env->NewStringUTF(std::string(buf.data(), static_cast<size_t>(std::min<int32_t>(written, needed))).c_str());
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
        jfloat repeatPenalty,
        jint seed,
        jobject callback) {
#if !KOTO_HAS_LLAMA_CPP
    return env->NewStringUTF(buildErrorJson("NO_LLAMA_CPP", "llama.cpp не скомпилирован в этом APK.").c_str());
#else
    if (jPrompt == nullptr || callback == nullptr) {
        return env->NewStringUTF(buildErrorJson("BAD_ARGS", "Пустой запрос или callback.").c_str());
    }
    BusyGuard busy(g_is_busy);
    if (!busy.acquired) {
        return env->NewStringUTF(buildErrorJson("BUSY", "Модель уже выполняет генерацию.").c_str());
    }

    const char* pChars = env->GetStringUTFChars(jPrompt, nullptr);
    std::string prompt(pChars ? pChars : "");
    env->ReleaseStringUTFChars(jPrompt, pChars);

    jclass cbClass = env->GetObjectClass(callback);
    jmethodID onTokenMethod = env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;)V");
    if (onTokenMethod == nullptr) {
        return env->NewStringUTF(buildErrorJson("JNI_CALLBACK", "JNI callback onToken не найден.").c_str());
    }

    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model == nullptr || g_ctx == nullptr || g_vocab == nullptr) {
        return env->NewStringUTF(buildErrorJson("NOT_LOADED", "Модель не загружена в RAM.").c_str());
    }

    g_stop_requested.store(false);
    clearCapturedLogs();
    clearKvMemory(g_ctx);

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
        promptTokens.resize(static_cast<size_t>(-nPrompt));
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
        return env->NewStringUTF(buildErrorJson("TOKENIZE_ERROR", "Не удалось токенизировать запрос.").c_str());
    }
    promptTokens.resize(static_cast<size_t>(nPrompt));

    // Reserve headroom for completion inside context window
    int allowedPrompt = std::max(64, nCtx - 64);
    if (nPrompt > allowedPrompt) {
        promptTokens.erase(promptTokens.begin(), promptTokens.begin() + (nPrompt - allowedPrompt));
        nPrompt = allowedPrompt;
    }

    auto tPrefillStart = std::chrono::steady_clock::now();
    llama_batch batch = llama_batch_init(nBatch, 0, 1);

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
        int rc = llama_decode(g_ctx, batch);
        if (rc != 0) {
            llama_batch_free(batch);
            std::string logs = getCapturedLogsJoined();
            return env->NewStringUTF(buildErrorJson(
                "DECODE_ERROR",
                rc == 1 ? "Не хватило KV-кэша во время prefill — уменьшите длину запроса." : "Сбой prefill в llama_decode.",
                logs
            ).c_str());
        }
    }
    auto tPrefillEnd = std::chrono::steady_clock::now();

    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    llama_sampler* smpl = llama_sampler_chain_init(sparams);
#if KOTO_LLAMA_HAS_PENALTIES
    float clampedRepeat = repeatPenalty < 1.0f ? 1.0f : (repeatPenalty > 1.35f ? 1.35f : repeatPenalty);
    if (clampedRepeat > 1.001f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_penalties(64, clampedRepeat, 0.0f, 0.0f));
    }
#endif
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
    std::vector<char> pieceBuf(256);
    bool decodeFailed = false;
    int decodeRc = 0;
    auto tGenStart = std::chrono::steady_clock::now();

    while (generated < limit && !g_stop_requested.load()) {
        llama_token token = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(g_vocab, token)) {
            break;
        }

        int nBytes = llama_token_to_piece(g_vocab, token, pieceBuf.data(), static_cast<int32_t>(pieceBuf.size()), 0, true);
        if (nBytes < 0) {
            pieceBuf.resize(static_cast<size_t>(-nBytes) + 16);
            nBytes = llama_token_to_piece(g_vocab, token, pieceBuf.data(), static_cast<int32_t>(pieceBuf.size()), 0, true);
        }
        if (nBytes > 0) {
            pendingUtf8.append(pieceBuf.data(), static_cast<size_t>(nBytes));
            size_t emitLen = validUtf8PrefixLength(pendingUtf8);
            if (emitLen > 0) {
                std::string chunkStr = pendingUtf8.substr(0, emitLen);
                pendingUtf8.erase(0, emitLen);
                jstring jPiece = env->NewStringUTF(chunkStr.c_str());
                env->CallVoidMethod(callback, onTokenMethod, jPiece);
                env->DeleteLocalRef(jPiece);
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                    g_stop_requested.store(true);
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
        decodeRc = llama_decode(g_ctx, batch);
        if (decodeRc != 0) {
            decodeFailed = true;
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
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
            }
        }
    }

    auto tGenEnd = std::chrono::steady_clock::now();
    llama_sampler_free(smpl);
    llama_batch_free(batch);

    if (decodeFailed) {
        std::string logs = getCapturedLogsJoined();
        return env->NewStringUTF(buildErrorJson(
            "DECODE_ERROR",
            decodeRc == 1 ? "KV-кэш заполнен во время генерации." : "Ошибка декодирования llama_decode.",
            logs
        ).c_str());
    }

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
    return env->NewStringUTF(buildErrorJson("NO_LLAMA_CPP", "llama.cpp не скомпилирован.").c_str());
#else
    BusyGuard busy(g_is_busy);
    if (!busy.acquired) {
        return env->NewStringUTF(buildErrorJson("BUSY", "Движок занят другой задачей.").c_str());
    }
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model == nullptr || g_ctx == nullptr || g_vocab == nullptr) {
        return env->NewStringUTF(buildErrorJson("NOT_LOADED", "Сначала загрузите локальную модель GGUF.").c_str());
    }

    g_stop_requested.store(false);
    clearKvMemory(g_ctx);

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
        return env->NewStringUTF(buildErrorJson("TOKENIZE_ERROR", "Ошибка токенизации benchmark.").c_str());
    }
    if (nPrompt > ppTarget) nPrompt = ppTarget;
    tokens.resize(static_cast<size_t>(nPrompt));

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
            return env->NewStringUTF(buildErrorJson("DECODE_ERROR", "Ошибка prefill benchmark.").c_str());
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
    clearKvMemory(g_ctx);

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
