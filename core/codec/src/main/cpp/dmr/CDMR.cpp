/*
 * Copyright (C) 2026 PTTApp contributors
 *
 * MIT License
 */
#include "include/CDMR.h"

#include <new>

#include "xombe/include/xombe.h"

struct CDMRVocoder {
    xombe_enc_mem enc_mem;
    xombe_dec_mem dec_mem;
    xombe_enc *encoder;
    xombe_dec *decoder;
};

CDMRVocoder *cdmr_vocoder_create(void) {
    CDMRVocoder *vocoder = new (std::nothrow) CDMRVocoder;
    if (!vocoder) return nullptr;
    vocoder->encoder = xombe_enc_init(&vocoder->enc_mem, nullptr);
    vocoder->decoder = xombe_dec_init(&vocoder->dec_mem, XOMBE_DMR);
    if (!vocoder->encoder || !vocoder->decoder) {
        delete vocoder;
        return nullptr;
    }
    return vocoder;
}

void cdmr_vocoder_destroy(CDMRVocoder *vocoder) {
    delete vocoder;
}

int cdmr_vocoder_encode(CDMRVocoder *vocoder, const int16_t *pcm, uint8_t *ambe) {
    if (!vocoder || !vocoder->encoder || !pcm || !ambe) return -1;
    int rc = xombe_enc_frame(vocoder->encoder, pcm, nullptr, ambe, nullptr);
    return rc < 0 ? -1 : 0;
}

int cdmr_vocoder_decode(CDMRVocoder *vocoder, const uint8_t *ambe, int16_t *pcm) {
    if (!vocoder || !vocoder->decoder || !ambe || !pcm) return -1;
    int rc = xombe_dec_frame(vocoder->decoder, ambe, 0, pcm);
    return rc < 0 ? -1 : 0;
}
