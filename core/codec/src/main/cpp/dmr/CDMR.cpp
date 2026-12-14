/*
 * Copyright (C) 2026 PTTApp-iOS contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
#include "include/CDMR.h"

#include <new>

#include "mbe/ambe2.h"

struct CDMRVocoder {
    ambe2_encoder *encoder;
    ambe2_decoder *decoder;
};

CDMRVocoder *cdmr_vocoder_create(void) {
    CDMRVocoder *vocoder = new (std::nothrow) CDMRVocoder;
    if (!vocoder) return nullptr;
    vocoder->encoder = ambe2_encoder_new();
    vocoder->decoder = ambe2_decoder_new();
    if (!vocoder->encoder || !vocoder->decoder) {
        cdmr_vocoder_destroy(vocoder);
        return nullptr;
    }
    return vocoder;
}

void cdmr_vocoder_destroy(CDMRVocoder *vocoder) {
    if (!vocoder) return;
    ambe2_encoder_free(vocoder->encoder);
    ambe2_decoder_free(vocoder->decoder);
    delete vocoder;
}

int cdmr_vocoder_encode(CDMRVocoder *vocoder, const int16_t *pcm, uint8_t *ambe) {
    if (!vocoder || !pcm || !ambe) return -1;
    uint8_t bits[AMBE2_BITS];
    ambe2_encode(vocoder->encoder, pcm, bits);
    ambe2_pack(bits, ambe);
    return 0;
}

int cdmr_vocoder_decode(CDMRVocoder *vocoder, const uint8_t *ambe, int16_t *pcm) {
    if (!vocoder || !ambe || !pcm) return -1;
    return ambe2_decode_packed(vocoder->decoder, ambe, pcm);
}
