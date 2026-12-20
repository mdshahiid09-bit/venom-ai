package com.venomai.free.overlay

import com.venomai.free.overlay.data.OverlayAiToolHandler
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayAiToolHandlerTest {

    @Test
    fun handles_recognizesAllOverlayAndEdgeToolsAndRejectsOthers() {
        assertTrue(OverlayAiToolHandler.handles("list_overlay_styles"))
        assertTrue(OverlayAiToolHandler.handles("set_overlay_style"))
        assertTrue(OverlayAiToolHandler.handles("set_edge_style"))
        assertTrue(OverlayAiToolHandler.handles("preview_edge_style"))
        assertFalse(OverlayAiToolHandler.handles("set_torch"))
        assertFalse(OverlayAiToolHandler.handles("unknown_tool"))
    }
}
