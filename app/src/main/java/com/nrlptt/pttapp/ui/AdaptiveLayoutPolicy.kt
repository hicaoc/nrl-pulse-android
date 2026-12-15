package com.nrlptt.pttapp.ui

import android.graphics.Rect

data class FoldPosture(
    val bounds: Rect? = null,
    val isVertical: Boolean = false,
    val isHorizontal: Boolean = false,
    val isHalfOpened: Boolean = false,
    val isSeparating: Boolean = false,
) {
    val hasVerticalHinge: Boolean get() = bounds != null && isVertical
    val hasHorizontalHinge: Boolean get() = bounds != null && isHorizontal
    val isBookPosture: Boolean get() = hasVerticalHinge && (isHalfOpened || isSeparating)
    val isTabletopPosture: Boolean get() = hasHorizontalHinge && (isHalfOpened || isSeparating)

    companion object {
        fun fromBounds(bounds: Rect?): FoldPosture {
            if (bounds == null) return FoldPosture()
            val vertical = bounds.height() >= bounds.width()
            return FoldPosture(
                bounds = bounds,
                isVertical = vertical,
                isHorizontal = !vertical,
                isHalfOpened = false,
                isSeparating = true,
            )
        }
    }
}

data class AdaptiveLayoutPolicy(
    val twoPane: Boolean,
    val singleRowStatus: Boolean,
    val compactHeight: Boolean,
    val controlWidthDp: Int,
    val firstPaneWidthDp: Int,
    val secondPaneWidthDp: Int,
    val avoidHinge: Boolean,
    val useNavigationRail: Boolean = false,
    val tabletop: Boolean = false,
    val hingeGapDp: Int = 12,
    val topPaneHeightDp: Int = 0,
    val bottomPaneHeightDp: Int = 0,
    val isNarrowCover: Boolean = false,
) {
    val hasVerticalSplitBounds: Boolean
        get() = twoPane && avoidHinge && !tabletop && firstPaneWidthDp > 0 && secondPaneWidthDp > 0

    companion object {
        fun forSize(
            widthDp: Int,
            heightDp: Int,
            hingeStartDp: Int? = null,
            hingeEndDp: Int? = null,
            hingeHorizontal: Boolean = false,
            hingeSeparating: Boolean = true,
        ): AdaptiveLayoutPolicy {
            val verticalHinge = !hingeHorizontal && hingeSeparating &&
                hingeStartDp != null && hingeEndDp != null &&
                hingeStartDp >= 220 && (widthDp - hingeEndDp) >= 220
            val horizontalHinge = hingeHorizontal && hingeSeparating &&
                hingeStartDp != null && hingeEndDp != null &&
                hingeStartDp >= 140 && (heightDp - hingeEndDp) >= 160
            val first = if (verticalHinge) hingeStartDp!! else widthDp
            val second = if (verticalHinge) widthDp - hingeEndDp!! else 0
            val gap = when {
                verticalHinge -> (hingeEndDp!! - hingeStartDp!!).coerceAtLeast(12)
                horizontalHinge -> (hingeEndDp!! - hingeStartDp!!).coerceAtLeast(12)
                else -> 12
            }
            val topHeight = if (horizontalHinge) hingeStartDp!! else heightDp
            val bottomHeight = if (horizontalHinge) heightDp - hingeEndDp!! else 0
            val twoPane = !horizontalHinge && (widthDp >= 600 || verticalHinge)
            return AdaptiveLayoutPolicy(
                twoPane = twoPane,
                singleRowStatus = widthDp >= 600 && !horizontalHinge,
                compactHeight = heightDp < 420,
                controlWidthDp = if (widthDp >= 840) 360 else 300,
                firstPaneWidthDp = first,
                secondPaneWidthDp = second,
                avoidHinge = hingeStartDp != null,
                useNavigationRail = widthDp >= 600 && !horizontalHinge,
                tabletop = horizontalHinge,
                hingeGapDp = gap,
                topPaneHeightDp = topHeight,
                bottomPaneHeightDp = bottomHeight,
                isNarrowCover = widthDp < 360,
            )
        }

        fun forPosture(
            widthDp: Int,
            heightDp: Int,
            posture: FoldPosture,
            density: Float,
            horizontalOffsetDp: Int = 0,
            verticalOffsetDp: Int = 0,
        ): AdaptiveLayoutPolicy {
            val bounds = posture.bounds
            if (bounds == null || density <= 0f) {
                return forSize(widthDp, heightDp)
            }
            val separating = posture.isSeparating || posture.isHalfOpened
            return if (posture.isHorizontal) {
                val startDp = (bounds.top / density).toInt() - verticalOffsetDp
                val endDp = (bounds.bottom / density).toInt() - verticalOffsetDp
                forSize(
                    widthDp = widthDp,
                    heightDp = heightDp,
                    hingeStartDp = startDp.coerceIn(0, heightDp),
                    hingeEndDp = endDp.coerceIn(0, heightDp),
                    hingeHorizontal = true,
                    hingeSeparating = separating,
                )
            } else {
                val startDp = (bounds.left / density).toInt() - horizontalOffsetDp
                val endDp = (bounds.right / density).toInt() - horizontalOffsetDp
                forSize(
                    widthDp = widthDp,
                    heightDp = heightDp,
                    hingeStartDp = startDp.coerceIn(0, widthDp),
                    hingeEndDp = endDp.coerceIn(0, widthDp),
                    hingeHorizontal = false,
                    hingeSeparating = separating,
                )
            }
        }
    }
}
