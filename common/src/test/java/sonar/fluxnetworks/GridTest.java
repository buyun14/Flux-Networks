package sonar.fluxnetworks;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GridTest {
    static class Port extends Grid.Port {
        long sent;
        long acceptance = Long.MAX_VALUE;
        Port(Kind kind, long limit) { super(kind, limit, 2000000); }
        protected long send(long offered) {
            long amount = Math.min(offered, acceptance);
            sent += amount;
            return amount;
        }
        protected void changed() {}
    }

    @Test void priorityAndSurge() {
        Grid grid = new Grid();
        var plug = new Port(Kind.PLUG, 100);
        var first = new Port(Kind.POINT, 80);
        var second = new Port(Kind.POINT, 80);
        second.priority = 500;
        plug.energy = 200;
        grid.join(plug);
        grid.join(first);
        grid.join(second);
        grid.join(second);
        grid.tick(1);
        assertEquals(3, grid.size());
        assertEquals(80, second.sent);
        assertEquals(20, first.sent);
        first.surge = true;
        grid.invalidate();
        grid.tick(2);
        assertEquals(100, first.sent);
        assertEquals(100, second.sent);
        assertEquals(0, plug.energy);
    }

    @Test void largeValuesAndRemoval() {
        Grid grid = new Grid();
        for (int i=0; i<50000; i++) grid.join(new Port(Kind.PLUG, 10));
        var source = new Port(Kind.PLUG, 1);
        var other = new Port(Kind.PLUG, Long.MAX_VALUE);
        var sink = new Port(Kind.POINT, Long.MAX_VALUE);
        source.unlimited = true;
        source.energy = other.energy = Long.MAX_VALUE;
        grid.join(source);
        grid.join(other);
        grid.join(sink);
        grid.tick(1);
        assertEquals(Long.MAX_VALUE, sink.sent);
        assertEquals(Long.MAX_VALUE, other.energy);
        grid.leave(sink);
        grid.tick(2);
        assertEquals(Long.MAX_VALUE, other.energy);
        assertEquals(0, grid.output);
    }

    @Test void noBatteryLoops() {
        Grid grid = new Grid();
        var full = new Port(Kind.BASIC, 20000);
        var empty = new Port(Kind.BASIC, 20000);
        full.energy = full.capacity;
        grid.join(full);
        grid.join(empty);
        for (int tick=0; tick<100; tick++) grid.tick(tick);
        assertEquals(0, empty.energy);
        assertEquals(2000000, full.energy);
        var sink = new Port(Kind.POINT, 3000);
        sink.acceptance = 15;
        grid.join(sink);
        grid.tick(100);
        assertEquals(15, sink.sent);
        assertEquals(1999985, full.energy);
    }

    @Test void randomizedConservation() {
        Random random = new Random(263);
        Grid grid = new Grid();
        Port[] all = new Port[128];
        long supplied = 0;
        for (int i=0; i<all.length; i++) {
            Port p = new Port(Kind.values()[i%6], random.nextInt(12000));
            p.priority = random.nextInt(20000)-10000;
            all[i] = p;
            grid.join(p);
        }
        for (int tick=0; tick<1000; tick++) {
            for (Port p : all) {
                p.acceptance = random.nextInt(5000);
                if (p.kind == Kind.PLUG) {
                    long added = Math.min(p.room(), random.nextInt(12000));
                    supplied += added;
                    p.received += added;
                    p.energy += added;
                }
            }
            grid.wake();
            grid.tick(tick);
            long accounted = 0;
            for (Port p : all) {
                assertTrue(p.energy >= 0 && p.energy <= p.capacity);
                accounted += p.energy + p.sent;
            }
            assertEquals(supplied, accounted);
        }
    }

    @Test void passwordVerifier() {
        String encoded = Password.encode("test-password");
        assertNotEquals(encoded, Password.encode("test-password"));
        assertTrue(Password.matches("test-password", encoded));
        assertFalse(Password.matches("other", encoded));
        assertFalse(Password.matches("", ""));
    }
}
