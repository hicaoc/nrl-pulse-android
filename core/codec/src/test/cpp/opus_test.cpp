#include <array>
#include <cstdint>
#include <iostream>
#include <stdexcept>
#include "opus.h"
#include "opus_swift.h"

static void require(bool condition, const char* message) {
    if (!condition) throw std::runtime_error(message);
}

int main() {
    int error = OPUS_OK;
    OpusEncoder* encoder = opus_encoder_create(16000, 1, OPUS_APPLICATION_VOIP, &error);
    require(error == OPUS_OK && encoder != nullptr, "Opus encoder creation");
    OpusDecoder* decoder = opus_decoder_create(16000, 1, &error);
    require(error == OPUS_OK && decoder != nullptr, "Opus decoder creation");
    require(opus_encoder_set_bitrate(encoder, 32000) == OPUS_OK, "Opus bitrate");
    require(opus_encoder_set_complexity(encoder, 8) == OPUS_OK, "Opus complexity");
    require(opus_encoder_set_signal(encoder, OPUS_SIGNAL_VOICE) == OPUS_OK, "Opus signal");
    require(opus_encoder_set_dtx(encoder, 1) == OPUS_OK, "Opus DTX");
    require(opus_encoder_set_inband_fec(encoder, 1) == OPUS_OK, "Opus FEC");
    require(opus_encoder_set_packet_loss_perc(encoder, 10) == OPUS_OK, "Opus packet loss");

    std::array<int16_t, 320> pcm{};
    std::array<uint8_t, 4000> packet{};
    std::array<int16_t, 320> decoded{};
    for (int index = 0; index < 320; ++index) pcm[index] = static_cast<int16_t>((index * 197) % 30001 - 15000);
    int count = opus_encode(encoder, pcm.data(), 320, packet.data(), packet.size());
    require(count > 0, "Opus encode");
    int samples = opus_decode(decoder, packet.data(), count, decoded.data(), 320, 0);
    require(samples == 320, "Opus decode frame size");
    bool audible = false;
    for (int16_t sample : decoded) audible |= sample != 0;
    require(audible, "Opus decoded silence unexpectedly");
    samples = opus_decode(decoder, nullptr, 0, decoded.data(), 320, 0);
    require(samples == 320, "Opus PLC");

    for (int frame = 0; frame < 1000; ++frame) {
        pcm[0] = static_cast<int16_t>(frame);
        count = opus_encode(encoder, pcm.data(), 320, packet.data(), packet.size());
        require(count > 0, "Opus benchmark encode");
        require(opus_decode(decoder, packet.data(), count, decoded.data(), 320, 0) == 320, "Opus benchmark decode");
    }
    opus_encoder_destroy(encoder);
    opus_decoder_destroy(decoder);
    std::cout << "Opus encode/decode, DTX/FEC and PLC passed\n";
    return 0;
}
