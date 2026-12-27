#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <sched.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "ggml.h"
#include "ggml-backend.h"
#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"
#include "chat.h"

#define VM_LOG_TAG "VisionMateNative"
#define VM_LOGI(...) __android_log_print(ANDROID_LOG_INFO,  VM_LOG_TAG, __VA_ARGS__)
#define VM_LOGW(...) __android_log_print(ANDROID_LOG_WARN,  VM_LOG_TAG, __VA_ARGS__)
#define VM_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, VM_LOG_TAG, __VA_ARGS__)

namespace {

std::mutex g_backend_init_mutex;
bool g_backends_initialized = false;
std::atomic<int64_t> g_cancel_up_to_id{0};

void visionmate_ggml_log_callback(enum ggml_log_level level, const char * text, void * /*user_data*/) {
    if (!text) return;
    int prio = ANDROID_LOG_DEBUG;
    if (level == GGML_LOG_LEVEL_ERROR) prio = ANDROID_LOG_ERROR;
    else if (level == GGML_LOG_LEVEL_WARN) prio = ANDROID_LOG_WARN;
    else if (level == GGML_LOG_LEVEL_INFO) prio = ANDROID_LOG_INFO;
    if (prio >= ANDROID_LOG_INFO) {
        __android_log_write(prio, VM_LOG_TAG, text);
    }
}

struct BigCoreInfo {
    cpu_set_t mask;
    int count = 0;
    bool valid = false;
};

BigCoreInfo detect_big_cores() {
    BigCoreInfo info;
    CPU_ZERO(&info.mask);

    struct CoreFreq {
        int cpu;
        long max_khz;
    };
    std::vector<CoreFreq> freqs;
    long max_overall = 0;

    for (int cpu = 0; cpu < 64; ++cpu) {
        char path[128];
        std::snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", cpu);
        std::ifstream f(path);
        if (!f.is_open()) continue;
        long khz = 0;
        f >> khz;
        if (khz > 0) {
            freqs.push_back({cpu, khz});
            if (khz > max_overall) max_overall = khz;
        }
    }

    if (freqs.empty() || max_overall <= 0) {
        const unsigned hw = std::thread::hardware_concurrency();
        info.count = static_cast<int>(std::clamp<unsigned>(hw == 0 ? 2 : hw / 2, 2, 4));
        info.valid = false;
        return info;
    }

    const long threshold = static_cast<long>(static_cast<double>(max_overall) * 0.90);
    for (const auto & cf : freqs) {
        if (cf.max_khz >= threshold && cf.cpu < CPU_SETSIZE) {
            CPU_SET(cf.cpu, &info.mask);
            info.count++;
        }
    }

    if (info.count <= 0) {
        info.count = 2;
        info.valid = false;
    } else {
        info.count = std::clamp(info.count, 1, 4);
        info.valid = true;
    }
    return info;
}

void ensure_backends_loaded(const char * native_lib_dir) {
    std::lock_guard<std::mutex> lock(g_backend_init_mutex);
    if (g_backends_initialized) return;

    llama_log_set(visionmate_ggml_log_callback, nullptr);
    mtmd_helper_log_set(visionmate_ggml_log_callback, nullptr);

    if (native_lib_dir && native_lib_dir[0] != '\0') {
        VM_LOGI("Loading ggml backends from: %s", native_lib_dir);
        ggml_backend_load_all_from_path(native_lib_dir);
    } else {
        ggml_backend_load_all();
    }

    if (!ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU)) {
        static const char * kCpuVariants[] = {
            "libggml-cpu-android_armv9.2_2.so",
            "libggml-cpu-android_armv9.2_1.so",
            "libggml-cpu-android_armv9.0_1.so",
            "libggml-cpu-android_armv8.6_1.so",
            "libggml-cpu-android_armv8.2_2.so",
            "libggml-cpu-android_armv8.2_1.so",
            "libggml-cpu-android_armv8.0_1.so",
        };
        using score_fn_t = int (*)(void);
        int best_score = 0;
        const char * best_soname = nullptr;
        for (const char * soname : kCpuVariants) {
            void * h = dlopen(soname, RTLD_LAZY | RTLD_LOCAL);
            if (!h) continue;
            auto score_fn = reinterpret_cast<score_fn_t>(dlsym(h, "ggml_backend_score"));
            const int score = score_fn ? score_fn() : 1;
            dlclose(h);
            if (score > best_score) {
                best_score = score;
                best_soname = soname;
            }
        }
        if (best_soname != nullptr) {
            ggml_backend_reg_t reg = ggml_backend_load(best_soname);
            VM_LOGI("Loaded packaged CPU backend %s (score=%d, ok=%d)",
                    best_soname, best_score, reg != nullptr ? 1 : 0);
        } else {
            VM_LOGE("No supported packaged CPU backend variant found in APK!");
        }
    }

