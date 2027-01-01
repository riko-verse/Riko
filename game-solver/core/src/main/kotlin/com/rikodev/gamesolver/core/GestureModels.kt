package com.rikodev.gamesolver.core

import kotlin.math.roundToInt

/**
 * প্ল্যানের ধারা ৬ অনুযায়ী সব ধরনের জেসচারের প্ল্যাটফর্ম-নিরপেক্ষ মডেল ও পিক্সেল কম্পাইলার।
 * - ট্যাপ = খুব ছোট stroke
 * - হোল্ড = এক বিন্দুতে লম্বা stroke
 * - বাঁকা ড্র্যাগ = Path.quadTo / cubicTo
 * - ট্যাপ-হোল্ড তারপর টান = willContinue = true, পরে continueStroke
 * - দুই আঙুল = একই gesture-এ দুই stroke
 * - AOSP সীমা: এক gesture-এ সর্বোচ্চ ২০টি stroke এবং ৬০,০০০ ms স্থায়িত্ব
 * - ডিটেকশন এড়ানোর (detection evasion / random jitter) কোনো ফিচার নেই।
 */
sealed interface PathSegmentSpec {
    val endPoint: NormalizedPoint

    data class LineTo(
        override val endPoint: NormalizedPoint
    ) : PathSegmentSpec

    data class QuadTo(
        val controlPoint: NormalizedPoint,
        override val endPoint: NormalizedPoint
    ) : PathSegmentSpec

    data class CubicTo(
        val controlPoint1: NormalizedPoint,
        val controlPoint2: NormalizedPoint,
        override val endPoint: NormalizedPoint
    ) : PathSegmentSpec
}

data class StrokeSpec(
    val startPoint: NormalizedPoint,
    val segments: List<PathSegmentSpec> = emptyList(),
    val startTimeMs: Long = 0L,
    val durationMs: Long,
    val willContinue: Boolean = false,
    val continuation: StrokeSpec? = null
) {
    init {
        require(startTimeMs >= 0L) { "startTimeMs ঋণাত্মক হতে পারবে না: $startTimeMs" }
        require(durationMs in 1L..GestureSpec.MAX_GESTURE_DURATION_MS) {
            "durationMs অবশ্যই 1..${GestureSpec.MAX_GESTURE_DURATION_MS} এর মধ্যে হতে হবে: $durationMs"
        }
        if (continuation != null) {
            require(willContinue) { "continuation থাকলে প্রথম stroke-এ willContinue=true হতে হবে" }
        }
        require(totalChainDurationMs() <= GestureSpec.MAX_GESTURE_DURATION_MS) {
            "continueStroke চেইনের মোট সময় ${GestureSpec.MAX_GESTURE_DURATION_MS}ms অতিক্রম করেছে"
        }
    }

    fun totalChainDurationMs(): Long =
        startTimeMs + durationMs + (continuation?.totalChainDurationMs() ?: 0L)

    fun allControlAndEndPoints(): List<NormalizedPoint> {
        val pts = ArrayList<NormalizedPoint>()
        pts.add(startPoint)
        for (seg in segments) {
            when (seg) {
                is PathSegmentSpec.LineTo -> pts.add(seg.endPoint)
                is PathSegmentSpec.QuadTo -> {
                    pts.add(seg.controlPoint)
                    pts.add(seg.endPoint)
                }
                is PathSegmentSpec.CubicTo -> {
                    pts.add(seg.controlPoint1)
                    pts.add(seg.controlPoint2)
                    pts.add(seg.endPoint)
                }
            }
        }
        continuation?.let { pts.addAll(it.allControlAndEndPoints()) }
        return pts
    }
}

/**
 * একটি একক dispatchGesture কলের বর্ণনা (১ থেকে ২০টি সমান্তরাল stroke)।
 */
