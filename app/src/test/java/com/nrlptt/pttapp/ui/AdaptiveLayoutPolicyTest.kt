package com.nrlptt.pttapp.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutPolicyTest {
    @Test fun compactWideAndShortHeightThresholds() {
        val phone = AdaptiveLayoutPolicy.forSize(390, 844)
        assertFalse(phone.twoPane)
        assertFalse(phone.useNavigationRail)
        assertFalse(phone.isNarrowCover)

        val narrowCover = AdaptiveLayoutPolicy.forSize(330, 840)
        assertFalse(narrowCover.twoPane)
        assertTrue(narrowCover.isNarrowCover)

        val landscape = AdaptiveLayoutPolicy.forSize(840, 390)
        assertTrue(landscape.twoPane)
        assertTrue(landscape.compactHeight)
        assertTrue(landscape.useNavigationRail)

        val unfolded = AdaptiveLayoutPolicy.forSize(600, 900)
        assertTrue(unfolded.singleRowStatus)
        assertTrue(unfolded.twoPane)
        assertTrue(unfolded.useNavigationRail)
        assertEquals(360, AdaptiveLayoutPolicy.forSize(1000, 800).controlWidthDp)
    }

    @Test fun verticalHingeCreatesTwoIndependentRegions() {
        val policy = AdaptiveLayoutPolicy.forSize(720, 540, hingeStartDp = 358, hingeEndDp = 362, hingeHorizontal = false)
        assertTrue(policy.twoPane)
        assertTrue(policy.hasVerticalSplitBounds)
        assertTrue(policy.useNavigationRail)
        assertFalse(policy.tabletop)
        assertEquals(358, policy.firstPaneWidthDp)
        assertEquals(358, policy.secondPaneWidthDp)
        assertEquals(12, policy.hingeGapDp)

        val horizontal = AdaptiveLayoutPolicy.forSize(540, 720, hingeStartDp = 358, hingeEndDp = 362, hingeHorizontal = true)
        assertFalse(horizontal.twoPane)
        assertFalse(horizontal.useNavigationRail)
        assertTrue(horizontal.tabletop)
        assertTrue(horizontal.avoidHinge)
        assertEquals(358, horizontal.topPaneHeightDp)
        assertEquals(358, horizontal.bottomPaneHeightDp)
    }
}
