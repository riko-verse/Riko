package com.rikodev.gamesolver.actuator

import android.accessibilityservice.GestureDescription
import android.graphics.Path
import com.rikodev.gamesolver.core.CompiledStrokeStage
import com.rikodev.gamesolver.core.GesturePixelCompiler
import com.rikodev.gamesolver.core.GestureSpec
import com.rikodev.gamesolver.core.PixelPathCommand

/**
 * GesturePixelCompiler-এর পিক্সেল কমান্ড চেইন থেকে Android GestureDescription নির্মাতা।
 * ট্যাপ, হোল্ড, সোজা ড্র্যাগ, বাঁকা ড্র্যাগ (quadTo / cubicTo), দুই-আঙুল/বহু-আঙুল এবং
 * willContinue=true -> continueStroke সম্পূর্ণ সমর্থন করে।
 */
object AndroidGestureBuilder {

    data class BuiltGestureChain(
        val initialGesture: GestureDescription,
        val followUpGestures: List<GestureDescription>
    )

    fun buildChain(
        spec: GestureSpec,
        screenWidth: Int,
        screenHeight: Int
    ): BuiltGestureChain {
        val batches = GesturePixelCompiler.compileChain(spec, screenWidth, screenHeight)
        val builtStrokesById = HashMap<Int, GestureDescription.StrokeDescription>()
        val descriptions = ArrayList<GestureDescription>(batches.size)

        for (batch in batches) {
            val builder = GestureDescription.Builder()
            for (stage in batch.strokes) {
                val path = toAndroidPath(stage)
                val parentId = stage.continuedFromStrokeId
                val strokeDesc = if (parentId == null) {
                    GestureDescription.StrokeDescription(
                        path,
                        stage.startTimeMs,
                        stage.durationMs,
                        stage.willContinue
                    )
                } else {
                    val parentStroke = builtStrokesById.getValue(parentId)
                    parentStroke.continueStroke(
                        path,
                        stage.startTimeMs,
                        stage.durationMs,
                        stage.willContinue
                    )
                }
                builtStrokesById[stage.strokeId] = strokeDesc
                builder.addStroke(strokeDesc)
            }
            descriptions.add(builder.build())
        }

        return BuiltGestureChain(
            initialGesture = descriptions.first(),
            followUpGestures = descriptions.drop(1)
        )
    }

    private fun toAndroidPath(stage: CompiledStrokeStage): Path {
        val path = Path()
        for (cmd in stage.commands) {
            when (cmd) {
                is PixelPathCommand.MoveTo -> path.moveTo(cmd.x, cmd.y)
                is PixelPathCommand.LineTo -> path.lineTo(cmd.x, cmd.y)
                is PixelPathCommand.QuadTo -> path.quadTo(cmd.cx, cmd.cy, cmd.x, cmd.y)
                is PixelPathCommand.CubicTo -> path.cubicTo(
                    cmd.c1x,
                    cmd.c1y,
                    cmd.c2x,
                    cmd.c2y,
                    cmd.x,
                    cmd.y
                )
            }
        }
        return path
    }
}
