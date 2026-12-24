#include <jni.h>
#include <android/log.h>

#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <mutex>
#include <string>
#include <vector>

#if KUBERR_HAS_NEEDLE_ARM64
#include "needle.h"
#endif

namespace {

constexpr const char* kTag = "KuberrNeedleJNI";
constexpr int kMaxSamplesPerCall = 16000 * 30;  // 30s at 16kHz per needle.h contract
constexpr size_t kMinCactBytes = 1024;
constexpr unsigned char kCactMagic[4] = {0x84, 0x2a, 0xe1, 0x05};

// Needle's C API is process-global and non-thread-safe (see needle.h).
// Every native call must acquire g_needle_mutex.
std::mutex g_needle_mutex;
bool g_speech_loaded = false;
std::string g_loaded_model_id;

bool has_cact_magic(const unsigned char* data, size_t len) {
    if (data == nullptr || len < kMinCactBytes) return false;
    return std::memcmp(data, kCactMagic, sizeof(kCactMagic)) == 0;
}

std::string json_escape(const std::string& input) {
    std::string out;
    out.reserve(input.size() + 8);
    for (char c : input) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (static_cast<unsigned char>(c) < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", static_cast<unsigned char>(c));
                    out += buf;
                } else {
                    out += c;
                }
        }
    }
    return out;
}

std::string make_error_json(const std::string& stage, const std::string& message) {
    return "{\"ok\":false,\"stage\":\"" + json_escape(stage) +
           "\",\"error\":\"" + json_escape(message) + "\"}";
}

std::string jstring_to_utf8(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

jstring to_jstring(JNIEnv* env, const std::string& text) {
    return env->NewStringUTF(text.c_str());
}

#if KUBERR_HAS_NEEDLE_ARM64
std::string last_error_locked() {
    const char* err = needle_last_error();
    return (err != nullptr && err[0] != '\0') ? std::string(err) : "Unknown Needle runtime error";
}

std::string load_bytes_locked(const unsigned char* data, size_t size, const std::string& model_id) {
    if (!has_cact_magic(data, size)) {
        return make_error_json("load", "File is not a valid .cact model (magic header mismatch or file too small).");
    }
    if (g_speech_loaded && g_loaded_model_id == model_id && (needle_models() & NEEDLE_SPEECH) != 0) {
        return "{\"ok\":true,\"reused\":true,\"modelsMask\":" + std::to_string(needle_models()) + "}";
    }
    const int rc = needle_load(data, static_cast<unsigned long long>(size));
    if (rc < 0) {
        const std::string err = last_error_locked();
        __android_log_print(ANDROID_LOG_ERROR, kTag, "needle_load failed (%d): %s", rc, err.c_str());
        return make_error_json("load", err);
    }
    const int mask = needle_models();
    if ((mask & NEEDLE_SPEECH) == 0) {
        return make_error_json("load", "Loaded .cact artifact does not contain a speech model (NEEDLE_SPEECH bit not set).");
    }
    g_speech_loaded = true;
    g_loaded_model_id = model_id;
    __android_log_print(ANDROID_LOG_INFO, kTag, "Loaded Shruti speech model '%s' (%zu bytes, mask=%d)",
                        model_id.c_str(), size, mask);
    return "{\"ok\":true,\"reused\":false,\"modelsMask\":" + std::to_string(mask) + "}";
}
#endif

}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_svanamsofts_kiranichiti_speech_shruti_NeedleNativeBridge_nativeIsSupportedAbi(
        JNIEnv* /*env*/, jobject /*thiz*/) {
#if KUBERR_HAS_NEEDLE_ARM64
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jstring JNICALL
Java_com_svanamsofts_kiranichiti_speech_shruti_NeedleNativeBridge_nativeLoadModelFile(
        JNIEnv* env, jobject /*thiz*/, jstring jpath, jstring jmodel_id) {
#if !KUBERR_HAS_NEEDLE_ARM64
    (void)jpath; (void)jmodel_id;
    return to_jstring(env, make_error_json("abi", "Shruti native Needle library is only available for arm64-v8a."));
#else
    const std::string path = jstring_to_utf8(env, jpath);
    const std::string model_id = jstring_to_utf8(env, jmodel_id);
    if (path.empty()) {
        return to_jstring(env, make_error_json("load", "Model file path is empty."));
    }
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (g_speech_loaded && g_loaded_model_id == model_id && (needle_models() & NEEDLE_SPEECH) != 0) {
        return to_jstring(env, "{\"ok\":true,\"reused\":true,\"modelsMask\":" + std::to_string(needle_models()) + "}");
    }
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file.is_open()) {
        return to_jstring(env, make_error_json("load", "Could not open model file: " + path));
    }
    const std::streamsize size = file.tellg();
    if (size < static_cast<std::streamsize>(kMinCactBytes)) {
        return to_jstring(env, make_error_json("load", "Model file is too small or unreadable."));
    }
    file.seekg(0, std::ios::beg);
    std::vector<unsigned char> buffer(static_cast<size_t>(size));
    if (!file.read(reinterpret_cast<char*>(buffer.data()), size)) {
        return to_jstring(env, make_error_json("load", "Failed reading model file bytes."));
    }
    // needle_load copies the weights internally, so buffer can be freed immediately after returning.
    const std::string result = load_bytes_locked(buffer.data(), buffer.size(), model_id);
    return to_jstring(env, result);
#endif
}

