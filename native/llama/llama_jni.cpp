#include <jni.h>
#include <algorithm>
#include <atomic>
#include <cstring>
#include <string>
#include <vector>

#include "ggml-backend.h"
#include "llama.h"

namespace {

constexpr int ERR_TOO_LONG = -1;
constexpr int ERR_DECODE = -2;
constexpr int N_BATCH = 512;

struct Session {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    const llama_vocab *vocab = nullptr;
    std::vector<llama_token> cache;   // tokens currently held in the context, reused between turns
};

std::atomic<bool> g_abort{false};

bool abort_cb(void *) { return g_abort.load(); }

// Strings cross JNI as UTF-8 byte arrays: Java's "modified UTF-8" breaks emoji.
std::string to_string(JNIEnv *env, jbyteArray a) {
    const jsize n = env->GetArrayLength(a);
    std::string s(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte *>(&s[0]));
    return s;
}

bool emit(JNIEnv *env, jobject sink, jmethodID method, const char *data, int len) {
    jbyteArray a = env->NewByteArray(len);
    if (a == nullptr) return false;
    env->SetByteArrayRegion(a, 0, len, reinterpret_cast<const jbyte *>(data));
    const jboolean go = env->CallBooleanMethod(sink, method, a);
    env->DeleteLocalRef(a);
    if (env->ExceptionCheck()) return false;
    return go == JNI_TRUE;
}

std::string apply_template(const char *tmpl, const std::vector<std::string> &roles,
                           const std::vector<std::string> &contents) {
    std::vector<llama_chat_message> msgs;
    size_t total = 1024;
    for (size_t i = 0; i < roles.size(); i++) {
        msgs.push_back({roles[i].c_str(), contents[i].c_str()});
        total += contents[i].size() + 64;
    }
    std::vector<char> buf(total);
    int n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int) buf.size());
    if (n > (int) buf.size()) {
        buf.resize(n);
        n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int) buf.size());
    }
    return n < 0 ? std::string() : std::string(buf.data(), n);
}

std::vector<llama_token> tokenize(const llama_vocab *vocab, const std::string &text) {
    const int n = -llama_tokenize(vocab, text.c_str(), (int) text.size(), nullptr, 0, true, true);
    if (n <= 0) return {};
    std::vector<llama_token> out(n);
    if (llama_tokenize(vocab, text.c_str(), (int) text.size(), out.data(), n, true, true) < 0) return {};
    return out;
}

void reset(Session *s) {
    llama_memory_clear(llama_get_memory(s->ctx), true);
    s->cache.clear();
}

}  // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_dev_ronova_notus_link_local_LlamaNative_nativeInit(JNIEnv *env, jobject, jbyteArray lib_dir) {
    const std::string dir = to_string(env, lib_dir);
    ggml_backend_load_all_from_path(dir.c_str());
    llama_backend_init();
}

JNIEXPORT jlong JNICALL
Java_dev_ronova_notus_link_local_LlamaNative_nativeLoad(JNIEnv *env, jobject, jbyteArray path, jint n_ctx,
                                                       jint threads) {
    const std::string file = to_string(env, path);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    llama_model *model = llama_model_load_from_file(file.c_str(), mp);
    if (model == nullptr) return 0;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = static_cast<uint32_t>(n_ctx);
    cp.n_batch = N_BATCH;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.abort_callback = abort_cb;
    llama_context *ctx = llama_init_from_model(model, cp);
    if (ctx == nullptr) {
        llama_model_free(model);
        return 0;
    }
    auto *s = new Session();
    s->model = model;
    s->ctx = ctx;
    s->vocab = llama_model_get_vocab(model);
    return reinterpret_cast<jlong>(s);
}

JNIEXPORT void JNICALL
Java_dev_ronova_notus_link_local_LlamaNative_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto *s = reinterpret_cast<Session *>(handle);
    if (s == nullptr) return;
    llama_free(s->ctx);
    llama_model_free(s->model);
    delete s;
}

JNIEXPORT void JNICALL
Java_dev_ronova_notus_link_local_LlamaNative_nativeAbort(JNIEnv *, jobject, jboolean value) {
    g_abort.store(value == JNI_TRUE);
}

