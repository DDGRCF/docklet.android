#include <jni.h>
#include <llama.h>
#include <array>
#include <cmath>
#include <limits>
#include <memory>
#include <string>

namespace {
constexpr int budget = 1024;
constexpr int max_choices = 24;

struct Engine {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    llama_batch_ext *batch = nullptr;
    std::array<std::array<llama_token, 2>, max_choices> codes{};

    ~Engine() {
        if (batch) llama_batch_ext_free(batch);
        if (ctx) llama_free(ctx);
        if (model) llama_model_free(model);
    }

    bool load(const char *base) {
        static const bool initialized = [] {
            llama_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
            llama_backend_init();
#ifndef __ANDROID__
            ggml_backend_load_all();
#endif
            return true;
        }();
        (void) initialized;
        auto mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        mp.load_mode = LLAMA_LOAD_MODE_MMAP;
        model = llama_model_load_from_file(base, mp);
        if (!model) return false;
        auto cp = llama_context_default_params();
        // D1 需要一次读完整条非因果输入，不能把问题拆到下一个微批次。
        cp.n_ctx = cp.n_batch = cp.n_ubatch = budget;
        cp.n_threads = cp.n_threads_batch = 4;
        ctx = llama_init_from_model(model, cp);
        if (!ctx) return false;
        batch = llama_batch_ext_init(ctx);
        if (!batch) return false;
        auto *vocab = llama_model_get_vocab(model);
        for (int i = 0; i < max_choices; i++) {
            const char code[] = {' ', char('A' + i)};
            auto &group = codes[i];
            if (llama_tokenize(vocab, code + 1, 1, &group[0], 1, false, false) != 1) return false;
            if (llama_tokenize(vocab, code, 2, &group[1], 1, false, false) != 1) group[1] = group[0];
        }
        return true;
    }

    int predict(const std::string &prompt, int choices) {
        // 意图有 24 个选项，目标与幅度只有 13 个，不能选中当前问题以外的字母。
        if (choices < 2 || choices > max_choices) return -1;
        std::array<llama_token, budget> tokens;
        int n = llama_tokenize(llama_model_get_vocab(model), prompt.data(), prompt.size(),
                               tokens.data(), budget, false, true);
        if (n < -budget) return -2;
        if (n <= 0) return -1;
        llama_batch_ext_clear(batch);
        for (int i = 0; i < n; ++i) {
            if (llama_batch_ext_add_token(batch, 0, tokens[i]) != i) return -1;
            const llama_pos pos = i;
            if (!llama_batch_ext_set_pos(batch, i, &pos)) return -1;
        }
        if (!llama_batch_ext_set_output_logits(batch, n - 1, true) ||
            llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) return -1;
        const auto *logits = llama_get_logits_ith(ctx, n - 1);
        if (!logits) return -1;
        // 与 System One 单选相同，每个选项包含带、不带前导空格的编码。
        float best = -std::numeric_limits<float>::infinity();
        int selected = -1;
        for (int i = 0; i < choices; ++i) {
            for (auto token : codes[i]) {
                float score = logits[token];
                if (!std::isfinite(score)) return -1;
                if (score > best) {
                    best = score;
                    selected = i;
                }
            }
        }
        return selected;
    }
};

struct Path {
    JNIEnv *env;
    jstring value;
    const char *data;
    Path(JNIEnv *env, jstring value) : env(env), value(value), data(env->GetStringUTFChars(value, nullptr)) {}
    ~Path() { if (data) env->ReleaseStringUTFChars(value, data); }
};
}

extern "C" JNIEXPORT jlong JNICALL
Java_dev_ddgrcf_sidekick_decision_NativeDecision_open(JNIEnv *env, jobject, jstring base) {
    try {
        Path model(env, base);
        if (!model.data) return 0;
        auto engine = std::make_unique<Engine>();
        if (engine->load(model.data)) return reinterpret_cast<jlong>(engine.release());
    } catch (...) {}
    return 0;
}

// 与权重同一份 GGUF 中的原始 UTF-8 问题，保留每道题的训练顺序。
extern "C" JNIEXPORT jbyteArray JNICALL
Java_dev_ddgrcf_sidekick_decision_NativeDecision_questions(JNIEnv *env, jobject, jlong handle) {
    if (!handle) return nullptr;
    auto *engine = reinterpret_cast<Engine *>(handle);
    std::array<char, 16384> data{};
    const auto n = llama_model_meta_val_str(engine->model, "docklet.questions", data.data(), data.size());
    if (n <= 0 || static_cast<size_t>(n) >= data.size()) return nullptr;
    auto result = env->NewByteArray(n);
    if (result) env->SetByteArrayRegion(result, 0, n, reinterpret_cast<const jbyte *>(data.data()));
    return result;
}

extern "C" JNIEXPORT jint JNICALL
Java_dev_ddgrcf_sidekick_decision_NativeDecision_choose(JNIEnv *env, jobject, jlong handle, jbyteArray input, jint choices) {
    try {
        std::string prompt(env->GetArrayLength(input), '\0');
        env->GetByteArrayRegion(input, 0, prompt.size(), reinterpret_cast<jbyte *>(prompt.data()));
        if (handle && !env->ExceptionCheck()) return reinterpret_cast<Engine *>(handle)->predict(prompt, choices);
    } catch (...) {}
    return -1;
}

extern "C" JNIEXPORT void JNICALL
Java_dev_ddgrcf_sidekick_decision_NativeDecision_close(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<Engine *>(handle);
}
