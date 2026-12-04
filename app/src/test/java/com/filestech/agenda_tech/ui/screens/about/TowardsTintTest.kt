package com.filestech.agenda_tech.ui.screens.about

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * The fill of the thank-you note's folded hands brought to a tint — white until 2026-12-04, GOLD since (Patrice,
 * as in SMS Tech and Notes Tech) —, its relief kept as lighter and darker shades of it. The matrix is applied here
 * by hand, the way Android applies it: R' = m0·R + m1·G + m2·B + m3·A + m4, components and offset in 0-255.
 */
class TowardsTintTest {

    private val floor = 0.65f
    private val gold = Color(0xFFDAA520)

    private fun apply(tint: Color, colour: FloatArray, floor: Float = this.floor): FloatArray {
        val m = towardsTint(tint, floor).values
        val in255 = FloatArray(4) { colour[it] * 255f }
        return FloatArray(4) { row ->
            (0 until 4).sumOf { column -> (m[row * 5 + column] * in255[column]).toDouble() }.toFloat() +
                m[row * 5 + 4]
        }.map { it / 255f }.toFloatArray()
    }

    @Test
    fun `white becomes the tint itself`() {
        val r = apply(gold, floatArrayOf(1f, 1f, 1f, 1f))
        assertThat(r[0]).isWithin(EPS).of(gold.red)
        assertThat(r[1]).isWithin(EPS).of(gold.green)
        assertThat(r[2]).isWithin(EPS).of(gold.blue)
    }

    @Test
    fun `black becomes the floor's share of the tint — a darker gold, never black`() {
        val r = apply(gold, floatArrayOf(0f, 0f, 0f, 1f))
        assertThat(r[0]).isWithin(EPS).of(gold.red * floor)
        assertThat(r[1]).isWithin(EPS).of(gold.green * floor)
        assertThat(r[2]).isWithin(EPS).of(gold.blue * floor)
    }

    @Test
    fun `every pixel takes the tint's hue, and lighter stays lighter`() {
        val red = apply(gold, floatArrayOf(1f, 0f, 0f, 1f))
        assertThat(red[1] / red[0]).isWithin(EPS).of(gold.green / gold.red)
        assertThat(red[2] / red[0]).isWithin(EPS).of(gold.blue / gold.red)
        val yellow = apply(gold, floatArrayOf(1f, 0.85f, 0.3f, 1f))
        val orange = apply(gold, floatArrayOf(0.9f, 0.5f, 0.1f, 1f))
        assertThat(yellow[0]).isGreaterThan(orange[0])
    }

    @Test
    fun `white as the tint gives the former hands back — white with faint grey strokes`() {
        val white = apply(Color.White, floatArrayOf(1f, 1f, 1f, 1f), floor = 0.72f)
        for (i in 0 until 3) assertThat(white[i]).isWithin(EPS).of(1f)
        val stroke = apply(Color.White, floatArrayOf(0f, 0f, 0f, 1f), floor = 0.72f)
        for (i in 0 until 3) assertThat(stroke[i]).isWithin(EPS).of(0.72f)
    }

    @Test
    fun `alpha is kept as it is`() {
        assertThat(apply(gold, floatArrayOf(1f, 0.3f, 0.2f, 0.35f))[3]).isWithin(EPS).of(0.35f)
    }

    private companion object {
        const val EPS = 1e-3f
    }
}
