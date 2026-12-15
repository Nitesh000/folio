// JNI bridge between Folio and llama.cpp. One loaded model + context per handle; calls on a handle must be
// serialised by the caller (LlamaEngine does this with a mutex).
#include <jni.h>
#include <android/log.h>
#include <algorithm>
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
    // Passages read side by side. Sequence 0 holds only the shared prompt prefix (in `cached`); lane i uses
    // sequence i + 1 and starts from a copy of it, which in the unified KV cache shares the cells, not a copy.
    int lanes = 1;
    int lane_ctx = 4096;  // tokens one passage (prompt + answer) may use
};

struct Lane {
    int req = -1;  // request being answered, -1 when idle
    llama_seq_id seq = 0;
    llama_pos pos = 0;
    llama_token next = 0;  // sampled, not yet decoded
    int produced = 0;
    int budget = 0;
    std::string out;
    llama_sampler *grammar = nullptr;  // greedy: checked lazily
    llama_sampler *chain = nullptr;    // sampling with temperature (owns its grammar)

    void reset() {
        if (grammar) llama_sampler_free(grammar);
        if (chain) llama_sampler_free(chain);
        grammar = nullptr;
        chain = nullptr;
        req = -1;
        produced = 0;
        out.clear();
    }
};

void batch_add(llama_batch &b, llama_token t, llama_pos pos, llama_seq_id seq, bool logits) {
    b.token[b.n_tokens] = t;
    b.pos[b.n_tokens] = pos;
    b.n_seq_id[b.n_tokens] = 1;
    b.seq_id[b.n_tokens][0] = seq;
    b.logits[b.n_tokens] = logits;
    b.n_tokens++;
}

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
Java_io_github_nitesh000_folio_llama_LlamaNative_load(JNIEnv *env, jclass, jstring jpath, jint n_ctx, jint n_threads,
                                                     jint n_lanes) {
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

    s->lanes = std::max(1, (int) n_lanes);
    s->lane_ctx = n_ctx;
    llama_context_params cp = llama_context_default_params();
    // Room for every lane, less the shared instructions (stored once, at least ~500 tokens in practice).
    cp.n_ctx = static_cast<uint32_t>(n_ctx * s->lanes - (s->lanes - 1) * 512);
    cp.n_seq_max = static_cast<uint32_t>(s->lanes + 1);
    cp.kv_unified = true;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = n_threads;
    cp.n_threads_batch = n_threads;
    cp.no_perf = true;
    // Flash attention lets the KV cache be stored quantised. Keys stay 8-bit (attention scores are sensitive
    // to them); values are only averaged, so 4-bit loses next to nothing and saves another fifth of memory.
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
    cp.type_k = GGML_TYPE_Q8_0;
    cp.type_v = GGML_TYPE_Q4_0;
    cp.abort_callback = abort_cb;
    cp.abort_callback_data = s;
    s->ctx = llama_init_from_model(s->model, cp);
    if (s->ctx == nullptr) {
        llama_model_free(s->model);
        delete s;
        throw_java(env, "Could not create model context (out of memory?)");
        return 0;
    }
    LOGI("loaded %s, ctx=%d lanes=%d threads=%d", path.c_str(), n_ctx, s->lanes, n_threads);
    return reinterpret_cast<jlong>(s);
}

namespace {

std::vector<llama_token> tokenize(Session *s, const std::string &text) {
    int n = -llama_tokenize(s->vocab, text.c_str(), (int32_t) text.size(), nullptr, 0, true, true);
    std::vector<llama_token> out(n);
    llama_tokenize(s->vocab, text.c_str(), (int32_t) text.size(), out.data(), n, true, true);
    return out;
}

// Greedy with a lazily checked grammar: take the model's best token, and only if the grammar rejects it,
// filter the whole vocabulary. Filtering ~150k tokens on every step is what made generation crawl.
llama_token pick(Session *s, Lane &lane, int idx) {
    if (lane.chain != nullptr) return llama_sampler_sample(lane.chain, s->ctx, idx);
    const int n_vocab = llama_vocab_n_tokens(s->vocab);
    const float *logits = llama_get_logits_ith(s->ctx, idx);
    llama_token id = argmax(logits, n_vocab);
    if (lane.grammar != nullptr) {
        llama_token_data one{id, logits[id], 0.0f};
        llama_token_data_array single{&one, 1, -1, false};
        llama_sampler_apply(lane.grammar, &single);
        if (std::isinf(single.data[0].logit)) {
            s->candidates.resize(n_vocab);
            for (int t = 0; t < n_vocab; t++) s->candidates[t] = {t, logits[t], 0.0f};
            llama_token_data_array all{s->candidates.data(), (size_t) n_vocab, -1, false};
            llama_sampler_apply(lane.grammar, &all);
            size_t best = 0;
            for (size_t t = 1; t < all.size; t++) {
                if (all.data[t].logit > all.data[best].logit) best = t;
            }
            id = all.data[best].id;
        }
        llama_sampler_accept(lane.grammar, id);
    }
    return id;
}

}  // namespace

