package io.github.ttsuru.echomuse.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlassBoxTest {
    @Test fun mapsTheCardOntoTheSnapshot() {
        // The talk card at x 500, y 22 (440x436) on a 960x480 room, in a 96x48 snapshot.
        assertEquals(GlassBox(50, 2, 94, 45), glassBox(500, 22, 440f, 436f, 960, 480, 96, 48))
    }

    @Test fun clampsAtTheEdges() {
        assertEquals(GlassBox(0, 0, 10, 48), glassBox(-50, -10, 150f, 600f, 960, 480, 96, 48))
    }

    @Test fun offTheRoomHasNoGlass() {
        assertNull(glassBox(1000, 0, 200f, 100f, 960, 480, 96, 48))
    }
}
