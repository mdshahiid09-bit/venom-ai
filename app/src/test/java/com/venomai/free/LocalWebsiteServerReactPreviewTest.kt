package com.venomai.free

import com.venomai.free.antigravity.runtime.LocalWebsiteServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalWebsiteServerReactPreviewTest {

    @Test
    fun transformHtmlForBrowserPreview_wrapsViteJsxEntryWithReact18Runtime() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "venom_react_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        try {
            val srcDir = File(tmpDir, "src").apply { mkdirs() }
            File(srcDir, "styles.css").writeText("body { color: white; }")
            File(srcDir, "main.jsx").writeText("import React from 'react';")

            val viteHtml = "<!DOCTYPE html><html><head><title>App</title></head><body><div id=\"root\"></div><script type=\"module\" src=\"/src/main.jsx\"></script></body></html>"
            val transformed = LocalWebsiteServer.transformHtmlForBrowserPreview(viteHtml, tmpDir)

            assertTrue(transformed.contains("react@18/umd/react.production.min.js"))
            assertTrue(transformed.contains("@babel/standalone/babel.min.js"))
            assertTrue(transformed.contains("/src/styles.css"))
            assertTrue(transformed.contains("/src/main.jsx"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun transformHtmlForBrowserPreview_preservesAlreadyReadyReactOrPlainHtml() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "venom_plain_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        try {
            val readyHtml = "<!DOCTYPE html><html><head><script src=\"https://unpkg.com/@babel/standalone/babel.min.js\"></script></head><body><div id=\"root\"></div></body></html>"
            assertEquals(readyHtml, LocalWebsiteServer.transformHtmlForBrowserPreview(readyHtml, tmpDir))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
