#include <algorithm>
#include <array>
#include <chrono>
#include <cstdint>
#include <iostream>
#include <stdexcept>
#include "CDMR.h"

using PCM = std::array<int16_t, 160>;
using AMBE = std::array<uint8_t, 9>;

static PCM referencePCM(int frame) {
    PCM pcm{};
    for (int index = 0; index < 160; ++index) {
        int t = frame * 160 + index;
        int value = ((t * 197 + (t % 17) * 613 + frame * 1237) % 30001) - 15000;
        value += ((t % 29) - 14) * 173;
        pcm[index] = static_cast<int16_t>(std::clamp(value, -32768, 32767));
    }
    return pcm;
}

#include "ambe_vectors.inc"

static void require(bool condition, const char* message) {
    if (!condition) throw std::runtime_error(message);
}

static bool pcmMatchesWithTolerance(const PCM& actual, const PCM& expected, int maxSampleDiff = 4) {
    int64_t totalDiff = 0;
    for (size_t i = 0; i < actual.size(); ++i) {
        int diff = std::abs(static_cast<int>(actual[i]) - static_cast<int>(expected[i]));
        if (diff > maxSampleDiff) return false;
        totalDiff += diff;
    }
    return totalDiff <= static_cast<int64_t>(actual.size());
}

int main() {
    CDMRVocoder* encoder = cdmr_vocoder_create();
    require(encoder != nullptr, "AMBE encoder creation");
    for (int frame = 0; frame < 6; ++frame) {
        PCM pcm = referencePCM(frame);
        AMBE encoded{};
        require(cdmr_vocoder_encode(encoder, pcm.data(), encoded.data()) == 0, "AMBE encode");
        require(encoded == referenceAMBE[frame], "AMBE reference frame mismatch");
    }
    cdmr_vocoder_destroy(encoder);

    CDMRVocoder* decoder = cdmr_vocoder_create();
    PCM decoded{};
    for (int frame = 0; frame < 6; ++frame) {
        require(cdmr_vocoder_decode(decoder, referenceAMBE[frame].data(), decoded.data()) == 0, "AMBE decode");
        if (frame >= 4) require(pcmMatchesWithTolerance(decoded, referenceDecoded[frame - 4]), "AMBE decoded PCM mismatch");
    }
    PCM continuous = decoded;
    cdmr_vocoder_destroy(decoder);
    decoder = cdmr_vocoder_create();
    require(cdmr_vocoder_decode(decoder, referenceAMBE[5].data(), decoded.data()) == 0, "AMBE reset decode");
    require(decoded != continuous, "AMBE decoder state was not retained");
    cdmr_vocoder_destroy(decoder);

    encoder = cdmr_vocoder_create();
    decoder = cdmr_vocoder_create();
    auto start = std::chrono::steady_clock::now();
    for (int frame = 0; frame < 1000; ++frame) {
        PCM pcm = referencePCM(frame % 6);
        AMBE encoded{};
        require(cdmr_vocoder_encode(encoder, pcm.data(), encoded.data()) == 0, "AMBE benchmark encode");
        require(cdmr_vocoder_decode(decoder, referenceAMBE[frame % 6].data(), decoded.data()) == 0, "AMBE benchmark decode");
    }
    auto elapsed = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - start).count();
    cdmr_vocoder_destroy(encoder);
    cdmr_vocoder_destroy(decoder);
    std::cout << "xombe AMBE reference vectors passed; 1000 frames: " << elapsed << " ms\n";
    return 0;
}