// think: 0 = leave to the model, 1 = on, 2 = off
JNIEXPORT jint JNICALL
Java_dev_ronova_notus_link_local_LlamaNative_nativeGenerate(JNIEnv *env, jobject, jlong handle, jobjectArray j_roles,
                                                           jobjectArray j_contents, jfloat temp, jfloat top_p,
                                                           jint max_tokens, jint think, jobject sink) {
    auto *s = reinterpret_cast<Session *>(handle);
    jclass cls = env->GetObjectClass(sink);
    jmethodID on_piece = env->GetMethodID(cls, "onPiece", "([B)Z");

    std::vector<std::string> roles, contents;
    const jsize count = env->GetArrayLength(j_roles);
    for (jsize i = 0; i < count; i++) {
        auto r = (jbyteArray) env->GetObjectArrayElement(j_roles, i);
        auto c = (jbyteArray) env->GetObjectArrayElement(j_contents, i);
        roles.push_back(to_string(env, r));
        contents.push_back(to_string(env, c));
        env->DeleteLocalRef(r);
        env->DeleteLocalRef(c);
    }

    const char *tmpl = llama_model_chat_template(s->model, nullptr);
    const bool has_think = tmpl != nullptr &&
                           (std::strstr(tmpl, "<think>") != nullptr || std::strstr(tmpl, "enable_thinking") != nullptr);

    const int n_ctx = (int) llama_n_ctx(s->ctx);
    const int reserve = std::max(64, std::min((int) max_tokens, n_ctx / 3));
    const size_t first = (!roles.empty() && roles[0] == "system") ? 1 : 0;

    std::string text;
    std::vector<llama_token> prompt;
    while (true) {
        text = apply_template(tmpl != nullptr ? tmpl : "chatml", roles, contents);
        if (text.empty()) text = apply_template("chatml", roles, contents);
        if (has_think && think == 2) text += "<think>\n\n</think>\n\n";
        if (has_think && think == 1) text += "<think>\n";
        prompt = tokenize(s->vocab, text);
        if (!prompt.empty() && (int) prompt.size() <= n_ctx - reserve) break;
        // the history no longer fits: forget the oldest question together with its answer
        if (roles.size() <= first + 1) return ERR_TOO_LONG;
        do {
            roles.erase(roles.begin() + first);
            contents.erase(contents.begin() + first);
        } while (roles.size() > first + 1 && roles[first] == "assistant");
    }

    // keep the part of the context that is identical to the previous turn
    size_t keep = 0;
    while (keep < s->cache.size() && keep + 1 < prompt.size() && s->cache[keep] == prompt[keep]) keep++;
    if (keep == 0 || !llama_memory_seq_rm(llama_get_memory(s->ctx), 0, (llama_pos) keep, -1)) {
        reset(s);
        keep = 0;
    }
    s->cache.assign(prompt.begin(), prompt.begin() + keep);

    for (size_t i = keep; i < prompt.size(); i += N_BATCH) {
        const int n = (int) std::min((size_t) N_BATCH, prompt.size() - i);
        const int rc = g_abort.load() ? 2 : llama_decode(s->ctx, llama_batch_get_one(prompt.data() + i, n));
        if (rc != 0) {
            reset(s);
            return g_abort.load() ? 0 : ERR_DECODE;
        }
    }
    s->cache = prompt;

    if (text.size() >= 8 && text.compare(text.size() - 8, 8, "<think>\n") == 0) {
        emit(env, sink, on_piece, "<think>", 7);
    }

    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (temp <= 0.01f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(s->vocab), 64, 1.05f, 0.0f, 0.0f));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(top_p, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    }

    int produced = 0;
    int result = 0;
    while (produced < max_tokens && !g_abort.load()) {
        llama_token token = llama_sampler_sample(smpl, s->ctx, -1);
        if (llama_vocab_is_eog(s->vocab, token)) break;
        char piece[256];
        const int len = llama_token_to_piece(s->vocab, token, piece, sizeof(piece), 0, false);
        produced++;
        if (len > 0 && !emit(env, sink, on_piece, piece, len)) break;
        if ((int) s->cache.size() + 1 >= n_ctx) break;
        if (llama_decode(s->ctx, llama_batch_get_one(&token, 1)) != 0) {
            if (!g_abort.load()) result = ERR_DECODE;
            reset(s);
            break;
        }
        s->cache.push_back(token);
    }
    llama_sampler_free(smpl);
    return result < 0 ? result : produced;
}

}  // extern "C"
