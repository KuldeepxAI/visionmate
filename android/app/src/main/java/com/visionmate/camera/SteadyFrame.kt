package com.visionmate.camera

import kotlin.math.abs

/** Compare a sparse brightness grid, without retaining camera frames. */
internal enum class ViewCheck { DARK, BRIGHT, MOVING, STEADY, UNAVAILABLE }

internal class SteadyFrame {
    private var previous: IntArray? = null
    private var steadyPairs = 0

    fun check(grid: IntArray): ViewCheck {
        val stable = accept(grid)
        return when {
            grid.isEmpty() -> ViewCheck.UNAVAILABLE
            grid.average() < 32 -> ViewCheck.DARK
            grid.average() > 235 -> ViewCheck.BRIGHT
            stable -> ViewCheck.STEADY
            else -> ViewCheck.MOVING
        }
    }

    fun accept(grid: IntArray): Boolean {
        val last = previous
        previous = grid
        if (last == null || grid.isEmpty() || last.size != grid.size ||
            grid.indices.sumOf { abs(grid[it] - last[it]) } > 10 * grid.size
        ) {
            steadyPairs = 0
            return false
        }
        return ++steadyPairs >= 2
    }
}
