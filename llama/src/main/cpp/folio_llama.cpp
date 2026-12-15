// JNI bridge between Folio and llama.cpp. One loaded model + context per handle; calls on a handle must be
// serialised by the caller (LlamaEngine does this with a mutex).
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <cmath>
#include <string>
#include <vector>
#include "llama.h"

#define TAG "FolioLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

struct Session {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    const llama_vocab *vocab = nullptr;
    std::string tmpl;
    // Hybrid reasoning models (Qwen3) think before answering unless told not to; we never want that here.
    bool skip_thinking = false;
    // Tokens currently in the KV cache. Prompts share a long prefix (instructions + example), so only the
    // part after the shared prefix is read again.
    std::vector<llama_token> cached;
    std::vector<llama_token_data> candidates;
    std::atomic<bool> cancel{false};
};

int argmax(const float *logits, int n) {
    int best = 0;
    for (int i = 1; i < n; i++) {
        if (logits[i] > logits[best]) best = i;
    }
    return best;
}

bool abort_cb(void *data) { return static_cast<Session *>(data)->cancel.load(); }

void log_cb(ggml_log_level level, const char *text, void *) {
    if (level >= GGML_LOG_LEVEL_WARN) __android_log_print(ANDROID_LOG_WARN, TAG, "%s", text);
}

std::string str(JNIEnv *env, jstring s) {
    if (s == nullptr) return {};
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

jbyteArray bytes(JNIEnv *env, const std::string &s) {
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(s.size()));
    env->SetByteArrayRegion(arr, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte *>(s.data()));
    return arr;
}

void throw_java(JNIEnv *env, const char *msg) {
    jclass cls = env->FindClass("java/lang/IllegalStateException");
    env->ThrowNew(cls, msg);
}