JNIEXPORT jint JNICALL
Java_com_svanamsofts_kiranichiti_speech_shruti_NeedleNativeBridge_nativeModelsMask(
        JNIEnv* /*env*/, jobject /*thiz*/) {
#if !KUBERR_HAS_NEEDLE_ARM64
    return 0;
#else
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    return needle_models();
#endif
}

JNIEXPORT jstring JNICALL
Java_com_svanamsofts_kiranichiti_speech_shruti_NeedleNativeBridge_nativeLastError(
        JNIEnv* env, jobject /*thiz*/) {
#if !KUBERR_HAS_NEEDLE_ARM64
    return to_jstring(env, "Unsupported ABI (requires arm64-v8a).");
#else
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    return to_jstring(env, last_error_locked());
#endif
}

JNIEXPORT void JNICALL
Java_com_svanamsofts_kiranichiti_speech_shruti_NeedleNativeBridge_nativeReset(
        JNIEnv* /*env*/, jobject /*thiz*/) {
#if KUBERR_HAS_NEEDLE_ARM64
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (g_speech_loaded) {
        needle_reset();
    }
#endif
}

JNIEXPORT jstring JNICALL
Java_com_svanamsofts_kiranichiti_speech_shruti_NeedleNativeBridge_nativeTranscribe(
        JNIEnv* env, jobject /*thiz*/,
        jfloatArray jpcm, jint sample_count,
        jstring jlanguage, jstring jkeywords, jboolean word_timestamps) {
#if !KUBERR_HAS_NEEDLE_ARM64
    (void)jpcm; (void)sample_count; (void)jlanguage; (void)jkeywords; (void)word_timestamps;
    return to_jstring(env, make_error_json("abi", "Shruti native Needle library is only available for arm64-v8a."));
#else
    if (jpcm == nullptr || sample_count <= 0 || sample_count > kMaxSamplesPerCall) {
        return to_jstring(env, make_error_json("audio", "PCM sample count must be between 1 and 480000 (30 s at 16 kHz)."));
    }
    const jsize arr_len = env->GetArrayLength(jpcm);
    if (sample_count > arr_len) {
        return to_jstring(env, make_error_json("audio", "sampleCount exceeds PCM array length."));
    }
    const std::string language = jstring_to_utf8(env, jlanguage);
    const std::string keywords = jstring_to_utf8(env, jkeywords);

    std::vector<float> pcm(static_cast<size_t>(sample_count));
    env->GetFloatArrayRegion(jpcm, 0, sample_count, pcm.data());

    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (!g_speech_loaded || (needle_models() & NEEDLE_SPEECH) == 0) {
        return to_jstring(env, make_error_json("transcribe", "Shruti speech model is not loaded."));
    }
    std::vector<char> out(65536, '\0');
    const char* lang_ptr = language.empty() ? nullptr : language.c_str();
    const char* kw_ptr = keywords.empty() ? nullptr : keywords.c_str();
    const int rc = needle_transcribe(
        pcm.data(),
        static_cast<int>(sample_count),
        lang_ptr,
        kw_ptr,
        word_timestamps ? 1 : 0,
        out.data(),
        static_cast<int>(out.size())
    );
    if (rc < 0) {
        return to_jstring(env, make_error_json("transcribe", last_error_locked()));
    }
    return to_jstring(env, std::string(out.data()));
#endif
}

