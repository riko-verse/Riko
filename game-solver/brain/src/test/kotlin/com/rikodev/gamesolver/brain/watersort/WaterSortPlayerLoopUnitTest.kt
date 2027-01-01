package com.rikodev.gamesolver.brain.watersort

import com.rikodev.gamesolver.core.EmergencyStopController
import com.rikodev.gamesolver.core.ForegroundAppSnapshot
import com.rikodev.gamesolver.core.FrameSettler
import com.rikodev.gamesolver.core.GamePlugin
import com.rikodev.gamesolver.core.GameProfile
import com.rikodev.gamesolver.core.GesturePerformer
import com.rikodev.gamesolver.core.GesturePlan
import com.rikodev.gamesolver.core.GestureStep
import com.rikodev.gamesolver.core.Goal
import com.rikodev.gamesolver.core.MoveSink
import com.rikodev.gamesolver.core.NormalizedRect
import com.rikodev.gamesolver.core.PixelBox
import com.rikodev.gamesolver.core.PixelFrame
import com.rikodev.gamesolver.core.PlayerLoopEngine
import com.rikodev.gamesolver.core.SafetyGuard
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WaterSortPlayerLoopUnitTest {

    private val profile = GameProfile.defaultWaterSort("com.example.watersort")
    private val guard = SafetyGuard(allowedProfiles = mapOf(profile.packageName to profile))
    private val planner = WaterSortGesturePlanner()
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class PackSpec(
        @SerialName("capacity_per_tube") val capacityPerTube: Int,
        val cases: List<LevelCaseSpec>
    )

    @Serializable
    private data class LevelCaseSpec(
        val file: String,
        val theme: String,
        @SerialName("tube_boxes_xyxy") val tubeBoxesXyxy: List<List<Int>>,
        @SerialName("tubes_bottom_to_top") val tubesBottomToTop: List<List<String>>
    )

    private fun locateTestPackDir(): File {
        val candidates = listOf(
            File("../test-pack"),
            File("test-pack"),
            File("/home/hatch/workspace/game-solver-vm/test-pack")
        )
        return candidates.firstOrNull { File(it, "ground_truth.json").exists() }
            ?: error("test-pack খুঁজে পাওয়া যায়নি")
    }

    /**
     * যেকোনো WaterSortState ও থিম (dark / light / purple) থেকে ১০৮০x২৪০০ পিক্সেল ফ্রেম রেন্ডার করে।
     */
    private fun renderSyntheticBoardFrame(
        state: WaterSortState,
        boxesPx: List<PixelBox>,
        theme: String = "dark",
        width: Int = 1080,
        height: Int = 2400,
        midAnimationSplash: Boolean = false
    ): PixelFrame {
        val bg = when (theme) {
            "light" -> 0xFFEEF2F8.toInt()
            "purple" -> 0xFF261040.toInt()
            else -> 0xFF121426.toInt()
        }
        val glass = when (theme) {
            "light" -> 0xFFCDDFFE.toInt()
            "purple" -> 0xFFB2C0E5.toInt()
            else -> 0xFFAFBFE1.toInt()
        }
        val pixels = IntArray(width * height) { bg }

        fun fillRect(x1: Int, y1: Int, x2: Int, y2: Int, argb: Int) {
            val xs = x1.coerceIn(0, width - 1)
            val xe = x2.coerceIn(0, width - 1)
            val ys = y1.coerceIn(0, height - 1)
            val ye = y2.coerceIn(0, height - 1)
            for (y in ys..ye) {
                val row = y * width
                for (x in xs..xe) {
                    pixels[row + x] = argb
                }
            }
        }

        fun colorArgb(name: String): Int = when (name) {
            "red" -> 0xFFE63946.toInt()
            "blue" -> 0xFF3A86FF.toInt()
            "yellow" -> 0xFFFFD166.toInt()
            "green" -> 0xFF2EC46A.toInt()
            "purple" -> 0xFF9B5DE5.toInt()
            "orange" -> 0xFFFB8500.toInt()
            "teal" -> 0xFF00B4D8.toInt()
            "pink" -> 0xFFFF69B4.toInt()
            else -> 0xFFCCCCCC.toInt()
        }

        for (i in boxesPx.indices) {
            val b = boxesPx[i]
            fillRect(b.x1 - 4, b.y1, b.x2 + 4, b.y1 + 5, glass)
            fillRect(b.x1, b.y1, b.x1 + 5, b.y2, glass)
            fillRect(b.x2 - 5, b.y1, b.x2, b.y2, glass)
            fillRect(b.x1, b.y2 - 5, b.x2, b.y2, glass)

            val colors = state.tubes.getOrElse(i) { emptyList() }
            val slotH = b.height / state.capacity
            for (slot in colors.indices) {
                val slotFromTop = state.capacity - 1 - slot
                val sy1 = b.y1 + slotFromTop * slotH + 10
                val sy2 = b.y1 + (slotFromTop + 1) * slotH - 8
                fillRect(b.x1 + 9, sy1, b.x2 - 9, sy2, colorArgb(colors[slot]))
            }
        }

        if (midAnimationSplash) {
            fillRect(300, 990, 760, 1090, 0xFFFFD166.toInt())
        }

        return PixelFrame(width = width, height = height, pixels = pixels)
    }

    private fun standardFourTubeBoxes(): List<PixelBox> = listOf(
        PixelBox(80, 460, 250, 980),
        PixelBox(330, 460, 500, 980),
        PixelBox(580, 460, 750, 980),
        PixelBox(830, 460, 1000, 980)
    )

    private fun fastDeterministicSettler(clockHolder: LongArray = LongArray(1)): FrameSettler =
        FrameSettler(
            pollIntervalMs = 50L,
            maxWaitMs = 1_500L,
            requiredStableChecks = 2,
            sampleStepPx = 20,
            timeProviderMs = { clockHolder[0] },
            sleeper = { ms -> clockHolder[0] += ms }
        )

    @Test
    fun `completes 10 consecutive levels autonomously via MoveSink loop (Roadmap Step 2 simulation)`() = runBlocking {
        val packDir = locateTestPackDir()
        val pack = json.decodeFromString<PackSpec>(File(packDir, "ground_truth.json").readText())
        val tenLevels = pack.cases.take(10)
        assertEquals(10, tenLevels.size)

        val plugin = WaterSortPlugin(capacity = pack.capacityPerTube, profile = profile)
        var consecutiveCompletedLevels = 0
        var grandTotalMoves = 0
        val summary = StringBuilder("=== রোডম্যাপ ধাপ ২ সিমুলেশন: পরপর ১০ লেভেল প্লেয়ার লুপ ===\n")

        for ((idx, levelSpec) in tenLevels.withIndex()) {
            val boxesPx = levelSpec.tubeBoxesXyxy.map { PixelBox(it[0], it[1], it[2], it[3]) }
            var liveBoard = WaterSortState(
                tubes = levelSpec.tubesBottomToTop,
                capacity = pack.capacityPerTube,
                tubeBoxes = boxesPx.map { it.toNormalized(1080, 2400) }
            )
            var animationFramesRemaining = 0
            val stop = EmergencyStopController()

            // মূল প্ল্যানের ধারা ২ অনুযায়ী Player MoveSink (GesturePerformer) ব্যবহার করে চাল দেওয়া
            val playerMoveSink: MoveSink = GesturePerformer(
                gesturePlanner = planner,
                actuator = { plan ->
                    val dispatches = plan.steps.filterIsInstance<GestureStep.Dispatch>()
                    assertEquals(2, dispatches.size)
                    val srcPt = dispatches[0].gesture.strokes.single().startPoint
                    val dstPt = dispatches[1].gesture.strokes.single().startPoint

                    val srcIdx = boxesPx.indexOfFirst { srcPt.isInside(it.toNormalized(1080, 2400)) }
                    val dstIdx = boxesPx.indexOfFirst { dstPt.isInside(it.toNormalized(1080, 2400)) }
                    assertTrue(srcIdx >= 0 && dstIdx >= 0, "Level ${idx + 1}: ট্যাপ টিউবের বাইরে পড়েছে")

                    liveBoard = liveBoard.applyMove(srcIdx, dstIdx)
                    // প্রতি চালে অ্যানিমেশন ফ্রেম তৈরি করা যাতে FrameSettler প্রকৃতপক্ষে অপেক্ষা করে
                    animationFramesRemaining = 1
                    true
                }
            )

            val engine = PlayerLoopEngine(
                plugin = plugin,
                profile = profile,
                safetyGuard = guard,
                moveSink = playerMoveSink,
                gesturePlanner = planner,
                frameSettler = fastDeterministicSettler(),
                emergencyStop = stop
            )

            val result = engine.run(
                goal = Goal(),
                frameProvider = {
                    val anim = animationFramesRemaining > 0
                    if (animationFramesRemaining > 0) animationFramesRemaining--
                    renderSyntheticBoardFrame(
                        state = liveBoard,
                        boxesPx = boxesPx,
                        theme = levelSpec.theme,
                        midAnimationSplash = anim
                    )
                },
                foregroundAppProvider = { ForegroundAppSnapshot("com.example.watersort") }
            )

            assertIs<PlayerLoopEngine.LoopResult.Completed>(
                result,
                "Level ${idx + 1} (${levelSpec.file}) স্বয়ংক্রিয়ভাবে শেষ হয়নি: $result"
            )
            assertTrue(liveBoard.isSolved)
            consecutiveCompletedLevels++
            grandTotalMoves += result.movesExecuted
            summary.append(
                "  লেভেল %02d (%s, theme=%s): %d চালে স্বয়ংক্রিয় সমাধান সম্পন্ন\n".format(
                    idx + 1,
                    levelSpec.file,
                    levelSpec.theme,
                    result.movesExecuted
                )
            )
        }

        summary.append("=== পরপর সম্পন্ন লেভেল: $consecutiveCompletedLevels / 10 (মোট চাল: $grandTotalMoves) ===")
        println(summary.toString())
        assertEquals(10, consecutiveCompletedLevels)
    }

    @Test
    fun `recomputes after 2 missed taps and recovers when 3rd tap succeeds`() = runBlocking {
        val boxesPx = standardFourTubeBoxes()
        var liveBoard = WaterSortState(
            tubes = listOf(
                listOf("red", "red", "red"),
                listOf("red"),
                emptyList(),
                emptyList()
            ),
            capacity = 4,
            tubeBoxes = boxesPx.map { it.toNormalized(1080, 2400) }
        )

        var tapCalls = 0
        val playerSink: MoveSink = GesturePerformer(
            gesturePlanner = planner,
            actuator = { plan ->
                tapCalls++
                if (tapCalls >= 3) {
                    val dispatches = plan.steps.filterIsInstance<GestureStep.Dispatch>()
                    val srcPt = dispatches[0].gesture.strokes.single().startPoint
                    val dstPt = dispatches[1].gesture.strokes.single().startPoint
                    val srcIdx = boxesPx.indexOfFirst { srcPt.isInside(it.toNormalized(1080, 2400)) }
                    val dstIdx = boxesPx.indexOfFirst { dstPt.isInside(it.toNormalized(1080, 2400)) }
                    liveBoard = liveBoard.applyMove(srcIdx, dstIdx)
                }
                true
            }
        )

        val engine = PlayerLoopEngine(
            plugin = WaterSortPlugin(profile = profile),
            profile = profile,
            safetyGuard = guard,
            moveSink = playerSink,
            gesturePlanner = planner,
            frameSettler = fastDeterministicSettler(),
            emergencyStop = EmergencyStopController()
        )

        val result = engine.run(
            frameProvider = { renderSyntheticBoardFrame(liveBoard, boxesPx) },
            foregroundAppProvider = { ForegroundAppSnapshot("com.example.watersort") }
        )

        assertIs<PlayerLoopEngine.LoopResult.Completed>(result)
        assertEquals(3, tapCalls)
        assertEquals(1, result.movesExecuted)
    }

    @Test
    fun `halts immediately after 3 consecutive failed verifications without 4th tap`() = runBlocking {
        val boxesPx = standardFourTubeBoxes()
        val stuckBoard = WaterSortState(
            tubes = listOf(
                listOf("red", "red", "red"),
                listOf("red"),
                emptyList(),
                emptyList()
            ),
            capacity = 4,
            tubeBoxes = boxesPx.map { it.toNormalized(1080, 2400) }
        )

        var tapCalls = 0
        val engine = PlayerLoopEngine(
            plugin = WaterSortPlugin(profile = profile),
            profile = profile,
            safetyGuard = guard,
            moveSink = GesturePerformer(gesturePlanner = planner, actuator = { tapCalls++; true }),
            gesturePlanner = planner,
            frameSettler = fastDeterministicSettler(),
            emergencyStop = EmergencyStopController(),
            maxConsecutiveFailures = 3
        )

        val result = engine.run(
            frameProvider = { renderSyntheticBoardFrame(stuckBoard, boxesPx) },
            foregroundAppProvider = { ForegroundAppSnapshot("com.example.watersort") }
        )

        assertIs<PlayerLoopEngine.LoopResult.Halted>(result)
        val reason = assertIs<PlayerLoopEngine.HaltReason.ConsecutiveFailuresExceeded>(result.reason)
        assertEquals(3, reason.failureCount)
        assertEquals(3, tapCalls)
    }

    @Test
    fun `never taps when board is uncertain initially or becomes uncertain after a move`() = runBlocking {
        var tapCalls = 0
        val blackFrame = PixelFrame(1080, 2400, IntArray(1080 * 2400) { 0xFF101218.toInt() })

        val engine = PlayerLoopEngine(
            plugin = WaterSortPlugin(profile = profile),
            profile = profile,
            safetyGuard = guard,
            moveSink = GesturePerformer(gesturePlanner = planner, actuator = { tapCalls++; true }),
            gesturePlanner = planner,
            frameSettler = fastDeterministicSettler(),
            emergencyStop = EmergencyStopController()
        )

        val res1 = engine.run(
            frameProvider = { blackFrame },
            foregroundAppProvider = { ForegroundAppSnapshot("com.example.watersort") }
        )
        assertIs<PlayerLoopEngine.HaltReason.UncertainBoard>((res1 as PlayerLoopEngine.LoopResult.Halted).reason)
        assertEquals(0, tapCalls)

        val boxesPx = standardFourTubeBoxes()
        val twoMoveBoard = WaterSortState(
            tubes = listOf(
                listOf("red", "blue", "red", "blue"),
                listOf("blue", "red", "blue", "red"),
                emptyList(),
                emptyList()
            ),
            capacity = 4,
            tubeBoxes = boxesPx.map { it.toNormalized(1080, 2400) }
        )
        var showPopup = false
        val engine2 = PlayerLoopEngine(
            plugin = WaterSortPlugin(profile = profile),
            profile = profile,
            safetyGuard = guard,
            moveSink = GesturePerformer(
                gesturePlanner = planner,
                actuator = {
                    tapCalls++
                    showPopup = true
                    true
                }
            ),
            gesturePlanner = planner,
            frameSettler = fastDeterministicSettler(),
            emergencyStop = EmergencyStopController()
        )
        val res2 = engine2.run(
            frameProvider = {
                if (showPopup) blackFrame else renderSyntheticBoardFrame(twoMoveBoard, boxesPx)
            },
            foregroundAppProvider = { ForegroundAppSnapshot("com.example.watersort") }
        )
        assertIs<PlayerLoopEngine.HaltReason.UncertainBoard>((res2 as PlayerLoopEngine.LoopResult.Halted).reason)
        assertEquals(1, tapCalls)
    }

    @Test
    fun `stops immediately on foreground app change payment screen out-of-board move or emergency stop`() = runBlocking {
        val boxesPx = standardFourTubeBoxes()
        val board = WaterSortState(
            tubes = listOf(
                listOf("red", "red", "red"),
                listOf("red"),
                emptyList(),
                emptyList()
            ),
            capacity = 4,
            tubeBoxes = boxesPx.map { it.toNormalized(1080, 2400) }
        )

        var tapCalls = 0
        val engineAppChanged = PlayerLoopEngine(
            plugin = WaterSortPlugin(profile = profile),
            profile = profile,
            safetyGuard = guard,
            moveSink = GesturePerformer(gesturePlanner = planner, actuator = { tapCalls++; true }),
            gesturePlanner = planner,
            frameSettler = fastDeterministicSettler(),
            emergencyStop = EmergencyStopController()
        )
        val rApp = engineAppChanged.run(
            frameProvider = { renderSyntheticBoardFrame(board, boxesPx) },
            foregroundAppProvider = { ForegroundAppSnapshot("com.whatsapp") }
        )
        assertIs<PlayerLoopEngine.HaltReason.SafetyBlocked>((rApp as PlayerLoopEngine.LoopResult.Halted).reason)
        assertEquals(0, tapCalls)

        val rPay = engineAppChanged.run(
            frameProvider = { renderSyntheticBoardFrame(board, boxesPx) },
            foregroundAppProvider = {
                ForegroundAppSnapshot("com.example.watersort", "com.android.billingclient.api.ProxyBillingActivity")
            }
        )
        assertIs<PlayerLoopEngine.HaltReason.SafetyBlocked>((rPay as PlayerLoopEngine.LoopResult.Halted).reason)
        assertEquals(0, tapCalls)

        val badBoxPlugin = object : GamePlugin<WaterSortState> {
            override fun perceive(frame: PixelFrame): WaterSortState = board
            override fun solve(state: WaterSortState, goal: Goal) = listOf(
                WaterSortMove(
                    fromTube = 0,
                    toTube = 1,
                    color = "red",
                    units = 1,
                    sourceRegion = NormalizedRect(0.20f, 0.30f, 0.10f, 0.20f),
                    targetRegion = NormalizedRect(0.50f, 0.85f, 0.15f, 0.10f)
                )
            )
            override fun verify(before: WaterSortState, move: com.rikodev.gamesolver.core.Move, after: WaterSortState) = true
        }
        val engineBadCoord = PlayerLoopEngine(
            plugin = badBoxPlugin,
            profile = profile,
            safetyGuard = guard,
            moveSink = GesturePerformer(gesturePlanner = planner, actuator = { tapCalls++; true }),
            gesturePlanner = planner,
            frameSettler = fastDeterministicSettler(),
            emergencyStop = EmergencyStopController()
        )
        val rCoord = engineBadCoord.run(
            frameProvider = { renderSyntheticBoardFrame(board, boxesPx) },
            foregroundAppProvider = { ForegroundAppSnapshot("com.example.watersort") }
        )
        assertIs<PlayerLoopEngine.HaltReason.SafetyBlocked>((rCoord as PlayerLoopEngine.LoopResult.Halted).reason)
        assertEquals(0, tapCalls)

        val stop = EmergencyStopController()
        val engineStop = PlayerLoopEngine(
            plugin = WaterSortPlugin(profile = profile),
            profile = profile,
            safetyGuard = guard,
            moveSink = GesturePerformer(
                gesturePlanner = planner,
                actuator = {
                    tapCalls++
                    stop.trigger("জরুরি স্টপ!")
                    true
                }
            ),
            gesturePlanner = planner,
            frameSettler = fastDeterministicSettler(),
            emergencyStop = stop
        )
        val rStop = engineStop.run(
            frameProvider = { renderSyntheticBoardFrame(board, boxesPx) },
            foregroundAppProvider = { ForegroundAppSnapshot("com.example.watersort") }
        )
        assertIs<PlayerLoopEngine.HaltReason.EmergencyStopped>((rStop as PlayerLoopEngine.LoopResult.Halted).reason)
        assertEquals(1, tapCalls)
    }
}
