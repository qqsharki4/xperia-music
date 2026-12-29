package icu.xperia.music.plugins;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

public class HookTest {
    static class Box {
        final int value;
        Box(int value) { this.value = value; }
        int plus(int n) { return value + n; }
        static String join(String a, long b, double c) { return a + b + c; }
        void fail() throws IOException { throw new IOException("исходная"); }
        private boolean hidden() { return false; }
    }

    @Test public void available() { assertTrue(Hook.available()); }

    @Test public void changesArgumentsAndResult() throws Exception {
        Hook h = Hook.install(Box.class.getDeclaredMethod("plus", int.class), c -> {
            assertEquals(5, ((Box) c.self).value);
            c.args[0] = 10;
            return 100L + (Integer) c.proceed(); // из Python приходит Long
        });
        assertEquals(115, new Box(5).plus(1));
        assertTrue(h.remove());
        assertEquals(6, new Box(5).plus(1));
    }

    @Test public void staticMethod() throws Exception {
        Hook h = Hook.install(Box.class.getDeclaredMethod("join", String.class, long.class, double.class), c -> { assertNull(c.self); return c.proceed() + "!"; });
        assertEquals("a71.5!", Box.join("a", 7, 1.5));
        h.remove();
    }

    @Test public void privateMethodAndConstructor() throws Exception {
        Hook a = Hook.install(Box.class.getDeclaredMethod("hidden"), c -> true);
        Hook b = Hook.install(Box.class.getDeclaredConstructor(int.class), c -> { c.args[0] = 42; return c.proceed(); });
        assertEquals(42, new Box(1).value);
        assertTrue(new Box(1).hidden());
        a.remove(); b.remove();
        assertEquals(1, new Box(1).value);
    }

    @Test public void exceptionStaysTheSame() throws Exception {
        Hook h = Hook.install(Box.class.getDeclaredMethod("fail"), Hook.Call::proceed);
        try { new Box(1).fail(); fail(); } catch (IOException e) { assertEquals("исходная", e.getMessage()); }
        h.remove();
    }

    @Test public void systemMethod() throws Exception {
        Hook h = Hook.install(android.text.TextUtils.class.getDeclaredMethod("isEmpty", CharSequence.class), c -> "x".equals(c.args[0]) ? true : c.proceed());
        assertTrue(android.text.TextUtils.isEmpty("x"));
        assertFalse(android.text.TextUtils.isEmpty("y"));
        h.remove();
        assertFalse(android.text.TextUtils.isEmpty("x"));
    }

    @Test public void survivesGcAndThreads() throws Exception {
        AtomicInteger seen = new AtomicInteger();
        Hook h = Hook.install(Box.class.getDeclaredMethod("plus", int.class), c -> { seen.incrementAndGet(); return c.proceed(); });
        Thread[] all = new Thread[8];
        AtomicInteger wrong = new AtomicInteger();
        for (int t = 0; t < all.length; t++) {
            all[t] = new Thread(() -> { for (int i = 0; i < 20000; i++) { if (new Box(i).plus(1) != i + 1) wrong.incrementAndGet(); if (i % 5000 == 0) System.gc(); } });
            all[t].start();
        }
        for (Thread t : all) t.join();
        assertEquals(0, wrong.get());
        assertEquals(160000, seen.get());
        h.remove();
    }
}
