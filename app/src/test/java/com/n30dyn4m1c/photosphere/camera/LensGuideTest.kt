package com.n30dyn4m1c.photosphere.camera

import org.junit.Assert.*
import org.junit.Test

class LensGuideTest {
    @Test fun correctionsAreInScreenCoordinates() {
        assertEquals(LensMove.Left, LensMove.from(-.08f, .01f, 0f, 11))
        assertEquals(LensMove.Right, LensMove.from(.08f, .01f, 0f, 11))
        assertEquals(LensMove.Up, LensMove.from(.03f, -.07f, 0f, 11))
        assertEquals(LensMove.Down, LensMove.from(.01f, .07f, 0f, 11))
        assertEquals(LensMove.Back, LensMove.from(0f, 0f, .1f, 18))
        assertEquals(LensMove.Forward, LensMove.from(0f, 0f, -.1f, 18))
    }

    @Test fun sparseAndAmbiguousEstimatesNeverBlock() {
        assertNull(LensMove.from(.12f, 0f, 0f, 7))
        assertNull(LensMove.from(0f, 0f, .11f, 13))
        assertNull(LensMove.from(.01f, .01f, .01f, 40))
        assertNull(LensMove.from(Float.NaN, .1f, 0f, 40))
        assertNull(LensMove.from(.35f, .1f, 0f, 40))
    }

    @Test fun twoFreshReadingsMustAgreeOnDirectionAndTarget() {
        val gate = LensConsensus()
        val a = LensAdvice(1, LensMove.Up, 50)
        assertNull(gate.accept(a))
        assertNull(gate.accept(a.copy(index = 2, at = 180)))
        assertNull(gate.accept(a.copy(at = 310)))
        assertNull(gate.accept(a.copy(at = 440, move = LensMove.Left)))
        assertNull(gate.accept(a.copy(at = 570)))
        val confirmed = a.copy(at = 710)
        assertEquals(confirmed, gate.accept(confirmed))
        assertFalse(confirmed.valid(2, 720))
        assertFalse(confirmed.valid(1, 1500))
        assertNull(gate.accept(a.copy(at = 1500)))
        assertNull(gate.accept(null))
        assertNull(gate.accept(a.copy(at = 1650)))
    }
}
