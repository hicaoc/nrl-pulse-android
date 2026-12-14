package com.nrlptt.pttapp.testing

import com.nrlptt.pttapp.common.Clock

class FakeClock(initialMillis: Long = 0) : Clock {
    private var time = initialMillis
    override fun nowMillis(): Long = time
    fun advanceBy(milliseconds: Long) {
        require(milliseconds >= 0)
        time += milliseconds
    }
    fun setTime(milliseconds: Long) { time = milliseconds }
}