    llama_backend_init();
    g_backends_initialized = true;
}

struct VisionMateNativeEngine {
    std::mutex mutex;
    llama_model * model = nullptr;
    llama_context * lctx = nullptr;
    mtmd_context * mctx = nullptr;
    common_chat_templates_ptr tmpls;
    BigCoreInfo big_cores;
    int n_threads = 2;
    std::atomic<int64_t> active_request_id{0};

    // Multi-turn KV-cache session state (keeps the last photo encoded for ~2-4s follow-ups)
    std::vector<common_chat_msg> chat_history;
    llama_pos cur_pos = 0;
    bool has_active_scene = false;
    bool last_kv_had_eog = false;

    void reset_conversation() {
        if (lctx) {
            llama_memory_clear(llama_get_memory(lctx), true);
        }
        chat_history.clear();
        cur_pos = 0;
        has_active_scene = false;
        last_kv_had_eog = false;
    }

    ~VisionMateNativeEngine() {
        if (mctx) {
            mtmd_free(mctx);
            mctx = nullptr;
        }
        if (lctx) {
            llama_free(lctx);
            lctx = nullptr;
        }
        if (model) {
            llama_model_free(model);
            model = nullptr;
        }
    }
};

bool abort_callback_fn(void * user_data) {
    auto * engine = static_cast<VisionMateNativeEngine *>(user_data);
    if (!engine) return false;
    const int64_t active = engine->active_request_id.load(std::memory_order_acquire);
    const int64_t cancel_up_to = g_cancel_up_to_id.load(std::memory_order_acquire);
    return active <= cancel_up_to;
}

std::string jstring_to_utf8(JNIEnv * env, jstring s) {
    if (!s) return "";
    const char * utf = env->GetStringUTFChars(s, nullptr);
    if (!utf) return "";
    std::string out(utf);
    env->ReleaseStringUTFChars(s, utf);
    return out;
}

std::string trim_str(std::string text) {
    const char * ws = " \t\r\n";
    const size_t first = text.find_first_not_of(ws);
    if (first == std::string::npos) return "";
    const size_t last = text.find_last_not_of(ws);
    return text.substr(first, last - first + 1);
}

std::string strip_think_blocks_and_trim(std::string text) {
    while (true) {
        const size_t start = text.find("<think>");
        if (start == std::string::npos) break;
        const size_t end = text.find("</think>", start + 7);
        if (end == std::string::npos) {
            text.erase(start);
            break;
        }
        text.erase(start, (end + 8) - start);
    }
    return trim_str(std::move(text));
}

bool has_excessive_tail_repetition(const std::string & text) {
    if (text.size() < 96) return false;
    for (size_t pat_len = 16; pat_len <= 40; ++pat_len) {
        if (text.size() < pat_len * 3) continue;
        const size_t tail_start = text.size() - pat_len;
        if (text.compare(tail_start, pat_len, text, tail_start - pat_len, pat_len) == 0 &&
            text.compare(tail_start, pat_len, text, tail_start - 2 * pat_len, pat_len) == 0) {
            return true;
        }
    }
    return false;
}

