/*
 * Copyright (C) 2026 PTTApp-iOS contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
#ifndef CDMR_H
#define CDMR_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define CDMR_PCM_SAMPLE_COUNT 160
#define CDMR_AMBE_FRAME_BYTE_COUNT 9

typedef struct CDMRVocoder CDMRVocoder;

CDMRVocoder *cdmr_vocoder_create(void);
void cdmr_vocoder_destroy(CDMRVocoder *vocoder);

/* PCM is 160 native-endian signed 16-bit samples. AMBE output is 9 bytes.
 * The DroidStar encoder has a two-frame look-ahead delay; its first two
 * output frames are the encoder's standard delayed silence frames.
 */
int cdmr_vocoder_encode(CDMRVocoder *vocoder, const int16_t *pcm, uint8_t *ambe);
int cdmr_vocoder_decode(CDMRVocoder *vocoder, const uint8_t *ambe, int16_t *pcm);

#ifdef __cplusplus
}
#endif
#endif
