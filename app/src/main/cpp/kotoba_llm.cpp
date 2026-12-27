// Bridge between Kotlin and llama.cpp. All calls arrive on one thread, except abort.
#include <jni.h>
#include <atomic>
#include <cstring>
#include <string>
#include <vector>

#include "ggml-backend.h"
#include "llama.h"

namespace {

struct Session {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
};

std::atomic<bool> abort_requested{false};

bool should_abort(void *) { return abort_requested.load(); }

std::string to_string(JNIEnv * env, jbyteArray bytes) {
    const jsize length = env->GetArrayLength(bytes);
    std::string out(static_cast<size_t>(length), '\0');
    env->GetByteArrayRegion(bytes, 0, length, reinterpret_cast<jbyte *>(&out[0]));
    return out;
}

jbyteArray to_bytes(JNIEnv * env, const std::string & text) {
    jbyteArray array = env->NewByteArray(static_cast<jsize>(text.size()));
    env->SetByteArrayRegion(array, 0, static_cast<jsize>(text.size()),
                            reinterpret_cast<const jbyte *>(text.data()));
    return array;
}

// Wraps the instruction in the model's own chat format.
std::string format_prompt(const llama_model * model, const std::string & user) {
    // PLaMo instructions arrive already in the model's format.
    char design[32] = {};
    llama_model_meta_val_str(model, "general.architecture", design, sizeof(design));
    if (std::strncmp(design, "plamo", 5) == 0) return user;
    const char * tmpl = llama_model_chat_template(model, nullptr);
    if (tmpl != nullptr) {
        llama_chat_message message = {"user", user.c_str()};
        std::vector<char> buffer(user.size() * 2 + 1024);
        const int32_t n = llama_chat_apply_template(tmpl, &message, 1, true, buffer.data(),
                                                    static_cast<int32_t>(buffer.size()));
        if (n > 0 && n <= static_cast<int32_t>(buffer.size())) {
            return std::string(buffer.data(), static_cast<size_t>(n));
        }
    }
    return "<｜hy_User｜>" + user + "<｜hy_Assistant｜>";
}

}  // namespace

extern "C" JNIEXPORT void JNICALL
Java_app_kotobalens_translate_LlamaNative_init(JNIEnv * env, jobject, jstring library_dir) {
    const char * dir = env->GetStringUTFChars(library_dir, nullptr);
    // Picks the fastest engine variant this phone's processor supports.
    ggml_backend_load_all_from_path(dir);
    env->ReleaseStringUTFChars(library_dir, dir);
    llama_backend_init();
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_kotobalens_translate_LlamaNative_load(JNIEnv * env, jobject, jstring path, jint threads) {
    const char * file = env->GetStringUTFChars(path, nullptr);
    llama_model_params model_params = llama_model_default_params();
    llama_model * model = llama_model_load_from_file(file, model_params);
    env->ReleaseStringUTFChars(path, file);
    if (model == nullptr) return 0;

    llama_context_params context_params = llama_context_default_params();
    context_params.n_ctx = 2048;
    context_params.n_batch = 512;
    context_params.n_ubatch = 512;
    context_params.n_threads = threads;
    context_params.n_threads_batch = threads;
    llama_context * context = llama_init_from_model(model, context_params);
    if (context == nullptr) {
        llama_model_free(model);
        return 0;
    }
    llama_set_abort_callback(context, should_abort, nullptr);
    return reinterpret_cast<jlong>(new Session{model, context});
}

extern "C" JNIEXPORT void JNICALL
Java_app_kotobalens_translate_LlamaNative_setAbort(JNIEnv *, jobject, jboolean value) {
    abort_requested.store(value == JNI_TRUE);
}

// Returns the translated UTF-8 bytes, or null when cancelled or failed.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_kotobalens_translate_LlamaNative_generate(JNIEnv * env, jobject, jlong handle,
                                                  jbyteArray instruction, jint max_tokens) {
    auto * session = reinterpret_cast<Session *>(handle);
    if (session == nullptr) return nullptr;
    llama_context * context = session->context;
    const llama_vocab * vocab = llama_model_get_vocab(session->model);
    const std::string prompt = format_prompt(session->model, to_string(env, instruction));

    std::vector<llama_token> tokens(prompt.size() + 16);
    const int32_t count = llama_tokenize(vocab, prompt.data(), static_cast<int32_t>(prompt.size()),
                                         tokens.data(), static_cast<int32_t>(tokens.size()), true, true);
    const int32_t capacity = static_cast<int32_t>(llama_n_ctx(context));
    if (count <= 0 || count >= capacity - 16) return nullptr;
    tokens.resize(static_cast<size_t>(count));

    llama_memory_clear(llama_get_memory(context), true);
    llama_batch_ext * batch = llama_batch_ext_init(context);
    llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    // Low randomness: faithful and repeatable translations matter more than variety.
    llama_sampler_chain_add(sampler, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, 1.05f, 0.0f, 0.0f));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(20));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.6f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.2f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(1234));

    bool ok = true;
    llama_pos position = 0;
    // Read the instruction, at most 512 tokens at a time.
    for (int32_t start = 0; start < count && ok; start += 512) {
        llama_batch_ext_clear(batch);
        const int32_t end = std::min(count, start + 512);
        for (int32_t i = start; i < end; i++) {
            const int32_t index = llama_batch_ext_add_token(batch, 0, tokens[static_cast<size_t>(i)]);
            llama_batch_ext_set_pos(batch, index, &position);
            position++;
            if (i == count - 1) llama_batch_ext_set_output_logits(batch, index, true);
        }
        ok = llama_process(context, LLAMA_PROCESS_TYPE_DECODE, batch) == 0;
    }

    std::string output;
    for (int32_t n = 0; ok && n < max_tokens && position < capacity; n++) {
        const llama_token token = llama_sampler_sample(sampler, context, -1);
        if (llama_vocab_is_eog(vocab, token)) break;
        // PLaMo also ends its answer by starting the next section.
        const char * name = llama_vocab_get_text(vocab, token);
        if (name != nullptr && std::strcmp(name, "<|plamo:tag|>") == 0) break;
        char piece[256];
        const int32_t length = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
        if (length > 0) output.append(piece, static_cast<size_t>(length));

        llama_batch_ext_clear(batch);
        const int32_t index = llama_batch_ext_add_token(batch, 0, token);
        llama_batch_ext_set_pos(batch, index, &position);
        llama_batch_ext_set_output_logits(batch, index, true);
        position++;
        ok = llama_process(context, LLAMA_PROCESS_TYPE_DECODE, batch) == 0;
        if (abort_requested.load()) ok = false;
    }

    llama_sampler_free(sampler);
    llama_batch_ext_free(batch);
    return ok ? to_bytes(env, output) : nullptr;
}

extern "C" JNIEXPORT void JNICALL
Java_app_kotobalens_translate_LlamaNative_free(JNIEnv *, jobject, jlong handle) {
    auto * session = reinterpret_cast<Session *>(handle);
    if (session == nullptr) return;
    llama_free(session->context);
    llama_model_free(session->model);
    delete session;
}
