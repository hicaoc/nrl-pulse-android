package com.nrlptt.pttapp.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutPolicyTest {
    @Test fun compactWideAndShortHeightThresholds() {
        assertFalse(AdaptiveLayoutPolicy.forSize(390, 844).twoPane)
        assertTrue(AdaptiveLayoutPolicy.forSize(840, 390).twoPane)
        assertTrue(AdaptiveLayoutPolicy.forSize(840, 390).compactHeight)
        assertTrue(AdaptiveLayoutPolicy.forSize(600, 900).singleRowStatus)
        assertEquals(360, AdaptiveLayoutPolicy.forSize(1000, 800).controlWidthDp)
    }

    @Test fun verticalHingeCreatesTwoIndependentRegions() {
        val policy = AdaptiveLayoutPolicy.forSize(720, 540, hingeStartDp = 358, hingeEndDp = 362, hingeHorizontal = false)
        assertTrue(policy.twoPane)
        assertEquals(358, policy.firstPaneWidthDp)
        assertEquals(358, policy.secondPaneWidthDp)
        val horizontal = AdaptiveLayoutPolicy.forSize(540, 720, hingeStartDp = 358, hingeEndDp = 362, hingeHorizontal = true)
        assertFalse(horizontal.twoPane)
        assertTrue(horizontal.avoidHinge)
    }
}