// Answers every prompt, `lanes` at a time in one batch: each decode step reads the weights once for all of
// them, which is where the time goes on a phone. As soon as one answer is finished it is handed to
// `listener.onResult(index, bytes)` and the next prompt takes its lane. Returns all answers in order.
extern "C" JNIEXPORT jobjectArray JNICALL
Java_io_github_nitesh000_folio_llama_LlamaNative_completeMany(JNIEnv *env, jclass, jlong handle, jstring jsystem,
                                                             jobjectArray jusers, jint max_tokens,
                                                             jfloat temperature, jstring jgrammar,
                                                             jobject listener) {
    auto *s = reinterpret_cast<Session *>(handle);
    s->cancel.store(false);
    const std::string system = str(env, jsystem);
    const std::string grammar_text = str(env, jgrammar);
    const int n_req = env->GetArrayLength(jusers);
    std::vector<std::vector<llama_token>> prompts(n_req);
    for (int r = 0; r < n_req; r++) {
        auto ju = (jstring) env->GetObjectArrayElement(jusers, r);
        prompts[r] = tokenize(s, apply_template(s, system, str(env, ju)));
        env->DeleteLocalRef(ju);
        if ((int) prompts[r].size() + 8 >= s->lane_ctx) {
            throw_java(env, "Prompt does not fit in the model context");
            return nullptr;
        }
    }
    jclass string_bytes = env->FindClass("[B");
    jobjectArray results = env->NewObjectArray(n_req, string_bytes, nullptr);
    if (n_req == 0) return results;
    jmethodID on_result = nullptr;
    jmethodID on_progress = nullptr;
    if (listener != nullptr) {
        jclass cls = env->GetObjectClass(listener);
        on_result = env->GetMethodID(cls, "onResult", "(I[B)V");
        on_progress = env->GetMethodID(cls, "onProgress", "(III)V");
    }
    // Tokens read and written so far in this call, reported every few steps so the app can show it's alive.
    int read_total = 0;
    int written_total = 0;
    int to_read = 0;
    auto progress = [&]() {
        if (on_progress != nullptr) env->CallVoidMethod(listener, on_progress, read_total, to_read, written_total);
    };

    // The prefix every prompt shares (instructions, example), kept in sequence 0 between calls.
    size_t shared = prompts[0].size() - 1;
    for (int r = 1; r < n_req; r++) {
        size_t c = 0;
        while (c < shared && c < prompts[r].size() - 1 && prompts[r][c] == prompts[0][c]) c++;
        shared = c;
    }
    llama_memory_t mem = llama_get_memory(s->ctx);
    for (int l = 1; l <= s->lanes; l++) llama_memory_seq_rm(mem, l, -1, -1);
    size_t common = 0;
    while (common < s->cached.size() && common < shared && s->cached[common] == prompts[0][common]) common++;
    if (!llama_memory_seq_rm(mem, 0, (llama_pos) common, -1)) {
        llama_memory_clear(mem, true);
        common = 0;
    }
    s->cached.assign(prompts[0].begin(), prompts[0].begin() + (long) common);
    to_read = (int) (shared - common);
    for (const auto &p : prompts) to_read += (int) (p.size() - shared);
    progress();

    const int n_total = (int) llama_n_ctx(s->ctx);
    // Each lane may use what's left after the shared prefix, split evenly, up to one model context.
    const int lane_cap = std::min<int>(s->lane_ctx, (int) shared + (n_total - (int) shared) / s->lanes);
    llama_batch batch = llama_batch_init(512, 0, 1);
    auto fail = [&](const char *msg) {
        llama_batch_free(batch);
        s->cached.clear();
        llama_memory_clear(mem, true);
        if (s->cancel.load()) return results;  // the caller is cancelling; partial answers are fine
        throw_java(env, msg);
        return (jobjectArray) nullptr;
    };

    for (size_t i = common; i < shared; i += 512) {
        batch.n_tokens = 0;
        const size_t end = std::min(shared, i + 512);
        for (size_t t = i; t < end; t++) batch_add(batch, prompts[0][t], (llama_pos) t, 0, false);
        if (llama_decode(s->ctx, batch) != 0) return fail("Model failed to read the prompt");
        s->cached.insert(s->cached.end(), prompts[0].begin() + (long) i, prompts[0].begin() + (long) end);
        read_total += (int) (end - i);
        progress();
    }

    std::vector<Lane> lanes(s->lanes);
    for (int l = 0; l < s->lanes; l++) lanes[l].seq = l + 1;
    int next_req = 0;
    int finished = 0;
    bool stop = false;

    auto deliver = [&](Lane &lane) {
        jbyteArray arr = bytes(env, lane.out);
        env->SetObjectArrayElement(results, lane.req, arr);
        if (on_result != nullptr) env->CallVoidMethod(listener, on_result, lane.req, arr);
        env->DeleteLocalRef(arr);
        if (env->ExceptionCheck()) stop = true;
        llama_memory_seq_rm(mem, lane.seq, -1, -1);
        lane.reset();
        finished++;
    };

    // Puts the next prompt into `lane`: copy the shared prefix, read the rest, take the first token.
    // Returns false if the model failed.
    auto start = [&](Lane &lane) -> bool {
        while (next_req < n_req && !stop && !s->cancel.load()) {
            const int r = next_req++;
            const auto &tokens = prompts[r];
            lane.req = r;
            llama_memory_seq_rm(mem, lane.seq, -1, -1);
            llama_memory_seq_cp(mem, 0, lane.seq, -1, -1);
            for (size_t i = shared; i < tokens.size(); i += 512) {
                batch.n_tokens = 0;
                const size_t end = std::min(tokens.size(), i + 512);
                for (size_t t = i; t < end; t++) batch_add(batch, tokens[t], (llama_pos) t, lane.seq, t == tokens.size() - 1);
                if (llama_decode(s->ctx, batch) != 0) return false;
                read_total += (int) (end - i);
                progress();
            }
            lane.pos = (llama_pos) tokens.size();
            lane.budget = std::min<int>(max_tokens, lane_cap - (int) tokens.size() - 1);
            if (!grammar_text.empty()) {
                lane.grammar = llama_sampler_init_grammar(s->vocab, grammar_text.c_str(), "root");
                if (lane.grammar == nullptr) LOGE("grammar failed to parse; continuing without it");
            }
            if (temperature > 0.0f) {
                lane.chain = llama_sampler_chain_init(llama_sampler_chain_default_params());
                if (lane.grammar != nullptr) {
                    llama_sampler_chain_add(lane.chain, lane.grammar);  // the chain owns it now
                    lane.grammar = nullptr;
                }
                llama_sampler_chain_add(lane.chain, llama_sampler_init_top_p(0.9f, 1));
                llama_sampler_chain_add(lane.chain, llama_sampler_init_temp(temperature));
                llama_sampler_chain_add(lane.chain, llama_sampler_init_dist(1234));
            }
            const llama_token id = pick(s, lane, batch.n_tokens - 1);
            if (lane.budget <= 0 || llama_vocab_is_eog(s->vocab, id)) {
                deliver(lane);
                continue;
            }
            char piece[256];
            int n = llama_token_to_piece(s->vocab, id, piece, sizeof(piece), 0, false);
            if (n > 0) lane.out.append(piece, n);
            lane.produced = 1;
            if (lane.produced >= lane.budget) {
                deliver(lane);
                continue;
            }
            lane.next = id;
            return true;
        }
        return true;
    };

    for (auto &lane : lanes) {
        if (!start(lane)) return fail("Model failed to read the prompt");
    }

    std::vector<int> at(s->lanes);
    char piece[256];
    int steps = 0;
    while (!stop && !s->cancel.load()) {
        batch.n_tokens = 0;
        for (int l = 0; l < s->lanes; l++) {
            if (lanes[l].req < 0) continue;
            at[l] = batch.n_tokens;
            batch_add(batch, lanes[l].next, lanes[l].pos, lanes[l].seq, true);
        }
        if (batch.n_tokens == 0) break;
        if (llama_decode(s->ctx, batch) != 0) return fail("Model failed while writing");
        written_total += batch.n_tokens;
        if (++steps % 8 == 0) progress();
        std::vector<int> freed;
        for (int l = 0; l < s->lanes; l++) {
            Lane &lane = lanes[l];
            if (lane.req < 0) continue;
            lane.pos++;
            const llama_token id = pick(s, lane, at[l]);
            if (llama_vocab_is_eog(s->vocab, id)) {
                deliver(lane);
                freed.push_back(l);
                continue;
            }
            int n = llama_token_to_piece(s->vocab, id, piece, sizeof(piece), 0, false);
            if (n > 0) lane.out.append(piece, n);
            if (++lane.produced >= lane.budget) {
                deliver(lane);
                freed.push_back(l);
                continue;
            }
            lane.next = id;
        }
        // Refill only after every lane has read its logits from this step: reading a new prompt overwrites them.
        for (int l : freed) {
            if (!start(lanes[l])) return fail("Model failed to read the prompt");
        }
    }
    for (auto &lane : lanes) {
        if (lane.req >= 0) {
            // Cancelled mid-answer: hand back what there is.
            jbyteArray arr = bytes(env, lane.out);
            env->SetObjectArrayElement(results, lane.req, arr);
            env->DeleteLocalRef(arr);
            llama_memory_seq_rm(mem, lane.seq, -1, -1);
            lane.reset();
        }
    }
    llama_batch_free(batch);
    for (int r = 0; r < n_req; r++) {
        jobject o = env->GetObjectArrayElement(results, r);
        if (o == nullptr) {
            jbyteArray empty = env->NewByteArray(0);
            env->SetObjectArrayElement(results, r, empty);
            env->DeleteLocalRef(empty);
        } else {
            env->DeleteLocalRef(o);
        }
    }
    return results;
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
