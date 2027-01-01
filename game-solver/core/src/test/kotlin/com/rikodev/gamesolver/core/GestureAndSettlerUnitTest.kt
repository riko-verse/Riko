package com.rikodev.gamesolver.core

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GestureAndSettlerUnitTest {

    private val profile = GameProfile.defaultWaterSort("com.example.watersort")
    private val guard = SafetyGuard(allowedProfiles = mapOf(profile.packageName to profile))

    private data class GenericTestMove(
        val planToUse: GesturePlan,
        override val sourcePoint: NormalizedPoint? = NormalizedPoint(0.25f, 0.35f),
        override val targetPoint: NormalizedPoint? = NormalizedPoint(0.65f, 0.45f),
        override val sourceRegion: NormalizedRect? = null,
        override val targetRegion: NormalizedRect? = null,
        override val descriptionBn: String = "টেস্ট জেসচার চাল",
        override val explanationBn: String = "জেসচার যাচাই"
    ) : Move

    @Test
    fun `GesturePerformer MoveSink compiles and executes all 5 plan section 6 gesture types`() = runBlocking {
        val executedPlans = ArrayList<GesturePlan>()
        val performer = GesturePerformer(
            gesturePlanner = { move -> (move as? GenericTestMove)?.planToUse },
            actuator = { plan ->
                executedPlans.add(plan)
                true
            },
            screenWidthProvider = { 1000 },
            screenHeightProvider = { 2000 }
        )
        val moveSink: MoveSink = performer

        val p1 = NormalizedPoint(0.20f, 0.30f) // (200, 600)
        val p2 = NormalizedPoint(0.70f, 0.50f) // (700, 1000)
        val c1 = NormalizedPoint(0.45f, 0.25f) // (450, 500)
        val c2 = NormalizedPoint(0.55f, 0.40f) // (550, 800)

        // ১. ট্যাপ = খুব ছোট stroke
        val tapSpec = GestureSpec.tap(p1, durationMs = 45L)
        val tapBatches = GesturePixelCompiler.compileChain(tapSpec, 1000, 2000)
        assertEquals(1, tapBatches.size)
        val tapStroke = tapBatches.single().strokes.single()
        assertEquals(45L, tapStroke.durationMs)
        assertFalse(tapStroke.willContinue)
        assertEquals(
            listOf(PixelPathCommand.MoveTo(200f, 600f), PixelPathCommand.LineTo(200f, 600f)),
            tapStroke.commands
        )
        moveSink.apply(GenericTestMove(GesturePlan(listOf(GestureStep.Dispatch(tapSpec)))))

        // ২. হোল্ড = এক বিন্দুতে লম্বা stroke
        val holdSpec = GestureSpec.hold(p1, durationMs = 650L)
        val holdStroke = GesturePixelCompiler.compileChain(holdSpec, 1000, 2000).single().strokes.single()
        assertEquals(650L, holdStroke.durationMs)
        assertEquals(
            listOf(PixelPathCommand.MoveTo(200f, 600f), PixelPathCommand.LineTo(200f, 600f)),
            holdStroke.commands
        )
        moveSink.apply(GenericTestMove(GesturePlan(listOf(GestureStep.Dispatch(holdSpec)))))

        // ৩. বাঁকা ড্র্যাগ = Path.quadTo এবং Path.cubicTo
        val quadSpec = GestureSpec.curvedQuadDrag(p1, c1, p2, durationMs = 260L)
        val quadCmds = GesturePixelCompiler.compileChain(quadSpec, 1000, 2000).single().strokes.single().commands
        assertIs<PixelPathCommand.MoveTo>(quadCmds[0])
        assertEquals(PixelPathCommand.QuadTo(450f, 500f, 700f, 1000f), quadCmds[1])
        moveSink.apply(GenericTestMove(GesturePlan(listOf(GestureStep.Dispatch(quadSpec)))))

        val cubicSpec = GestureSpec.curvedCubicDrag(p1, c1, c2, p2, durationMs = 300L)
        val cubicCmds = GesturePixelCompiler.compileChain(cubicSpec, 1000, 2000).single().strokes.single().commands
        assertEquals(PixelPathCommand.CubicTo(450f, 500f, 550f, 800f, 700f, 1000f), cubicCmds[1])
        moveSink.apply(GenericTestMove(GesturePlan(listOf(GestureStep.Dispatch(cubicSpec)))))

        // ৪. ট্যাপ-হোল্ড তারপর টান = willContinue=true, পরে continueStroke
        val holdThenDragSpec = GestureSpec.holdThenDrag(p1, p2, holdDurationMs = 350L, dragDurationMs = 240L)
        val chainBatches = GesturePixelCompiler.compileChain(holdThenDragSpec, 1000, 2000)
        assertEquals(2, chainBatches.size, "holdThenDrag-এ ২টি ক্রমিক ব্যাচ (initial + continueStroke) থাকতে হবে")
        val stage0 = chainBatches[0].strokes.single()
        val stage1 = chainBatches[1].strokes.single()
        assertNull(stage0.continuedFromStrokeId)
        assertTrue(stage0.willContinue)
        assertEquals(stage0.strokeId, stage1.continuedFromStrokeId)
        assertFalse(stage1.willContinue)
        assertEquals(
            listOf(PixelPathCommand.MoveTo(200f, 600f), PixelPathCommand.LineTo(700f, 1000f)),
            stage1.commands
        )
        moveSink.apply(GenericTestMove(GesturePlan(listOf(GestureStep.Dispatch(holdThenDragSpec)))))

        // ৫. দুই আঙুল = একই gesture-এ দুই stroke
        val twoFingerSpec = GestureSpec.twoFinger(
            firstFinger = StrokeSpec(startPoint = p1, segments = listOf(PathSegmentSpec.LineTo(c1)), durationMs = 200L),
            secondFinger = StrokeSpec(startPoint = p2, segments = listOf(PathSegmentSpec.LineTo(c2)), durationMs = 200L)
        )
        val twoFingerBatch = GesturePixelCompiler.compileChain(twoFingerSpec, 1000, 2000).single()
        assertEquals(2, twoFingerBatch.strokes.size)
        moveSink.apply(GenericTestMove(GesturePlan(listOf(GestureStep.Dispatch(twoFingerSpec)))))

        assertEquals(6, executedPlans.size)
        assertNotNull(performer.lastDispatchedSuccess)
        assertTrue(performer.lastDispatchedSuccess)
    }

    @Test
    fun `enforces AOSP max 20 strokes and max 60 second duration including continueStroke chains`() {
        val pt = NormalizedPoint(0.3f, 0.4f)

        // ২০টি stroke বৈধ, ২১টি অবৈধ
        val twentyStrokes = GestureSpec.multiFinger(List(20) { StrokeSpec(startPoint = pt, durationMs = 50L) })
        assertEquals(20, twentyStrokes.strokes.size)

        assertFailsWith<IllegalArgumentException> {
            GestureSpec.multiFinger(List(21) { StrokeSpec(startPoint = pt, durationMs = 50L) })
        }

        // একক stroke > ৬০ সেকেন্ড অবৈধ
        assertFailsWith<IllegalArgumentException> {
            GestureSpec.hold(pt, durationMs = 60_001L)
        }

        // continueStroke মিলিয়ে মোট সময় > ৬০ সেকেন্ড (35s + 30s = 65s) অবৈধ
        assertFailsWith<IllegalArgumentException> {
            GestureSpec.holdThenDrag(
                holdPoint = pt,
                dragTo = NormalizedPoint(0.5f, 0.5f),
                holdDurationMs = 35_000L,
                dragDurationMs = 30_000L
            )
        }
    }

    @Test
    fun `blocks payment window hints and curved gesture points entering blocked zones`() {
        assertIs<SafetyGuard.Decision.Blocked>(
            guard.checkSessionAllowed(
                foregroundPackage = "com.example.watersort",
                windowClassOrTitle = "com.android.billingclient.api.ProxyBillingActivity"
            )
        )

        val unsafeCurve = GesturePlan(
            steps = listOf(
                GestureStep.Dispatch(
                    GestureSpec.curvedQuadDrag(
                        from = NormalizedPoint(0.25f, 0.30f),
                        control = NormalizedPoint(0.50f, 0.05f),
                        to = NormalizedPoint(0.75f, 0.30f)
                    )
                )
            )
        )
        assertIs<SafetyGuard.Decision.Blocked>(
            guard.checkGesturePlanAllowed("com.example.watersort", unsafeCurve)
        )
    }

    @Test
    fun `throttles demand frame sampling and settler polling to protect battery and temperature`() = runBlocking {
        // খুব ছোট (< 40ms) টাইট লুপ বিরতি প্রত্যাখ্যান করতে হবে
        assertFailsWith<IllegalArgumentException> {
            FrameSettler(pollIntervalMs = 5L)
        }

        var fakeClockMs = 0L
        val dummyFrame = PixelFrame(width = 80, height = 160, pixels = IntArray(80 * 160) { 0xFF182238.toInt() })
        val throttledSource = DemandThrottledFrameSource(
            minIntervalMs = 150L,
            timeProviderMs = { fakeClockMs },
            rawFrameProducer = { dummyFrame }
        )

        // ১ সেকেন্ডে প্রতি 16ms পরপর ৬০ বার ফ্রেম চাইলেও শুধুমাত্র থ্রটল বিরতিতে (~৭ বার) আসল ফ্রেম নেবে
        repeat(60) {
            throttledSource.requestFrame()
            fakeClockMs += 16L
        }
        assertTrue(throttledSource.rawProducerReads in 6..8, "Expected ~7 reads, got ${throttledSource.rawProducerReads}")
        assertTrue(throttledSource.throttledSkips >= 52)
    }

    @Test
    fun `frame settler waits for animation to stop and aborts immediately on emergency stop`() = runBlocking {
        var fakeClockMs = 0L
        val settler = FrameSettler(
            pollIntervalMs = 50L,
            maxWaitMs = 1_000L,
            requiredStableChecks = 2,
            sampleStepPx = 4,
            timeProviderMs = { fakeClockMs },
            sleeper = { ms -> fakeClockMs += ms }
        )

        fun solidFrame(argb: Int): PixelFrame =
            PixelFrame(width = 80, height = 160, pixels = IntArray(80 * 160) { argb })

        val sequence = ArrayDeque(
            listOf(
                solidFrame(0xFF203040.toInt()),
                solidFrame(0xFF507090.toInt()),
                solidFrame(0xFF903020.toInt()),
                solidFrame(0xFF182238.toInt()),
                solidFrame(0xFF182238.toInt()),
                solidFrame(0xFF182238.toInt())
            )
        )

        val result = settler.awaitSettled(
            boardRect = profile.board,
            initialSettleMs = 200L,
            frameProvider = { if (sequence.size > 1) sequence.removeFirst() else sequence.first() },
            shouldAbort = { false }
        )
        assertIs<FrameSettler.SettleResult.Settled>(result)
        assertEquals(0xFF182238.toInt(), result.frame.getArgb(40, 80))

        val stop = EmergencyStopController()
        fakeClockMs = 0L
        val abortSettler = FrameSettler(
            pollIntervalMs = 50L,
            maxWaitMs = 2_000L,
            timeProviderMs = { fakeClockMs },
            sleeper = { ms ->
                fakeClockMs += ms
                if (fakeClockMs >= 100L) stop.trigger("স্টপ")
            }
        )
        val aborted = abortSettler.awaitSettled(
            boardRect = profile.board,
            initialSettleMs = 600L,
            frameProvider = { solidFrame(0xFF182238.toInt()) },
            shouldAbort = { stop.isStopped }
        )
        assertIs<FrameSettler.SettleResult.Aborted>(aborted)
        assertTrue(fakeClockMs <= 150L)
    }
}
