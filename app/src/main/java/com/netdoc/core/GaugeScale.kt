package com.netdoc.core

/** Picks the top of the speedometer so the needle has room but the dial isn't mostly empty. */
object GaugeScale {
    private val steps = listOf(50.0, 100.0, 250.0, 500.0, 1000.0, 2500.0, 5000.0)

    /** Smallest step that fits [value] with headroom; never shrinks below [current] so the dial doesn't jump backward. */
    fun scaleFor(value: Double, current: Double): Double {
        val need = value * 1.15
        val step = steps.firstOrNull { it >= need } ?: steps.last()
        return maxOf(step, current)
    }
}
