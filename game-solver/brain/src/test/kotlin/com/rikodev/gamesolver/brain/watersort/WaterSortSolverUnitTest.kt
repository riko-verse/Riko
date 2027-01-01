package com.rikodev.gamesolver.brain.watersort

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WaterSortSolverUnitTest {

    private val solver = WaterSortSolver()
    private val plugin = WaterSortPlugin()

    @Test
    fun `already solved board returns zero moves`() {
        val state = WaterSortState(
            tubes = listOf(
                listOf("red", "red", "red", "red"),
                listOf("blue", "blue", "blue", "blue"),
                emptyList()
            )
        )
        assertTrue(state.isSolved)
        val moves = solver.solve(state)
        assertNotNull(moves)
        assertEquals(0, moves.size)
    }

    @Test
    fun `solves classic mixed board and verifies every step`() {
        val initial = WaterSortState(
            tubes = listOf(
                listOf("red", "blue", "red", "blue"),
                listOf("blue", "red", "blue", "red"),
                emptyList(),
                emptyList()
            )
        )
        val text = initial.toDisplayText()
        assertTrue(text.contains("টিউব 1"))
        assertTrue(text.contains("খালি"))

        val solution = solver.solve(initial)
        assertNotNull(solution)
        assertTrue(solution.isNotEmpty())

        var current = initial
        for (move in solution) {
            val next = current.applyMove(move.fromTube, move.toTube)
            assertTrue(plugin.verify(current, move, next), "Move verification failed for $move")
            current = next
        }
        assertTrue(current.isSolved)
    }

    @Test
    fun `unsolvable board with no empty space or matching tops returns null`() {
        val deadlocked = WaterSortState(
            tubes = listOf(
                listOf("red", "red", "red", "blue"),
                listOf("blue", "blue", "blue", "red")
            )
        )
        assertNull(solver.solve(deadlocked))
    }
}
