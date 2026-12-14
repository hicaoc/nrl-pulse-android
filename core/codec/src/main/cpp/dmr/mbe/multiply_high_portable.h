#ifndef NRL_MULTIPLY_HIGH_PORTABLE_H
#define NRL_MULTIPLY_HIGH_PORTABLE_H

#include <cstdint>

inline int64_t nrl_multiply_high_portable(int64_t a, int64_t b) {
    const bool negative = (a < 0) != (b < 0);
    const uint64_t ua = a < 0 ? ~static_cast<uint64_t>(a) + 1 : static_cast<uint64_t>(a);
    const uint64_t ub = b < 0 ? ~static_cast<uint64_t>(b) + 1 : static_cast<uint64_t>(b);
    const uint64_t u0 = static_cast<uint32_t>(ua);
    const uint64_t u1 = ua >> 32;
    const uint64_t v0 = static_cast<uint32_t>(ub);
    const uint64_t v1 = ub >> 32;

    const uint64_t w0 = u0 * v0;
    const uint64_t t = u1 * v0 + (w0 >> 32);
    const uint64_t w1 = u0 * v1 + static_cast<uint32_t>(t);
    const uint64_t high = u1 * v1 + (t >> 32) + (w1 >> 32);
    const uint64_t low = ua * ub;
    if (negative) return -static_cast<int64_t>(high + (low != 0 ? 1 : 0));
    return static_cast<int64_t>(high);
}

#endif
