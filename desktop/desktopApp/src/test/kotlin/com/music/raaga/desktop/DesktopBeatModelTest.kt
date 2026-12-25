package com.music.raaga.desktop

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.music.raaga.playback.smart.BeatTracker
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Whether the Beat This! */
class DesktopBeatModelTest {

    @Test
    fun `the beat model loads in this build`() {
        DesktopAnalysisRuntime.ensureStarted()
        if (!DesktopAnalysisRuntime.available) {
            println("analysis library unavailable — skipping")
            return
        }
        val model = File(DesktopAnalysisRuntime.modelPath(BeatTracker.MODEL_ASSET))
        assertTrue(model.isFile && model.length() > 0, "the model was not unpacked")

        val outcome = runCatching {
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            OrtEnvironment.getEnvironment().createSession(model.absolutePath, options).use { session ->
                session.inputNames.first()
            }
        }
        val failure = outcome.exceptionOrNull()
        failure?.let { println("beat model load failed: ${it.message}") }
        val isIntelMac = System.getProperty("os.name").contains("Mac", ignoreCase = true) &&
            System.getProperty("os.arch").lowercase() !in setOf("aarch64", "arm64")
        if (isIntelMac && failure?.message?.contains("ConvInteger", ignoreCase = true) == true) {
            println("Intel macOS uses onnxruntime 1.23.2 (last osx-x64 release), which lacks ConvInteger(10); BeatTracker degrades cleanly — skipping")
            return
        }
        assertTrue(
            outcome.isSuccess,
            "the beat model would not load, so Automix has no meter: ${failure?.message}",
        )
    }
}