bool ends_with_common_abbrev(const std::string & sentence) {
    static const char * kAbbrevs[] = {
        "dr.", "mr.", "mrs.", "ms.", "st.", "rs.", "no.", "prof.", "jr.", "sr.", "vs.", "etc.", "e.g.", "i.e."
    };
    size_t end = sentence.size();
    while (end > 0 && std::isspace(static_cast<unsigned char>(sentence[end - 1]))) --end;
    size_t start = end;
    while (start > 0 && !std::isspace(static_cast<unsigned char>(sentence[start - 1]))) --start;
    std::string last = sentence.substr(start, end - start);
    std::transform(last.begin(), last.end(), last.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    for (const char * ab : kAbbrevs) {
        if (last == ab) return true;
    }
    return false;
}

void emit_utf8_callback(JNIEnv * env, jobject callback, jmethodID method_id, const std::string & text) {
    if (!callback || !method_id || text.empty()) return;
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(text.size()));
    if (!arr) return;
    env->SetByteArrayRegion(arr, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte *>(text.data()));
    env->CallVoidMethod(callback, method_id, arr);
    env->DeleteLocalRef(arr);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
}

void flush_ready_sentences(
    JNIEnv * env,
    jobject callback,
    jmethodID method_id,
    std::string & pending
) {
    if (!callback || !method_id) return;
    // Do not emit while inside an unclosed <think> block
    if (pending.find("<think>") != std::string::npos) {
        if (pending.find("</think>") == std::string::npos) return;
        pending = strip_think_blocks_and_trim(pending);
    }
    if (pending.size() < 12) return;

    while (true) {
        size_t cut = std::string::npos;
        for (size_t i = 10; i + 1 < pending.size(); ++i) {
            const char c = pending[i];
            const char next = pending[i + 1];
            const bool is_punct = (c == '.' || c == '!' || c == '?');
            const bool followed_by_space = std::isspace(static_cast<unsigned char>(next));
            const bool followed_by_quote_space =
                (next == '"' || next == '\'' || (static_cast<unsigned char>(next) == 0xE2)) &&
                i + 2 < pending.size();
            if (is_punct && followed_by_space) {
                std::string candidate = pending.substr(0, i + 1);
                if (!ends_with_common_abbrev(candidate)) {
                    cut = i + 1;
                    break;
                }
            } else if (c == '\n' && i >= 12) {
                cut = i;
                break;
            }
            (void)followed_by_quote_space;
        }
        if (cut == std::string::npos) break;

        std::string sentence = trim_str(pending.substr(0, cut));
        pending.erase(0, cut);
        while (!pending.empty() && std::isspace(static_cast<unsigned char>(pending.front()))) {
            pending.erase(pending.begin());
        }
        if (!sentence.empty()) {
            emit_utf8_callback(env, callback, method_id, sentence);
        }
    }
}

struct BitmapDeleter {
    void operator()(mtmd_bitmap * b) const { if (b) mtmd_bitmap_free(b); }
};
struct ChunksDeleter {
    void operator()(mtmd_input_chunks * c) const { if (c) mtmd_input_chunks_free(c); }
};
struct SamplerDeleter {
    void operator()(llama_sampler * s) const { if (s) llama_sampler_free(s); }
};

