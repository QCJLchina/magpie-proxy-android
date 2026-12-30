package com.magpie.proxy.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class WindowLayoutTest {
    @Test public void portraitCutoutsAndGestureBar() {
        for (int height : new int[]{640, 720, 780, 800, 840}) {
            for (int notch : new int[]{24, 36, 52}) {
                WindowLayout w = new WindowLayout(360, height, 1, 1, 0, notch, 0, 32);
                assertEquals(notch, w.top);
                assertEquals(32, w.bottom);
                assertTrue(w.labels);
                assertEquals(0, w.left + w.right);
            }
        }
    }

    @Test public void landscapeCentersInsideAsymmetricSafeArea() {
        WindowLayout a = new WindowLayout(1800, 720, 2, 1, 120, 48, 0, 48);
        WindowLayout b = new WindowLayout(1800, 720, 2, 1, 0, 48, 120, 48);
        assertEquals(240, a.left);
        assertEquals(120, a.right);
        assertEquals(a.left, b.right);
        assertEquals(a.right, b.left);
        assertFalse(a.labels);
        assertFalse(a.subtitle);
    }

    @Test public void splitScreenAndKeyboardUseRemainingHeight() {
        WindowLayout full = new WindowLayout(412, 800, 1, 1, 0, 40, 0, 24);
        WindowLayout ime = new WindowLayout(412, 800, 1, 1, 0, 40, 0, 360);
        assertTrue(full.subtitle);
        assertTrue(ime.shortWindow);
        assertFalse(ime.subtitle);
        assertTrue(new WindowLayout(280, 600, 1, 1, 0, 0, 0, 0).compact);
        assertFalse(new WindowLayout(360, 800, 1, 1.5f, 0, 0, 0, 0).labels);
    }
}