data class GestureSpec(
    val strokes: List<StrokeSpec>
) {
    init {
        require(strokes.isNotEmpty()) { "অন্তত ১টি stroke থাকতে হবে" }
        require(strokes.size <= MAX_STROKES) {
            "AOSP সীমা অনুযায়ী এক জেসচারে সর্বোচ্চ $MAX_STROKES টি stroke দেওয়া যায় (দেওয়া হয়েছে ${strokes.size})"
        }
        val totalEndMs = strokes.maxOf { it.totalChainDurationMs() }
        require(totalEndMs <= MAX_GESTURE_DURATION_MS) {
            "AOSP সীমা অনুযায়ী মোট সময় সর্বোচ্চ ${MAX_GESTURE_DURATION_MS}ms হতে পারে (দেওয়া হয়েছে ${totalEndMs}ms)"
        }
    }

    fun allPoints(): List<NormalizedPoint> =
        strokes.flatMap { it.allControlAndEndPoints() }

    companion object {
        const val MAX_STROKES = 20
        const val MAX_GESTURE_DURATION_MS = 60_000L
        const val DEFAULT_TAP_DURATION_MS = 45L
        const val DEFAULT_INTER_TAP_DELAY_MS = 140L

        /** ট্যাপ: এক বিন্দুতে খুব ছোট stroke। */
        fun tap(
            point: NormalizedPoint,
            durationMs: Long = DEFAULT_TAP_DURATION_MS
        ): GestureSpec = GestureSpec(
            strokes = listOf(
                StrokeSpec(
                    startPoint = point,
                    segments = emptyList(),
                    startTimeMs = 0L,
                    durationMs = durationMs
                )
            )
        )

        /** হোল্ড: এক বিন্দুতে লম্বা stroke। */
        fun hold(
            point: NormalizedPoint,
            durationMs: Long = 550L
        ): GestureSpec = GestureSpec(
            strokes = listOf(
                StrokeSpec(
                    startPoint = point,
                    segments = emptyList(),
                    startTimeMs = 0L,
                    durationMs = durationMs
                )
            )
        )

        /** সোজা ড্র্যাগ। */
        fun drag(
            from: NormalizedPoint,
            to: NormalizedPoint,
            durationMs: Long = 220L
        ): GestureSpec = GestureSpec(
            strokes = listOf(
                StrokeSpec(
                    startPoint = from,
                    segments = listOf(PathSegmentSpec.LineTo(to)),
                    startTimeMs = 0L,
                    durationMs = durationMs
                )
            )
        )

        /** বাঁকা ড্র্যাগ (Path.quadTo)। */
        fun curvedQuadDrag(
            from: NormalizedPoint,
            control: NormalizedPoint,
            to: NormalizedPoint,
            durationMs: Long = 260L
        ): GestureSpec = GestureSpec(
            strokes = listOf(
                StrokeSpec(
                    startPoint = from,
                    segments = listOf(PathSegmentSpec.QuadTo(control, to)),
                    startTimeMs = 0L,
                    durationMs = durationMs
                )
            )
        )

        /** বাঁকা ড্র্যাগ (Path.cubicTo)। */
        fun curvedCubicDrag(
            from: NormalizedPoint,
            control1: NormalizedPoint,
            control2: NormalizedPoint,
            to: NormalizedPoint,
            durationMs: Long = 300L
        ): GestureSpec = GestureSpec(
            strokes = listOf(
                StrokeSpec(
                    startPoint = from,
                    segments = listOf(PathSegmentSpec.CubicTo(control1, control2, to)),
                    startTimeMs = 0L,
                    durationMs = durationMs
                )
            )
        )

        /** ট্যাপ-হোল্ড তারপর টান (willContinue = true, পরে continueStroke)। */
        fun holdThenDrag(
            holdPoint: NormalizedPoint,
            dragTo: NormalizedPoint,
            holdDurationMs: Long = 350L,
            dragDurationMs: Long = 240L
        ): GestureSpec = GestureSpec(
            strokes = listOf(
                StrokeSpec(
                    startPoint = holdPoint,
                    segments = emptyList(),
                    startTimeMs = 0L,
                    durationMs = holdDurationMs,
                    willContinue = true,
                    continuation = StrokeSpec(
                        startPoint = holdPoint,
                        segments = listOf(PathSegmentSpec.LineTo(dragTo)),
                        startTimeMs = 0L,
                        durationMs = dragDurationMs,
                        willContinue = false
                    )
                )
            )
        )

        /** দুই আঙুল: একই জেসচারে দুইটি সমান্তরাল stroke। */
        fun twoFinger(
            firstFinger: StrokeSpec,
            secondFinger: StrokeSpec
        ): GestureSpec = GestureSpec(
            strokes = listOf(firstFinger, secondFinger)
        )

        /** বহু-আঙুল (সর্বোচ্চ ২০টি সমান্তরাল stroke)। */
        fun multiFinger(strokes: List<StrokeSpec>): GestureSpec =
            GestureSpec(strokes = strokes)
    }
}

