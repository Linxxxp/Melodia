package com.lin0721.linmusic.feature.player.ui

import java.lang.management.ManagementFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 离线 JVM 基准：验证逐帧采样复用 holder/数组后数值不变，并实测分配字节与耗时的前后差异
class LyricFrameScratchBenchmarkTest {

    private val timing = EmphasisTimingModel(
        amount = 0.8f,
        blur = 0.5f,
        durationMs = 1200.0,
        floatDurationMs = 1680.0,
        wordDelayMs = 0.0,
        spacingMs = 24.0,
        anchorCharCount = 8
    )

    private fun legacyEmphasis(elapsedMs: Double, index: Int): EmphasisSampleModel {
        val out = EmphasisSampleModel()
        return emphasisSample(elapsedMs, timing, index, 8, out)
    }

    @Test
    fun emphasisSampleIntoMatchesAllocatingPath() {
        val into = EmphasisSampleModel()
        val times = doubleArrayOf(-10.0, 0.0, 16.0, 120.0, 500.0, 1199.0, 3000.0)
        for (t in times) {
            for (i in 0 until 8) {
                val expected = legacyEmphasis(t, i)
                val actual = emphasisSample(t, timing, i, 8, into)
                assertEquals(expected.scale, actual.scale, 0f)
                assertEquals(expected.translateXEm, actual.translateXEm, 0f)
                assertEquals(expected.translateYEm, actual.translateYEm, 0f)
                assertEquals(expected.glowRadiusEm, actual.glowRadiusEm, 0f)
                assertEquals(expected.glowAlpha, actual.glowAlpha, 0f)
                assertEquals(expected.floatYEm, actual.floatYEm, 0f)
                assertEquals(expected.radiusFraction, actual.radiusFraction, 0f)
            }
        }
    }

    @Test
    fun scratchReuseReducesPerFrameAllocation() {
        val frames = 10_000
        val glyphs = 8
        val escape = arrayOfNulls<EmphasisSampleModel>(64)
        var cursor = 0

        fun runAllocating(): Long {
            var checksum = 0f
            repeat(frames) { frame ->
                val elapsed = frame * 16.0
                for (index in 0 until glyphs) {
                    val glow = legacyEmphasis(elapsed, index)
                    escape[cursor++ and 63] = glow
                    checksum += glow.glowAlpha
                    val body = legacyEmphasis(elapsed, index)
                    escape[cursor++ and 63] = body
                    checksum += body.scale
                }
            }
            if (checksum == Float.NEGATIVE_INFINITY) error("unreachable")
            return cursor.toLong()
        }

        val holder = EmphasisSampleModel()
        fun runReusing(): Long {
            var checksum = 0f
            repeat(frames) { frame ->
                val elapsed = frame * 16.0
                for (index in 0 until glyphs) {
                    val glow = emphasisSample(elapsed, timing, index, 8, holder)
                    checksum += glow.glowAlpha
                    val body = emphasisSample(elapsed, timing, index, 8, holder)
                    checksum += body.scale
                }
            }
            if (checksum == Float.NEGATIVE_INFINITY) error("unreachable")
            return cursor.toLong()
        }

        // 预热 JIT
        repeat(3) {
            runAllocating()
            runReusing()
        }

        val bean = ManagementFactory.getThreadMXBean()
        val allocInterface = Class.forName("com.sun.management.ThreadMXBean")
        val allocMethod = allocInterface.getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val threadId = Thread.currentThread().id
        fun allocated() = allocMethod.invoke(bean, threadId) as Long

        val allocBefore = allocated()
        val t0 = System.nanoTime()
        runAllocating()
        val timeBeforeNs = System.nanoTime() - t0
        val bytesBefore = allocated() - allocBefore

        val allocAfter = allocated()
        val t1 = System.nanoTime()
        runReusing()
        val timeAfterNs = System.nanoTime() - t1
        val bytesAfter = allocated() - allocAfter

        println(
            "LYRIC_BENCH emphasis frames=$frames glyphs=$glyphs " +
                "beforeBytes=$bytesBefore beforeMs=${timeBeforeNs / 1_000_000.0} " +
                "afterBytes=$bytesAfter afterMs=${timeAfterNs / 1_000_000.0}"
        )
        assertTrue("reuse path should allocate less", bytesAfter < bytesBefore)
    }

    @Test
    fun sweepAndLineBufferReuseReducesPerFrameAllocation() {
        val track = SweepTrack(
            listOf(
                SweepStep(0.0, 1000.0, 0f, 100f),
                SweepStep(1000.0, 2000.0, 100f, 100f)
            )
        )
        val frames = 20_000
        val escapeSample = arrayOfNulls<SweepSample>(64)
        val escapeLine = arrayOfNulls<FloatArray>(64)
        var cursor = 0

        fun runBefore() {
            repeat(frames) { frame ->
                val sample = SweepSample()
                track.sampleInto(frame.toLong(), sample)
                escapeSample[cursor and 63] = sample
                val lineLeft = FloatArray(1)
                lineLeft[0] = -frame.toFloat()
                escapeLine[cursor and 63] = lineLeft
                cursor++
            }
        }

        val sample = SweepSample()
        val lineLeft = FloatArray(1)
        fun runAfter() {
            repeat(frames) { frame ->
                track.sampleInto(frame.toLong(), sample)
                if (sample.distance < 0f) error("unreachable")
                lineLeft[0] = -frame.toFloat()
                if (lineLeft[0] == Float.NaN) error("unreachable")
            }
        }

        repeat(3) { runBefore(); runAfter() }
        val bean = ManagementFactory.getThreadMXBean()
        val allocInterface = Class.forName("com.sun.management.ThreadMXBean")
        val allocMethod = allocInterface.getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val threadId = Thread.currentThread().id
        fun allocated() = allocMethod.invoke(bean, threadId) as Long

        val allocBefore = allocated()
        val t0 = System.nanoTime()
        runBefore()
        val timeBeforeNs = System.nanoTime() - t0
        val bytesBefore = allocated() - allocBefore

        val allocAfter = allocated()
        val t1 = System.nanoTime()
        runAfter()
        val timeAfterNs = System.nanoTime() - t1
        val bytesAfter = allocated() - allocAfter

        println(
            "LYRIC_BENCH sweep+line frames=$frames " +
                "beforeBytes=$bytesBefore beforeMs=${timeBeforeNs / 1_000_000.0} " +
                "afterBytes=$bytesAfter afterMs=${timeAfterNs / 1_000_000.0}"
        )
        assertTrue("reuse path should allocate less", bytesAfter < bytesBefore)
    }
}
