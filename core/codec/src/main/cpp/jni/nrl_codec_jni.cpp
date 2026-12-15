#include <jni.h>
#include <cstdint>
#include <new>
#include <vector>
#include "CDMR.h"
#include "opus.h"
#include "opus_swift.h"

namespace {
struct OpusHandle {
    OpusEncoder* encoder = nullptr;
    OpusDecoder* decoder = nullptr;
    int sampleRate = 16000;
    int frameSize = 320;
    int maximumPacketSize = 4000;
};

void throwJava(JNIEnv* env, const char* className, const char* message) {
    jclass type = env->FindClass(className);
    if (type != nullptr) env->ThrowNew(type, message);
}

template<typename T> jlong retain(JNIEnv* env, T* pointer, const char* failure) {
    if (pointer == nullptr) {
        throwJava(env, "java/lang/IllegalStateException", failure);
        return 0;
    }
    return static_cast<jlong>(reinterpret_cast<intptr_t>(pointer));
}

template<typename T> T* pointer(jlong handle) {
    return reinterpret_cast<T*>(static_cast<intptr_t>(handle));
}

jbyteArray bytes(JNIEnv* env, const uint8_t* data, int count) {
    jbyteArray result = env->NewByteArray(count);
    if (result != nullptr) env->SetByteArrayRegion(result, 0, count, reinterpret_cast<const jbyte*>(data));
    return result;
}

jshortArray shorts(JNIEnv* env, const int16_t* data, int count) {
    jshortArray result = env->NewShortArray(count);
    if (result != nullptr) env->SetShortArrayRegion(result, 0, count, reinterpret_cast<const jshort*>(data));
    return result;
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_nrlptt_pttapp_codec_NativeOpusCodec_nativeCreate(JNIEnv* env, jobject, jint sampleRate, jint frameSize, jboolean enhanced, jboolean decoderOnly) {
    if (sampleRate <= 0 || frameSize <= 0 || frameSize > 5760) {
        throwJava(env, "java/lang/IllegalArgumentException", "Invalid Opus sampleRate or frameSize");
        return 0;
    }
    auto* handle = new(std::nothrow) OpusHandle();
    if (handle == nullptr) return retain<OpusHandle>(env, nullptr, "Unable to allocate Opus handle");
    handle->sampleRate = sampleRate;
    handle->frameSize = frameSize;
    handle->maximumPacketSize = enhanced ? 4000 : 1500;
    int error = OPUS_OK;
    if (!decoderOnly) {
        handle->encoder = opus_encoder_create(sampleRate, 1, OPUS_APPLICATION_VOIP, &error);
        bool configurationFailed = error != OPUS_OK || handle->encoder == nullptr;
        if (!configurationFailed && enhanced) {
            configurationFailed = opus_encoder_set_bitrate(handle->encoder, 32000) != OPUS_OK ||
                opus_encoder_set_complexity(handle->encoder, 8) != OPUS_OK ||
                opus_encoder_set_signal(handle->encoder, OPUS_SIGNAL_VOICE) != OPUS_OK ||
                opus_encoder_set_dtx(handle->encoder, 1) != OPUS_OK ||
                opus_encoder_set_inband_fec(handle->encoder, 1) != OPUS_OK ||
                opus_encoder_set_packet_loss_perc(handle->encoder, 10) != OPUS_OK;
        }
        if (configurationFailed) {
            if (handle->encoder != nullptr) opus_encoder_destroy(handle->encoder);
            delete handle;
            return retain<OpusHandle>(env, nullptr, "Unable to configure Opus encoder");
        }
    }
    handle->decoder = opus_decoder_create(sampleRate, 1, &error);
    if (error != OPUS_OK || handle->decoder == nullptr) {
        if (handle->encoder != nullptr) opus_encoder_destroy(handle->encoder);
        delete handle;
        return retain<OpusHandle>(env, nullptr, "Unable to create Opus decoder");
    }
    return retain(env, handle, "Unable to create Opus codec");
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_nrlptt_pttapp_codec_NativeOpusCodec_nativeEncode(JNIEnv* env, jobject, jlong value, jshortArray input) {
    auto* handle = pointer<OpusHandle>(value);
    if (handle == nullptr || handle->encoder == nullptr) {
        throwJava(env, "java/lang/IllegalStateException", "Opus encoder is unavailable");
        return nullptr;
    }
    if (env->GetArrayLength(input) != handle->frameSize) {
        throwJava(env, "java/lang/IllegalArgumentException", "Opus input has an invalid PCM frame size");
        return nullptr;
    }
    jshort* pcm = env->GetShortArrayElements(input, nullptr);
    if (pcm == nullptr) return nullptr;
    uint8_t packet[4000];
    int count = opus_encode(handle->encoder, reinterpret_cast<int16_t*>(pcm), handle->frameSize, packet, handle->maximumPacketSize);
    env->ReleaseShortArrayElements(input, pcm, JNI_ABORT);
    if (count <= 0) {
        throwJava(env, "java/lang/IllegalStateException", "Opus encoding failed");
        return nullptr;
    }
    return bytes(env, packet, count);
}

extern "C" JNIEXPORT jshortArray JNICALL
Java_com_nrlptt_pttapp_codec_NativeOpusCodec_nativeDecode(JNIEnv* env, jobject, jlong value, jbyteArray input) {
    auto* handle = pointer<OpusHandle>(value);
    if (handle == nullptr || handle->decoder == nullptr) {
        throwJava(env, "java/lang/IllegalStateException", "Opus decoder is unavailable");
        return nullptr;
    }
    int count = env->GetArrayLength(input);
    jbyte* packet = count > 0 ? env->GetByteArrayElements(input, nullptr) : nullptr;
    if (count > 0 && packet == nullptr) return nullptr;
    int decodeSize = (packet == nullptr) ? handle->frameSize : (handle->frameSize > 5760 ? handle->frameSize : 5760);
    std::vector<int16_t> pcm(decodeSize);
    int samples = opus_decode(handle->decoder, reinterpret_cast<const uint8_t*>(packet), count, pcm.data(), decodeSize, 0);
    if (packet != nullptr) env->ReleaseByteArrayElements(input, packet, JNI_ABORT);
    if (samples < 0) {
        throwJava(env, "java/lang/IllegalArgumentException", "Invalid Opus packet");
        return nullptr;
    }
    return shorts(env, pcm.data(), samples);
}

extern "C" JNIEXPORT void JNICALL
Java_com_nrlptt_pttapp_codec_NativeOpusCodec_nativeDestroy(JNIEnv*, jobject, jlong value) {
    auto* handle = pointer<OpusHandle>(value);
    if (handle == nullptr) return;
    if (handle->encoder != nullptr) opus_encoder_destroy(handle->encoder);
    if (handle->decoder != nullptr) opus_decoder_destroy(handle->decoder);
    delete handle;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_nrlptt_pttapp_codec_NativeAmbePlusCodec_nativeCreate(JNIEnv* env, jobject) {
    return retain(env, cdmr_vocoder_create(), "Unable to create AMBE vocoder");
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_nrlptt_pttapp_codec_NativeAmbePlusCodec_nativeEncode(JNIEnv* env, jobject, jlong value, jshortArray input) {
    auto* vocoder = pointer<CDMRVocoder>(value);
    if (vocoder == nullptr) {
        throwJava(env, "java/lang/IllegalStateException", "AMBE codec is closed");
        return nullptr;
    }
    if (env->GetArrayLength(input) != 160) {
        throwJava(env, "java/lang/IllegalArgumentException", "AMBE input must contain 160 PCM samples");
        return nullptr;
    }
    jshort* pcm = env->GetShortArrayElements(input, nullptr);
    if (pcm == nullptr) return nullptr;
    uint8_t ambe[9];
    int result = cdmr_vocoder_encode(vocoder, reinterpret_cast<int16_t*>(pcm), ambe);
    env->ReleaseShortArrayElements(input, pcm, JNI_ABORT);
    if (result != 0) {
        throwJava(env, "java/lang/IllegalStateException", "AMBE encoding failed");
        return nullptr;
    }
    return bytes(env, ambe, 9);
}

extern "C" JNIEXPORT jshortArray JNICALL
Java_com_nrlptt_pttapp_codec_NativeAmbePlusCodec_nativeDecode(JNIEnv* env, jobject, jlong value, jbyteArray input) {
    auto* vocoder = pointer<CDMRVocoder>(value);
    if (vocoder == nullptr) {
        throwJava(env, "java/lang/IllegalStateException", "AMBE codec is closed");
        return nullptr;
    }
    if (env->GetArrayLength(input) != 9) {
        throwJava(env, "java/lang/IllegalArgumentException", "AMBE input must contain nine bytes");
        return nullptr;
    }
    jbyte* ambe = env->GetByteArrayElements(input, nullptr);
    if (ambe == nullptr) return nullptr;
    int16_t pcm[160];
    int result = cdmr_vocoder_decode(vocoder, reinterpret_cast<const uint8_t*>(ambe), pcm);
    env->ReleaseByteArrayElements(input, ambe, JNI_ABORT);
    if (result != 0) {
        throwJava(env, "java/lang/IllegalArgumentException", "AMBE decoding failed");
        return nullptr;
    }
    return shorts(env, pcm, 160);
}

extern "C" JNIEXPORT void JNICALL
Java_com_nrlptt_pttapp_codec_NativeAmbePlusCodec_nativeDestroy(JNIEnv*, jobject, jlong value) {
    cdmr_vocoder_destroy(pointer<CDMRVocoder>(value));
}
