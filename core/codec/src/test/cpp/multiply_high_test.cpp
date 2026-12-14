#include <array>
#include <cstdint>
#include <iostream>
#include <stdexcept>
#include "multiply_high_portable.h"

static int64_t reference(int64_t a, int64_t b) {
    return static_cast<int64_t>((static_cast<__int128>(a) * b) >> 64);
}

int main() {
    const std::array<int64_t, 10> values = {
        INT64_MIN, INT64_MIN + 1, -0x100000001LL, -1, 0, 1, 0x100000001LL,
        INT64_MAX - 1, INT64_MAX, 0x123456789abcdefLL,
    };
    for (int64_t a : values) {
        for (int64_t b : values) {
            if (nrl_multiply_high_portable(a, b) != reference(a, b)) {
                throw std::runtime_error("Portable multiply-high boundary mismatch");
            }
        }
    }
    uint64_t state = 0x9e3779b97f4a7c15ULL;
    for (int index = 0; index < 100000; ++index) {
        state ^= state >> 12; state ^= state << 25; state ^= state >> 27;
        int64_t a = static_cast<int64_t>(state * 2685821657736338717ULL);
        state ^= state >> 12; state ^= state << 25; state ^= state >> 27;
        int64_t b = static_cast<int64_t>(state * 2685821657736338717ULL);
        if (nrl_multiply_high_portable(a, b) != reference(a, b)) {
            throw std::runtime_error("Portable multiply-high random mismatch");
        }
    }
    std::cout << "Portable multiply-high matches __int128\n";
    return 0;
}