std::string generate_tokens_locked(
    JNIEnv * env,
    VisionMateNativeEngine * engine,
    int64_t request_id,
    llama_pos start_pos,
    int max_tokens,
    jobject callback,
    jmethodID on_sentence_mid,
    bool * out_ended_with_eog,
    llama_pos * out_end_pos
) {
    const llama_vocab * vocab = llama_model_get_vocab(engine->model);
    std::unique_ptr<llama_sampler, SamplerDeleter> sampler(
        llama_sampler_chain_init(llama_sampler_chain_default_params())
    );
    llama_sampler_chain_add(
        sampler.get(),
        llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, 1.12f, 0.0f, 0.0f)
    );
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());

    std::string generated_utf8;
    std::string stream_pending;
    const int limit = std::clamp(max_tokens, 16, 224);
    const int32_t n_ctx = static_cast<int32_t>(llama_n_ctx(engine->lctx));
    llama_pos cur_pos = start_pos;
    bool ended_with_eog = false;
    llama_token eog_tok = LLAMA_TOKEN_NULL;

    for (int step = 0; step < limit; ++step) {
        if (request_id <= g_cancel_up_to_id.load(std::memory_order_acquire)) {
            VM_LOGI("Cancelled request %lld mid-generation", static_cast<long long>(request_id));
            if (out_ended_with_eog) *out_ended_with_eog = false;
            if (out_end_pos) *out_end_pos = cur_pos;
            return "";
        }
        if (cur_pos + 2 >= n_ctx) {
            break;
        }

        const llama_token tok = llama_sampler_sample(sampler.get(), engine->lctx, -1);
        llama_sampler_accept(sampler.get(), tok);

        if (llama_vocab_is_eog(vocab, tok)) {
            ended_with_eog = true;
            eog_tok = tok;
            break;
        }

        char piece_buf[256];
        const int32_t n_piece = llama_token_to_piece(vocab, tok, piece_buf, sizeof(piece_buf), 0, false);
        if (n_piece > 0 && n_piece < static_cast<int32_t>(sizeof(piece_buf))) {
            generated_utf8.append(piece_buf, static_cast<size_t>(n_piece));
            stream_pending.append(piece_buf, static_cast<size_t>(n_piece));
        } else if (n_piece < 0) {
            std::string tmp(static_cast<size_t>(-n_piece), '\0');
            const int32_t n2 = llama_token_to_piece(vocab, tok, tmp.data(), static_cast<int32_t>(tmp.size()), 0, false);
            if (n2 > 0) {
                generated_utf8.append(tmp.data(), static_cast<size_t>(n2));
                stream_pending.append(tmp.data(), static_cast<size_t>(n2));
            }
        }

        flush_ready_sentences(env, callback, on_sentence_mid, stream_pending);

        if (has_excessive_tail_repetition(generated_utf8)) {
            VM_LOGW("Stopping early due to tail repetition guard");
            break;
        }

        llama_token next_tok = tok;
        llama_batch batch = llama_batch_get_one(&next_tok, 1);
        const int32_t dec_rc = llama_decode(engine->lctx, batch);
        if (dec_rc != 0) {
            VM_LOGW("llama_decode stopped/failed rc=%d at step=%d", dec_rc, step);
            break;
        }
        cur_pos++;
    }

    // If ended cleanly on EOG token, decode it so follow-up KV cache matches chat template cleanly
    if (ended_with_eog && eog_tok != LLAMA_TOKEN_NULL && cur_pos + 1 < n_ctx) {
        llama_batch eog_batch = llama_batch_get_one(&eog_tok, 1);
        if (llama_decode(engine->lctx, eog_batch) == 0) {
            cur_pos++;
        } else {
            ended_with_eog = false;
        }
    }

    // Emit any remaining buffered sentence fragment if request is still valid
    if (request_id > g_cancel_up_to_id.load(std::memory_order_acquire) && callback && on_sentence_mid) {
        std::string tail = strip_think_blocks_and_trim(std::move(stream_pending));
        if (!tail.empty()) {
            emit_utf8_callback(env, callback, on_sentence_mid, tail);
        }
    }

    if (out_ended_with_eog) *out_ended_with_eog = ended_with_eog;
    if (out_end_pos) *out_end_pos = cur_pos;
    return strip_think_blocks_and_trim(std::move(generated_utf8));
}

jbyteArray string_to_jbytes(JNIEnv * env, const std::string & s) {
    jbyteArray out_arr = env->NewByteArray(static_cast<jsize>(s.size()));
    if (!out_arr) return nullptr;
    if (!s.empty()) {
        env->SetByteArrayRegion(out_arr, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte *>(s.data()));
    }
    return out_arr;
}

jmethodID resolve_callback_mid(JNIEnv * env, jobject callback) {
    if (!callback) return nullptr;
    jclass cls = env->GetObjectClass(callback);
    if (!cls) return nullptr;
    jmethodID mid = env->GetMethodID(cls, "onSentence", "([B)V");
    env->DeleteLocalRef(cls);
    return mid;
}