/**
 * JVM ইউনিট টেস্ট ও Android Path নির্মাণের অভিন্ন পিক্সেল-পাথ কমান্ড।
 */
sealed interface PixelPathCommand {
    data class MoveTo(val x: Float, val y: Float) : PixelPathCommand
    data class LineTo(val x: Float, val y: Float) : PixelPathCommand
    data class QuadTo(val cx: Float, val cy: Float, val x: Float, val y: Float) : PixelPathCommand
    data class CubicTo(
        val c1x: Float,
        val c1y: Float,
        val c2x: Float,
        val c2y: Float,
        val x: Float,
        val y: Float
    ) : PixelPathCommand
}

data class CompiledStrokeStage(
    val strokeId: Int,
    val continuedFromStrokeId: Int?,
    val commands: List<PixelPathCommand>,
    val startTimeMs: Long,
    val durationMs: Long,
    val willContinue: Boolean
)

data class CompiledGestureBatch(
    val strokes: List<CompiledStrokeStage>
)

/**
 * শতাংশ স্থানাঙ্কের GestureSpec থেকে পিক্সেল স্থানাঙ্কের dispatch ব্যাচ চেইন কম্পাইলার
 * (যেমন holdThenDrag-এ ১ম ব্যাচে willContinue=true এবং ২য় ব্যাচে continuedFromStrokeId সহ continueStroke)।
 */
object GesturePixelCompiler {

    fun compileChain(
        spec: GestureSpec,
        screenWidth: Int,
        screenHeight: Int
    ): List<CompiledGestureBatch> {
        require(screenWidth > 0 && screenHeight > 0) {
            "স্ক্রিনের মাপ ধনাত্মক হতে হবে: ${screenWidth}x${screenHeight}"
        }
        require(spec.strokes.size in 1..GestureSpec.MAX_STROKES) {
            "stroke সংখ্যা সীমার বাইরে: ${spec.strokes.size}"
        }

        var nextId = 0
        val batches = ArrayList<CompiledGestureBatch>()

        data class Pending(val parentId: Int?, val spec: StrokeSpec)
        var currentWave = spec.strokes.map { Pending(parentId = null, spec = it) }

        while (currentWave.isNotEmpty()) {
            val compiledStrokes = ArrayList<CompiledStrokeStage>(currentWave.size)
            val nextWave = ArrayList<Pending>()

            for (item in currentWave) {
                val id = nextId++
                compiledStrokes.add(
                    CompiledStrokeStage(
                        strokeId = id,
                        continuedFromStrokeId = item.parentId,
                        commands = compilePathCommands(item.spec, screenWidth, screenHeight),
                        startTimeMs = item.spec.startTimeMs,
                        durationMs = item.spec.durationMs,
                        willContinue = item.spec.willContinue
                    )
                )
                item.spec.continuation?.let { cont ->
                    nextWave.add(Pending(parentId = id, spec = cont))
                }
            }

            batches.add(CompiledGestureBatch(compiledStrokes))
            currentWave = nextWave
        }

        return batches
    }

