package com.nrlptt.pttapp.ui

data class AdaptiveLayoutPolicy(
    val twoPane: Boolean,
    val singleRowStatus: Boolean,
    val compactHeight: Boolean,
    val controlWidthDp: Int,
    val firstPaneWidthDp: Int,
    val secondPaneWidthDp: Int,
    val avoidHinge: Boolean,
) {
    companion object {
        fun forSize(widthDp: Int, heightDp: Int, hingeStartDp: Int? = null, hingeEndDp: Int? = null, hingeHorizontal: Boolean = false): AdaptiveLayoutPolicy {
            val verticalHinge = !hingeHorizontal && hingeStartDp != null && hingeEndDp != null && hingeStartDp > 0 && hingeEndDp < widthDp
            val first = if (verticalHinge) hingeStartDp!! else widthDp
            val second = if (verticalHinge) widthDp - hingeEndDp!! else 0
            return AdaptiveLayoutPolicy(
                twoPane = widthDp >= 600 || verticalHinge,
                singleRowStatus = widthDp >= 600,
                compactHeight = heightDp < 420,
                controlWidthDp = if (widthDp >= 840) 360 else 300,
                firstPaneWidthDp = first,
                secondPaneWidthDp = second,
                avoidHinge = hingeStartDp != null,
            )
        }
    }
}