JNIEXPORT jstring JNICALL
Java_com_svanamsofts_kiranichiti_speech_shruti_NeedleNativeBridge_nativeStreamProcess(
        JNIEnv* env, jobject /*thiz*/,
        jfloatArray jpcm, jint sample_count,
        jstring jlanguage, jstring jkeywords) {
#if !KUBERR_HAS_NEEDLE_ARM64
    (void)jpcm; (void)sample_count; (void)jlanguage; (void)jkeywords;
    return to_jstring(env, make_error_json("abi", "Shruti native Needle library is only available for arm64-v8a."));
#else
    if (jpcm == nullptr || sample_count <= 0 || sample_count > kMaxSamplesPerCall) {
        return to_jstring(env, make_error_json("stream_process", "PCM chunk must be between 1 and 480000 samples (<= 30 s at 16 kHz)."));
    }
    const jsize arr_len = env->GetArrayLength(jpcm);
    if (sample_count > arr_len) {
        return to_jstring(env, make_error_json("stream_process", "sampleCount exceeds PCM array length."));
    }
    const std::string language = jstring_to_utf8(env, jlanguage);
    const std::string keywords = jstring_to_utf8(env, jkeywords);

    std::vector<float> pcm(static_cast<size_t>(sample_count));
    env->GetFloatArrayRegion(jpcm, 0, sample_count, pcm.data());

    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (!g_speech_loaded || (needle_models() & NEEDLE_SPEECH) == 0) {
        return to_jstring(env, make_error_json("stream_process", "Shruti speech model is not loaded."));
    }
    std::vector<char> out(65536, '\0');
    const char* lang_ptr = language.empty() ? nullptr : language.c_str();
    const char* kw_ptr = keywords.empty() ? nullptr : keywords.c_str();
    const int committed = needle_stream_transcribe_process(
        pcm.data(),
        static_cast<int>(sample_count),
        lang_ptr,
        kw_ptr,
        out.data(),
        static_cast<int>(out.size())
    );
    if (committed < 0) {
        return to_jstring(env, make_error_json("stream_process", last_error_locked()));
    }
    // Needle returns JSON object in out; wrap fallback if runtime wrote empty buffer.
    if (out[0] == '\0') {
        return to_jstring(env, "{\"text\":\"\",\"pending\":\"\",\"words\":[],\"committedCount\":" + std::to_string(committed) + "}");
    }
    return to_jstring(env, std::string(out.data()));
#endif
}

JNIEXPORT jstring JNICALL
Java_com_svanamsofts_kiranichiti_speech_shruti_NeedleNativeBridge_nativeStreamStop(
        JNIEnv* env, jobject /*thiz*/) {
#if !KUBERR_HAS_NEEDLE_ARM64
    return to_jstring(env, make_error_json("abi", "Shruti native Needle library is only available for arm64-v8a."));
#else
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (!g_speech_loaded || (needle_models() & NEEDLE_SPEECH) == 0) {
        return to_jstring(env, make_error_json("stream_stop", "Shruti speech model is not loaded."));
    }
    std::vector<char> out(65536, '\0');
    const int committed = needle_stream_transcribe_stop(out.data(), static_cast<int>(out.size()));
    if (committed < 0) {
        return to_jstring(env, make_error_json("stream_stop", last_error_locked()));
    }
    if (out[0] == '\0') {
        return to_jstring(env, "{\"text\":\"\",\"pending\":\"\",\"words\":[],\"committedCount\":" + std::to_string(committed) + "}");
    }
    return to_jstring(env, std::string(out.data()));
#endif
}

}  // extern "C"
