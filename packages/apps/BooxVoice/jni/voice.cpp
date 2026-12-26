// whisper.cpp for the Java side: open a model from the assets, find speech, write it down.
#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <string>
#include <vector>

#include "whisper.h"

namespace {

std::atomic<bool> gStop{false};

void quiet(ggml_log_level level, const char* text, void*) {
    if (level == GGML_LOG_LEVEL_ERROR) __android_log_write(ANDROID_LOG_ERROR, "BooxVoice", text);
}

whisper_model_loader loader(AAsset* a) {
    whisper_model_loader l = {};
    l.context = a;
    l.read = [](void* c, void* out, size_t n) -> size_t {
        int got = AAsset_read(static_cast<AAsset*>(c), out, n);
        return got < 0 ? 0 : got;
    };
    l.eof = [](void* c) { return AAsset_getRemainingLength64(static_cast<AAsset*>(c)) <= 0; };
    l.close = [](void*) {};
    return l;
}

std::vector<float> sound(JNIEnv* env, jshortArray pcm, jint from, jint n) {
    std::vector<jshort> s(n);
    env->GetShortArrayRegion(pcm, from, n, s.data());
    std::vector<float> f(n);
    for (jint i = 0; i < n; i++) f[i] = s[i] / 32768.0f;
    return f;
}

// 50 steps a second: short pieces do not pay for the 30 seconds the model expects
int context(int samples) {
    int steps = samples / 320 + 72;
    return std::min(1500, std::max(256, (steps + 31) / 32 * 32));
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL Java_org_booxaosp_voice_Whisper_open(JNIEnv* env, jclass, jobject assets,
                                                                      jstring name, jboolean finder) {
    whisper_log_set(quiet, nullptr);
    const char* n = env->GetStringUTFChars(name, nullptr);
    AAsset* a = AAssetManager_open(AAssetManager_fromJava(env, assets), n, AASSET_MODE_STREAMING);
    env->ReleaseStringUTFChars(name, n);
    if (!a) return 0;
    whisper_model_loader l = loader(a);
    void* ctx;
    if (finder) {
        whisper_vad_context_params p = whisper_vad_default_context_params();
        p.n_threads = 1;
        ctx = whisper_vad_init_with_params(&l, p);
    } else {
        whisper_context_params p = whisper_context_default_params();
        p.use_gpu = false;
        p.flash_attn = true;
        ctx = whisper_init_with_params(&l, p);
    }
    AAsset_close(a);
    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT void JNICALL Java_org_booxaosp_voice_Whisper_close(JNIEnv*, jclass, jlong ctx, jboolean finder) {
    if (finder) whisper_vad_free(reinterpret_cast<whisper_vad_context*>(ctx));
    else whisper_free(reinterpret_cast<whisper_context*>(ctx));
}

extern "C" JNIEXPORT void JNICALL Java_org_booxaosp_voice_Whisper_stop(JNIEnv*, jclass, jboolean stop) {
    gStop = stop;
}

// Milliseconds of speech in a piece of sound.
extern "C" JNIEXPORT jint JNICALL Java_org_booxaosp_voice_Whisper_speech(JNIEnv* env, jclass, jlong ctx,
                                                                       jshortArray pcm, jint from, jint n) {
    std::vector<float> f = sound(env, pcm, from, n);
    auto* v = reinterpret_cast<whisper_vad_context*>(ctx);
    if (!whisper_vad_detect_speech(v, f.data(), n)) return -1;
    int steps = whisper_vad_n_probs(v), said = 0;
    const float* p = whisper_vad_probs(v);
    for (int i = 0; i < steps; i++) said += p[i] > 0.5f;
    return steps == 0 ? 0 : static_cast<jint>(n / 16.0 * said / steps);
}

// "it" or "en", whichever is more likely.
extern "C" JNIEXPORT jstring JNICALL Java_org_booxaosp_voice_Whisper_language(JNIEnv* env, jclass, jlong ctx,
                                                                            jshortArray pcm, jint from, jint n) {
    std::vector<float> f = sound(env, pcm, from, n);
    auto* w = reinterpret_cast<whisper_context*>(ctx);
    if (whisper_pcm_to_mel(w, f.data(), n, 4) != 0) return nullptr;
    std::vector<float> p(whisper_lang_max_id() + 1, 0.0f);
    if (whisper_lang_auto_detect(w, 0, 4, p.data()) < 0) return nullptr;
    return env->NewStringUTF(p[whisper_lang_id("en")] > p[whisper_lang_id("it")] ? "en" : "it");
}

// What is said, or null if it was stopped. As bytes: UTF-8 may not be what JNI calls UTF-8.
extern "C" JNIEXPORT jbyteArray JNICALL Java_org_booxaosp_voice_Whisper_write(JNIEnv* env, jclass, jlong ctx,
        jshortArray pcm, jint from, jint n, jstring language, jstring before, jint threads) {
    std::vector<float> f = sound(env, pcm, from, n);
    // Below one second whisper refuses to work
    if (f.size() < 17600) f.resize(17600, 0.0f);
    auto* w = reinterpret_cast<whisper_context*>(ctx);
    const char* lang = env->GetStringUTFChars(language, nullptr);
    const char* prompt = env->GetStringUTFChars(before, nullptr);
    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.n_threads = threads;
    p.language = lang;
    p.initial_prompt = prompt;
    p.no_context = true;
    p.no_timestamps = f.size() < 16000 * 29;
    p.audio_ctx = context(f.size());
    p.greedy.best_of = 1;
    p.temperature_inc = 0.4f;
    p.suppress_nst = true;
    p.print_progress = p.print_realtime = p.print_timestamps = p.print_special = false;
    // Loops of repeated words end here instead of filling the page
    p.max_tokens = 24 + static_cast<int>(f.size() / 16000.0f * 9);
    p.abort_callback = [](void*) { return gStop.load(); };
    int r = whisper_full(w, p, f.data(), f.size());
    env->ReleaseStringUTFChars(language, lang);
    env->ReleaseStringUTFChars(before, prompt);
    if (r != 0) return nullptr;
    std::string out;
    for (int i = 0; i < whisper_full_n_segments(w); i++) out += whisper_full_get_segment_text(w, i);
    jbyteArray a = env->NewByteArray(out.size());
    env->SetByteArrayRegion(a, 0, out.size(), reinterpret_cast<const jbyte*>(out.data()));
    return a;
}
