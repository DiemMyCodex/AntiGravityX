package dev.antigravityx.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTimelineScrollTest {

    @Test
    fun shouldShowScrollToBottom_hidesWhenPinnedOrWithinBottomCushion() {
        assertFalse(
            shouldShowScrollToBottom(
                totalItemsCount = 0,
                lastVisibleIndex = null,
                lastVisibleBottomPx = null,
                viewportEndOffsetPx = 2000,
                afterContentPaddingPx = 420,
                canScrollForward = false,
                thresholdPx = 120,
            ),
        )
        assertFalse(
            shouldShowScrollToBottom(
                totalItemsCount = 10,
                lastVisibleIndex = 9,
                lastVisibleBottomPx = 1660,
                viewportEndOffsetPx = 2000,
                afterContentPaddingPx = 420,
                canScrollForward = true,
                thresholdPx = 120,
            ),
        )
        assertFalse(
            shouldShowScrollToBottom(
                totalItemsCount = 10,
                lastVisibleIndex = 9,
                lastVisibleBottomPx = 1900,
                viewportEndOffsetPx = 2000,
                afterContentPaddingPx = 420,
                canScrollForward = false,
                thresholdPx = 120,
            ),
        )
    }

    @Test
    fun shouldShowScrollToBottom_showsWhenEarlierItemOrLastMessageOccluded() {
        assertTrue(
            shouldShowScrollToBottom(
                totalItemsCount = 10,
                lastVisibleIndex = 8,
                lastVisibleBottomPx = 1900,
                viewportEndOffsetPx = 2000,
                afterContentPaddingPx = 420,
                canScrollForward = true,
                thresholdPx = 120,
            ),
        )
        assertTrue(
            shouldShowScrollToBottom(
                totalItemsCount = 10,
                lastVisibleIndex = 9,
                lastVisibleBottomPx = 1820,
                viewportEndOffsetPx = 2000,
                afterContentPaddingPx = 420,
                canScrollForward = true,
                thresholdPx = 120,
            ),
        )
    }
}