jbyteArray run_describe_scene_impl(
    JNIEnv * env,
    jlong handle,
    jlong request_id,
    jbyteArray rgb_bytes,
    jint width,
    jint height,
    jstring system_prompt,
    jstring user_prompt,
    jint max_tokens,
    jobject callback
) {
    if (handle == 0L || !rgb_bytes || width <= 0 || height <= 0) {
        return nullptr;
    }
    auto * engine = reinterpret_cast<VisionMateNativeEngine *>(handle);
    if (request_id <= g_cancel_up_to_id.load(std::memory_order_acquire)) {
        return nullptr;
    }

    const std::string sys_str = jstring_to_utf8(env, system_prompt);
    const std::string prompt_str = jstring_to_utf8(env, user_prompt);
    const jsize rgb_len = env->GetArrayLength(rgb_bytes);
    const jsize expected_len = width * height * 3;
    if (rgb_len < expected_len) {
        VM_LOGE("RGB buffer too small: %d < %d", static_cast<int>(rgb_len), static_cast<int>(expected_len));
        return nullptr;
    }

    std::vector<unsigned char> rgb(static_cast<size_t>(expected_len));
    env->GetByteArrayRegion(rgb_bytes, 0, expected_len, reinterpret_cast<jbyte *>(rgb.data()));

    std::lock_guard<std::mutex> lock(engine->mutex);
    if (request_id <= g_cancel_up_to_id.load(std::memory_order_acquire)) {
        return nullptr;
    }
    engine->active_request_id.store(request_id, std::memory_order_release);

    if (engine->big_cores.valid) {
        sched_setaffinity(0, sizeof(cpu_set_t), &engine->big_cores.mask);
    }

    engine->reset_conversation();

    std::unique_ptr<mtmd_bitmap, BitmapDeleter> bitmap(
        mtmd_bitmap_init(static_cast<uint32_t>(width), static_cast<uint32_t>(height), rgb.data())
    );
    if (!bitmap) {
        VM_LOGE("mtmd_bitmap_init failed");
        return nullptr;
    }

    std::vector<common_chat_msg> msgs;
    if (!sys_str.empty()) {
        common_chat_msg sys_msg;
        sys_msg.role = "system";
        sys_msg.content = sys_str;
        msgs.push_back(std::move(sys_msg));
    }
    common_chat_msg user_msg;
    user_msg.role = "user";
    user_msg.content = std::string(mtmd_default_marker()) + "\n" + prompt_str;
    msgs.push_back(user_msg);

    common_chat_templates_inputs tmpl_inputs;
    tmpl_inputs.messages = msgs;
    tmpl_inputs.add_generation_prompt = true;
    tmpl_inputs.use_jinja = true;
    tmpl_inputs.enable_thinking = false;

    const common_chat_params chat_params = common_chat_templates_apply(engine->tmpls.get(), tmpl_inputs);

    mtmd_input_text input_text;
    input_text.text = chat_params.prompt.c_str();
    input_text.text_len = chat_params.prompt.size();
    input_text.add_special = true;
    input_text.parse_special = true;

    std::unique_ptr<mtmd_input_chunks, ChunksDeleter> chunks(mtmd_input_chunks_init());
    const mtmd_bitmap * bitmaps_arr[1] = {bitmap.get()};
    const int32_t tok_rc = mtmd_tokenize(engine->mctx, chunks.get(), &input_text, bitmaps_arr, 1);
    if (tok_rc != 0) {
        VM_LOGE("mtmd_tokenize failed with rc=%d", tok_rc);
        return nullptr;
    }

    if (request_id <= g_cancel_up_to_id.load(std::memory_order_acquire)) {
        return nullptr;
    }

    llama_pos new_n_past = 0;
    const int32_t eval_rc = mtmd_helper_eval_chunks(
        engine->mctx, engine->lctx, chunks.get(),
        0, 0, 256, true, &new_n_past
    );
    if (eval_rc != 0) {
        VM_LOGW("mtmd_helper_eval_chunks aborted or failed rc=%d", eval_rc);
        return nullptr;
    }

    jmethodID cb_mid = resolve_callback_mid(env, callback);
    bool ended_with_eog = false;
    llama_pos end_pos = new_n_past;
    const std::string cleaned = generate_tokens_locked(
        env, engine, request_id, new_n_past, static_cast<int>(max_tokens),
        callback, cb_mid, &ended_with_eog, &end_pos
    );

    if (request_id <= g_cancel_up_to_id.load(std::memory_order_acquire)) {
        engine->reset_conversation();
        return nullptr;
    }

    if (!cleaned.empty()) {
        engine->chat_history = std::move(msgs);
        common_chat_msg asst_msg;
        asst_msg.role = "assistant";
        asst_msg.content = cleaned;
        engine->chat_history.push_back(std::move(asst_msg));
        engine->cur_pos = end_pos;
        engine->last_kv_had_eog = ended_with_eog;
        engine->has_active_scene = ended_with_eog;
        VM_LOGI("Active scene KV cached (cur_pos=%d, eog=%d)", static_cast<int>(end_pos), ended_with_eog ? 1 : 0);
    }

    return string_to_jbytes(env, cleaned);
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeInitBackends(
    JNIEnv * env,
    jobject /*thiz*/,
    jstring native_lib_dir
) {
    const std::string dir = jstring_to_utf8(env, native_lib_dir);
    ensure_backends_loaded(dir.c_str());
}

JNIEXPORT jint JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeDetectBigCoreCount(
    JNIEnv * /*env*/,
    jobject /*thiz*/
) {
    return detect_big_cores().count;
}

JNIEXPORT jboolean JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeSmokeTestPack(
    JNIEnv * env,
    jobject /*thiz*/,
    jstring weights_path,
    jstring projector_path
) {
    ensure_backends_loaded(nullptr);
    const std::string weights = jstring_to_utf8(env, weights_path);
    const std::string projector = jstring_to_utf8(env, projector_path);
    if (weights.empty() || projector.empty()) return JNI_FALSE;

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;
    mparams.load_mode = LLAMA_LOAD_MODE_MMAP;
    mparams.check_tensors = false;

    llama_model * model = llama_model_load_from_file(weights.c_str(), mparams);
    if (!model) {
        VM_LOGE("Smoke test failed: unable to load text weights at %s", weights.c_str());
        return JNI_FALSE;
    }

    mtmd_context_params vparams = mtmd_context_params_default();
    vparams.use_gpu = false;
    vparams.n_threads = 2;
    vparams.warmup = false;
    vparams.image_max_tokens = 144;

    mtmd_context * mctx = mtmd_init_from_file(projector.c_str(), model, vparams);
    const bool ok = (mctx != nullptr && mtmd_support_vision(mctx));
    if (mctx) mtmd_free(mctx);
    llama_model_free(model);

    if (!ok) {
        VM_LOGE("Smoke test failed: unable to load vision projector at %s", projector.c_str());
        return JNI_FALSE;
    }
    VM_LOGI("Native GGUF smoke test passed for %s", weights.c_str());
    return JNI_TRUE;
}

JNIEXPORT jlong JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeLoadEngine(
    JNIEnv * env,
    jobject /*thiz*/,
    jstring weights_path,
    jstring projector_path,
    jint n_ctx,
    jint n_threads,
    jint image_tokens
) {
    ensure_backends_loaded(nullptr);
    const std::string weights = jstring_to_utf8(env, weights_path);
    const std::string projector = jstring_to_utf8(env, projector_path);
    if (weights.empty() || projector.empty()) return 0L;

    auto engine = std::make_unique<VisionMateNativeEngine>();
    engine->big_cores = detect_big_cores();
    engine->n_threads = (n_threads > 0) ? static_cast<int>(n_threads) : engine->big_cores.count;

    if (engine->big_cores.valid) {
        sched_setaffinity(0, sizeof(cpu_set_t), &engine->big_cores.mask);
    }

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;
    mparams.load_mode = LLAMA_LOAD_MODE_MMAP;

    engine->model = llama_model_load_from_file(weights.c_str(), mparams);
    if (!engine->model) {
        VM_LOGE("Failed to load llama model: %s", weights.c_str());
        return 0L;
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(std::max(1024, static_cast<int>(n_ctx)));
    cparams.n_batch = 256;
    cparams.n_ubatch = 256;
    cparams.n_seq_max = 1;
    cparams.n_threads = engine->n_threads;
    cparams.n_threads_batch = engine->n_threads;
    cparams.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    cparams.abort_callback = abort_callback_fn;
    cparams.abort_callback_data = engine.get();

    engine->lctx = llama_init_from_model(engine->model, cparams);
    if (!engine->lctx) {
        VM_LOGE("Failed to initialize llama context");
        return 0L;
    }

    mtmd_context_params vparams = mtmd_context_params_default();
    vparams.use_gpu = false;
    vparams.n_threads = engine->n_threads;
    vparams.print_timings = false;
    vparams.warmup = false;
    vparams.image_max_tokens = std::clamp(static_cast<int>(image_tokens), 96, 144);
    vparams.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;

    engine->mctx = mtmd_init_from_file(projector.c_str(), engine->model, vparams);
    if (!engine->mctx || !mtmd_support_vision(engine->mctx)) {
        VM_LOGE("Failed to initialize mtmd vision projector: %s", projector.c_str());
        return 0L;
    }

    engine->tmpls = common_chat_templates_init(engine->model, "");
    if (!engine->tmpls) {
        VM_LOGE("Failed to initialize common chat templates");
        return 0L;
    }

    VM_LOGI("VisionMate native engine loaded (n_ctx=%u, n_threads=%d, big_mask=%d)",
            cparams.n_ctx, engine->n_threads, engine->big_cores.valid ? 1 : 0);
    return reinterpret_cast<jlong>(engine.release());
}

JNIEXPORT jbyteArray JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeDescribeScene(
    JNIEnv * env,
    jobject /*thiz*/,
    jlong handle,
    jlong request_id,
    jbyteArray rgb_bytes,
    jint width,
    jint height,
    jstring prompt,
    jint max_tokens
) {
    return run_describe_scene_impl(
        env, handle, request_id, rgb_bytes, width, height, nullptr, prompt, max_tokens, nullptr
    );
}

JNIEXPORT jbyteArray JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeDescribeSceneStream(
    JNIEnv * env,
    jobject /*thiz*/,
    jlong handle,
    jlong request_id,
    jbyteArray rgb_bytes,
    jint width,
    jint height,
    jstring system_prompt,
    jstring user_prompt,
    jint max_tokens,
    jobject callback
) {
    return run_describe_scene_impl(
        env, handle, request_id, rgb_bytes, width, height, system_prompt, user_prompt, max_tokens, callback
    );
}

JNIEXPORT jboolean JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeHasActiveScene(
    JNIEnv * /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    if (handle == 0L) return JNI_FALSE;
    auto * engine = reinterpret_cast<VisionMateNativeEngine *>(handle);
    std::lock_guard<std::mutex> lock(engine->mutex);
    return engine->has_active_scene ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeAskFollowUpStream(
    JNIEnv * env,
    jobject /*thiz*/,
    jlong handle,
    jlong request_id,
    jstring question,
    jint max_tokens,
    jobject callback
) {
    if (handle == 0L || !question) return nullptr;
    auto * engine = reinterpret_cast<VisionMateNativeEngine *>(handle);
    if (request_id <= g_cancel_up_to_id.load(std::memory_order_acquire)) return nullptr;

    const std::string q_str = trim_str(jstring_to_utf8(env, question));
    if (q_str.empty()) return nullptr;

    std::lock_guard<std::mutex> lock(engine->mutex);
    if (!engine->has_active_scene || !engine->last_kv_had_eog) {
        VM_LOGW("No active cached scene KV for follow-up");
        return nullptr;
    }

    const int32_t n_ctx = static_cast<int32_t>(llama_n_ctx(engine->lctx));
    if (engine->cur_pos + 160 >= n_ctx) {
        VM_LOGW("Context nearly full (%d/%d); follow-up requires fresh encode", static_cast<int>(engine->cur_pos), n_ctx);
        return nullptr;
    }

    engine->active_request_id.store(request_id, std::memory_order_release);
    if (engine->big_cores.valid) {
        sched_setaffinity(0, sizeof(cpu_set_t), &engine->big_cores.mask);
    }

    // Build exact incremental prompt suffix after previous assistant EOG token
    common_chat_templates_inputs before_inputs;
    before_inputs.messages = engine->chat_history;
    before_inputs.add_generation_prompt = false;
    before_inputs.use_jinja = true;
    before_inputs.enable_thinking = false;
    const common_chat_params before_params = common_chat_templates_apply(engine->tmpls.get(), before_inputs);

    common_chat_msg follow_msg;
    follow_msg.role = "user";
    follow_msg.content = q_str;
    auto after_inputs = before_inputs;
    after_inputs.messages.push_back(follow_msg);
    after_inputs.add_generation_prompt = true;
    const common_chat_params after_params = common_chat_templates_apply(engine->tmpls.get(), after_inputs);

    std::string suffix;
    if (after_params.prompt.size() > before_params.prompt.size() &&
        after_params.prompt.compare(0, before_params.prompt.size(), before_params.prompt) == 0) {
        // Previous KV already includes the EOG token (e.g. <|im_end|>), ensure single newline separator
        std::string tail_part = after_params.prompt.substr(before_params.prompt.size());
        suffix = (!tail_part.empty() && tail_part.front() == '\n') ? tail_part : ("\n" + tail_part);
    } else {
        suffix = "\n<|im_start|>user\n" + q_str + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }

    const llama_vocab * vocab = llama_model_get_vocab(engine->model);
    std::vector<llama_token> tokens(suffix.size() + 16);
    const int32_t n_tok = llama_tokenize(
        vocab, suffix.c_str(), static_cast<int32_t>(suffix.size()),
        tokens.data(), static_cast<int32_t>(tokens.size()),
        false, true
    );
    if (n_tok <= 0) {
        VM_LOGE("Follow-up tokenize failed rc=%d", n_tok);
        return nullptr;
    }
    tokens.resize(static_cast<size_t>(n_tok));

    // A long multilingual suffix may exceed the quick 160-token check above.
    const int budget = std::clamp(static_cast<int>(max_tokens), 16, 224);
    if (n_tok + budget + 2 >= n_ctx - engine->cur_pos ||
        request_id <= g_cancel_up_to_id.load(std::memory_order_acquire)) return nullptr;

    // From the first decode the KV may contain a partial user or assistant turn.
    // Only publish it again after a complete reply with a decoded EOG.
    engine->has_active_scene = false;
    engine->last_kv_had_eog = false;

    // Evaluate question tokens in chunks of <= 256 (typically only ~20-35 tokens -> <300 ms)
    int32_t idx = 0;
    while (idx < n_tok) {
        if (request_id <= g_cancel_up_to_id.load(std::memory_order_acquire)) {
            return nullptr;
        }
        const int32_t chunk_len = std::min<int32_t>(256, n_tok - idx);
        llama_batch batch = llama_batch_get_one(tokens.data() + idx, chunk_len);
        const int32_t rc = llama_decode(engine->lctx, batch);
        if (rc != 0) {
            VM_LOGW("Follow-up llama_decode failed rc=%d", rc);
            engine->has_active_scene = false;
            return nullptr;
        }
        idx += chunk_len;
        engine->cur_pos += chunk_len;
    }

    VM_LOGI("Follow-up evaluated %d tokens (KV reused! cur_pos=%d)", n_tok, static_cast<int>(engine->cur_pos));

    jmethodID cb_mid = resolve_callback_mid(env, callback);
    bool ended_with_eog = false;
    llama_pos end_pos = engine->cur_pos;
    const std::string cleaned = generate_tokens_locked(
        env, engine, request_id, engine->cur_pos, static_cast<int>(max_tokens),
        callback, cb_mid, &ended_with_eog, &end_pos
    );

    if (request_id <= g_cancel_up_to_id.load(std::memory_order_acquire)) {
        return nullptr;
    }

    if (!cleaned.empty()) {
        engine->chat_history.push_back(std::move(follow_msg));
        common_chat_msg asst_msg;
        asst_msg.role = "assistant";
        asst_msg.content = cleaned;
        engine->chat_history.push_back(std::move(asst_msg));
        engine->cur_pos = end_pos;
        engine->last_kv_had_eog = ended_with_eog;
        engine->has_active_scene = ended_with_eog;
    }

    return string_to_jbytes(env, cleaned);
}

JNIEXPORT void JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeCancelRequest(
    JNIEnv * /*env*/,
    jobject /*thiz*/,
    jlong min_cancelled_id
) {
    int64_t prev = g_cancel_up_to_id.load(std::memory_order_acquire);
    while (prev < min_cancelled_id &&
           !g_cancel_up_to_id.compare_exchange_weak(
               prev, min_cancelled_id, std::memory_order_acq_rel, std::memory_order_acquire)) {
    }
}

JNIEXPORT void JNICALL
Java_com_visionmate_scene_LlamaCppBridge_nativeUnloadEngine(
    JNIEnv * /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    if (handle == 0L) return;
    auto * engine = reinterpret_cast<VisionMateNativeEngine *>(handle);
    {
        std::lock_guard<std::mutex> lock(engine->mutex);
    }
    delete engine;
    VM_LOGI("VisionMate native engine unloaded");
}

} // extern "C"