    private fun compilePathCommands(
        stroke: StrokeSpec,
        screenWidth: Int,
        screenHeight: Int
    ): List<PixelPathCommand> {
        val cmds = ArrayList<PixelPathCommand>(stroke.segments.size + 2)
        val sx = toPx(stroke.startPoint.x, screenWidth)
        val sy = toPx(stroke.startPoint.y, screenHeight)
        cmds.add(PixelPathCommand.MoveTo(sx, sy))

        if (stroke.segments.isEmpty()) {
            cmds.add(PixelPathCommand.LineTo(sx, sy))
            return cmds
        }

        for (seg in stroke.segments) {
            when (seg) {
                is PathSegmentSpec.LineTo -> cmds.add(
                    PixelPathCommand.LineTo(
                        toPx(seg.endPoint.x, screenWidth),
                        toPx(seg.endPoint.y, screenHeight)
                    )
                )

                is PathSegmentSpec.QuadTo -> cmds.add(
                    PixelPathCommand.QuadTo(
                        toPx(seg.controlPoint.x, screenWidth),
                        toPx(seg.controlPoint.y, screenHeight),
                        toPx(seg.endPoint.x, screenWidth),
                        toPx(seg.endPoint.y, screenHeight)
                    )
                )

                is PathSegmentSpec.CubicTo -> cmds.add(
                    PixelPathCommand.CubicTo(
                        toPx(seg.controlPoint1.x, screenWidth),
                        toPx(seg.controlPoint1.y, screenHeight),
                        toPx(seg.controlPoint2.x, screenWidth),
                        toPx(seg.controlPoint2.y, screenHeight),
                        toPx(seg.endPoint.x, screenWidth),
                        toPx(seg.endPoint.y, screenHeight)
                    )
                )
            }
        }
        return cmds
    }

    private fun toPx(normalized: Float, dimension: Int): Float =
        (normalized * dimension.toFloat()).roundToInt().toFloat()
            .coerceIn(0f, (dimension - 1).coerceAtLeast(0).toFloat())
}

sealed interface GestureStep {
    data class Dispatch(val gesture: GestureSpec) : GestureStep
    data class Pause(val durationMs: Long) : GestureStep {
        init {
            require(durationMs >= 0L) { "Pause ঋণাত্মক হতে পারবে না" }
        }
    }
}

data class GesturePlan(
    val steps: List<GestureStep>,
    val descriptionBn: String = ""
) {
    init {
        require(steps.any { it is GestureStep.Dispatch }) {
            "GesturePlan-এ অন্তত একটি Dispatch ধাপ থাকতে হবে"
        }
    }

    fun allDispatchedPoints(): List<NormalizedPoint> =
        steps.filterIsInstance<GestureStep.Dispatch>()
            .flatMap { it.gesture.allPoints() }
}

fun interface MoveGesturePlanner {
    fun plan(move: Move): GesturePlan?
}

fun interface GestureActuator {
    suspend fun execute(plan: GesturePlan): Boolean
}

class GestureDispatchException(val reasonBn: String) : RuntimeException(reasonBn)

/**
 * মূল প্ল্যানের ধারা ২ অনুযায়ী Player মোডের MoveSink ইমপ্লিমেন্টেশন (GesturePerformer):
 * কোচ মোডের CoachOverlayController যেমন MoveSink ইমপ্লিমেন্ট করে হিন্ট আঁকে,
 * এই GesturePerformer তেমনি MoveSink ইমপ্লিমেন্ট করে জেসচার চালায় (সব ৫ ধরনের জেসচার সমর্থনসহ)।
 */
open class GesturePerformer(
    private val gesturePlanner: MoveGesturePlanner,
    private val actuator: GestureActuator,
    private val screenWidthProvider: () -> Int = { 1080 },
    private val screenHeightProvider: () -> Int = { 2400 }
) : MoveSink, GestureActuator {

    var lastDispatchedSuccess: Boolean = false
        private set

    fun compilePlanToPixels(plan: GesturePlan): List<List<CompiledGestureBatch>> {
        val w = screenWidthProvider()
        val h = screenHeightProvider()
        return plan.steps
            .filterIsInstance<GestureStep.Dispatch>()
            .map { GesturePixelCompiler.compileChain(it.gesture, w, h) }
    }

    override suspend fun execute(plan: GesturePlan): Boolean {
        // পাঠানোর আগে পিক্সেল চেইন কম্পাইল করে AOSP ও মাপ বৈধতা নিশ্চিত করা
        compilePlanToPixels(plan)
        val ok = actuator.execute(plan)
        lastDispatchedSuccess = ok
        return ok
    }

    override suspend fun apply(move: Move) {
        val plan = gesturePlanner.plan(move)
            ?: throw GestureDispatchException("চালের স্ক্রিন স্থানাঙ্ক পাওয়া যায়নি")
        val ok = execute(plan)
        if (!ok) {
            throw GestureDispatchException("জেসচার পাঠানো ব্যর্থ হয়েছে")
        }
    }
}
