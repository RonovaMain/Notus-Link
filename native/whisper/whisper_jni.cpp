#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <jni.h>
#include <string>
#include <vector>

#include "whisper.h"

static std::string to_string(JNIEnv *env, jbyteArray a) {
    const jsize n = env->GetArrayLength(a);
    std::string s(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte *>(&s[0]));
    return s;
}

static size_t asset_read(void *asset, void *out, size_t size) {
    const int got = AAsset_read(static_cast<AAsset *>(asset), out, size);
    return got > 0 ? static_cast<size_t>(got) : 0;
}

static bool asset_eof(void *asset) { return AAsset_getRemainingLength64(static_cast<AAsset *>(asset)) <= 0; }

static void asset_close(void *asset) { AAsset_close(static_cast<AAsset *>(asset)); }

extern "C" {

JNIEXPORT jlong JNICALL
Java_dev_ronova_notus_link_local_WhisperNative_nativeLoadAsset(JNIEnv *env, jobject, jobject assets, jbyteArray path) {
    const std::string name = to_string(env, path);
    AAssetManager *manager = AAssetManager_fromJava(env, assets);
    AAsset *asset = AAssetManager_open(manager, name.c_str(), AASSET_MODE_STREAMING);
    if (asset == nullptr) return 0;
    whisper_model_loader loader = {asset, asset_read, asset_eof, asset_close};   // whisper closes it
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    return reinterpret_cast<jlong>(whisper_init_with_params(&loader, cp));
}

JNIEXPORT jlong JNICALL
Java_dev_ronova_notus_link_local_WhisperNative_nativeLoad(JNIEnv *env, jobject, jbyteArray path) {
    const std::string file = to_string(env, path);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    return reinterpret_cast<jlong>(whisper_init_from_file_with_params(file.c_str(), cp));
}

JNIEXPORT void JNICALL
Java_dev_ronova_notus_link_local_WhisperNative_nativeFree(JNIEnv *, jobject, jlong handle) {
    if (handle != 0) whisper_free(reinterpret_cast<whisper_context *>(handle));
}

// samples: 16 kHz mono in [-1, 1]; returns UTF-8 text or null on failure
JNIEXPORT jbyteArray JNICALL
Java_dev_ronova_notus_link_local_WhisperNative_nativeTranscribe(JNIEnv *env, jobject, jlong handle,
                                                              jfloatArray samples, jbyteArray language,
                                                              jint threads) {
    auto *ctx = reinterpret_cast<whisper_context *>(handle);
    const std::string lang = to_string(env, language);
    const jsize n = env->GetArrayLength(samples);
    std::vector<float> pcm(n);
    env->GetFloatArrayRegion(samples, 0, n, pcm.data());

    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.n_threads = threads;
    p.language = lang.c_str();
    p.translate = false;
    p.no_context = true;
    p.no_timestamps = true;
    p.suppress_nst = true;
    p.print_progress = false;
    p.print_realtime = false;
    p.print_timestamps = false;
    p.print_special = false;
    if (whisper_full(ctx, p, pcm.data(), (int) pcm.size()) != 0) return nullptr;

    std::string text;
    const int segments = whisper_full_n_segments(ctx);
    for (int i = 0; i < segments; i++) text += whisper_full_get_segment_text(ctx, i);
    jbyteArray out = env->NewByteArray((jsize) text.size());
    env->SetByteArrayRegion(out, 0, (jsize) text.size(), reinterpret_cast<const jbyte *>(text.data()));
    return out;
}

}  // extern "C"