std::string apply_template(Session *s, const std::string &system, const std::string &user) {
    std::vector<llama_chat_message> msgs;
    if (!system.empty()) msgs.push_back({"system", system.c_str()});
    msgs.push_back({"user", user.c_str()});
    const char *tmpl = s->tmpl.empty() ? nullptr : s->tmpl.c_str();
    std::vector<char> buf(system.size() + user.size() + 512);
    int32_t n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int32_t) buf.size());
    if (n > (int32_t) buf.size()) {
        buf.resize(n);
        n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int32_t) buf.size());
    }
    std::string out;
    if (n < 0) {
        // Unknown template: fall back to ChatML, which Qwen and many small models use.
        out = "<|im_start|>system\n" + system + "<|im_end|>\n<|im_start|>user\n" + user +
              "<|im_end|>\n<|im_start|>assistant\n";
    } else {
        out.assign(buf.data(), static_cast<size_t>(n));
    }
    // Same as the template's enable_thinking=false: an empty thought, then straight to the answer.
    if (s->skip_thinking) out += "<think>\n\n</think>\n\n";
    return out;
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_io_github_nitesh000_folio_llama_LlamaNative_load(JNIEnv *env, jclass, jstring jpath, jint n_ctx, jint n_threads) {
    static bool initialised = false;
    if (!initialised) {
        llama_log_set(log_cb, nullptr);
        llama_backend_init();
        initialised = true;
    }
    auto *s = new Session();
    llama_model_params mp = llama_model_default_params();
    mp.use_mmap = true;   // weights are paged in from the file, not copied into the heap
    mp.n_gpu_layers = 0;
    std::string path = str(env, jpath);
    s->model = llama_model_load_from_file(path.c_str(), mp);
    if (s->model == nullptr) {
        delete s;
        throw_java(env, "Could not load model file");
        return 0;
    }
    s->vocab = llama_model_get_vocab(s->model);
    if (const char *t = llama_model_chat_template(s->model, nullptr)) s->tmpl = t;
    s->skip_thinking = s->tmpl.find("enable_thinking") != std::string::npos;

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = static_cast<uint32_t>(n_ctx);
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = n_threads;
    cp.n_threads_batch = n_threads;
    cp.no_perf = true;
    // Flash attention lets the KV cache be stored as 8-bit: half the memory, so a whole chapter fits in
    // context on a phone and is read in one pass instead of several.
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
    cp.type_k = GGML_TYPE_Q8_0;
    cp.type_v = GGML_TYPE_Q8_0;
    cp.abort_callback = abort_cb;
    cp.abort_callback_data = s;
    s->ctx = llama_init_from_model(s->model, cp);
    if (s->ctx == nullptr) {
        llama_model_free(s->model);
        delete s;
        throw_java(env, "Could not create model context (out of memory?)");
        return 0;
    }
    LOGI("loaded %s, ctx=%d threads=%d", path.c_str(), n_ctx, n_threads);
    return reinterpret_cast<jlong>(s);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_io_github_nitesh000_folio_llama_LlamaNative_complete(JNIEnv *env, jclass, jlong handle, jstring jsystem,
                                                         jstring juser, jint max_tokens, jfloat temperature,
                                                         jstring jgrammar) {
    auto *s = reinterpret_cast<Session *>(handle);
    s->cancel.store(false);
    const std::string prompt = apply_template(s, str(env, jsystem), str(env, juser));

    const int n_ctx = (int) llama_n_ctx(s->ctx);
    int n_tokens = -llama_tokenize(s->vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, true, true);
    std::vector<llama_token> tokens(n_tokens);
    llama_tokenize(s->vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), n_tokens, true, true);
    if (n_tokens + 8 >= n_ctx) {
        throw_java(env, "Prompt does not fit in the model context");
        return nullptr;
    }
    const int budget = std::min<int>(max_tokens, n_ctx - n_tokens - 1);

    // Keep the cached prefix this prompt shares with the previous one; read only the rest.
    llama_memory_t mem = llama_get_memory(s->ctx);
    size_t common = 0;
    while (common < s->cached.size() && common < tokens.size() && s->cached[common] == tokens[common]) common++;
    if (common == tokens.size()) common--;  // the last prompt token must be decoded to get its logits
    if (!llama_memory_seq_rm(mem, 0, (llama_pos) common, -1)) {
        llama_memory_clear(mem, true);
        common = 0;
    }
    s->cached.assign(tokens.begin(), tokens.begin() + (long) common);

    // Grammar (JSON) is checked lazily: take the model's best token, and only if the grammar rejects it,
    // filter the whole vocabulary. Filtering ~150k tokens on every step is what made generation crawl.
    llama_sampler *grammar = nullptr;
    const std::string grammar_text = str(env, jgrammar);
    if (!grammar_text.empty()) {
        grammar = llama_sampler_init_grammar(s->vocab, grammar_text.c_str(), "root");
        if (grammar == nullptr) LOGE("grammar failed to parse; continuing without it");
    }
    const bool greedy = temperature <= 0.0f;
    llama_sampler *smpl = nullptr;
    if (!greedy) {
        smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (grammar != nullptr) {
            llama_sampler_chain_add(smpl, grammar);  // the chain owns it now
            grammar = nullptr;
        }
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(1234));
    }
    auto cleanup = [&]() {
        if (smpl != nullptr) llama_sampler_free(smpl);
        if (grammar != nullptr) llama_sampler_free(grammar);
    };

    std::string out;
    for (size_t i = common; i < tokens.size(); i += 512) {
        const int n = (int) std::min<size_t>(512, tokens.size() - i);
        if (llama_decode(s->ctx, llama_batch_get_one(tokens.data() + i, n)) != 0) {
            cleanup();
            s->cached.clear();
            llama_memory_clear(mem, true);
            if (s->cancel.load()) return bytes(env, out);
            throw_java(env, "Model failed to read the prompt");
            return nullptr;
        }
        s->cached.insert(s->cached.end(), tokens.begin() + (long) i, tokens.begin() + (long) i + n);
    }

    const int n_vocab = llama_vocab_n_tokens(s->vocab);
    char piece[256];
    for (int i = 0; i < budget && !s->cancel.load(); i++) {
        llama_token id;
        if (greedy) {
            const float *logits = llama_get_logits_ith(s->ctx, -1);
            id = argmax(logits, n_vocab);
            if (grammar != nullptr) {
                llama_token_data one{id, logits[id], 0.0f};
                llama_token_data_array single{&one, 1, -1, false};
                llama_sampler_apply(grammar, &single);
                if (std::isinf(single.data[0].logit)) {
                    s->candidates.resize(n_vocab);
                    for (int t = 0; t < n_vocab; t++) s->candidates[t] = {t, logits[t], 0.0f};
                    llama_token_data_array all{s->candidates.data(), (size_t) n_vocab, -1, false};
                    llama_sampler_apply(grammar, &all);
                    size_t best = 0;
                    for (size_t t = 1; t < all.size; t++) {
                        if (all.data[t].logit > all.data[best].logit) best = t;
                    }
                    id = all.data[best].id;
                }
                llama_sampler_accept(grammar, id);
            }
        } else {
            id = llama_sampler_sample(smpl, s->ctx, -1);
        }
        if (llama_vocab_is_eog(s->vocab, id)) break;
        int n = llama_token_to_piece(s->vocab, id, piece, sizeof(piece), 0, false);
        if (n > 0) out.append(piece, n);
        if (llama_decode(s->ctx, llama_batch_get_one(&id, 1)) != 0) break;
        s->cached.push_back(id);
    }
    cleanup();
    return bytes(env, out);
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_nitesh000_folio_llama_LlamaNative_cancel(JNIEnv *, jclass, jlong handle) {
    if (handle != 0) reinterpret_cast<Session *>(handle)->cancel.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_nitesh000_folio_llama_LlamaNative_free(JNIEnv *, jclass, jlong handle) {
    auto *s = reinterpret_cast<Session *>(handle);
    if (s == nullptr) return;
    if (s->ctx) llama_free(s->ctx);
    if (s->model) llama_model_free(s->model);
    delete s;
}
