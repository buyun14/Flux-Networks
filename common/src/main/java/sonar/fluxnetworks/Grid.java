package sonar.fluxnetworks;

import java.util.*;

/** Server-thread scheduler. The platform only has to provide sinks and persistence callbacks. */
public final class Grid {
    public abstract static class Port {
        public final Kind kind;
        public long energy, received, flow;
        public long limit, capacity;
        public int priority;
        public boolean surge, unlimited;
        private long available;

        protected Port(Kind kind, long limit, long capacity) {
            this.kind = kind;
            this.limit = limit;
            this.capacity = capacity;
        }

        public long rate() { return unlimited ? Long.MAX_VALUE : limit; }
        public long room() {
            return Math.max(0, Math.min(rate() - received, rate() - energy));
        }
        private int order() {
            return (surge ? 10000 : priority) - (kind.storage() ? 100000 : 0);
        }

        /** Return the amount actually committed, never a simulation. */
        protected abstract long send(long offer);
        protected abstract void changed();
    }

    private final Set<Port> ports = new LinkedHashSet<>();
    private final List<Port> sources = new ArrayList<>(), sinks = new ArrayList<>();
    private boolean reorder = true;
    private int sleep;
    public long input, output, storage, capacity, buffer;
    public final long[] history = new long[48];
    public int cursor, micros;
    private long nanos, peak;
    public long averageIn, averageOut;
    private double windowIn, windowOut;
    private int samples;

    public void join(Port port) { if (ports.add(port)) invalidate(); }
    public void leave(Port port) { if (ports.remove(port)) invalidate(); }
    public void invalidate() { reorder = true; wake(); }
    public void wake() { sleep = 0; }
    public int size() { return ports.size(); }

    private void rebuild() {
        sources.clear();
        sinks.clear();
        for (Port port : ports) {
            if (port.kind == Kind.PLUG || port.kind.storage()) sources.add(port);
            if (port.kind != Kind.PLUG) sinks.add(port);
        }
        var byPriority = Comparator.comparingInt(Port::order).reversed();
        sources.sort(byPriority);
        sinks.sort(byPriority);
        reorder = false;
    }

    public static long sum(long a, long b) {
        return Math.min(Long.MAX_VALUE - a, b) + a;
    }

    public void tick(int time) {
        long start = System.nanoTime();
        if (reorder) rebuild();
        input = output = 0;
        if (sleep > 0) sleep--;
        else transfer();
        windowIn += input;
        windowOut += output;
        samples++;
        peak = Math.max(peak, Math.max(input, output));
        nanos += System.nanoTime() - start;
        if (time % 20 == 0) {
            averageIn = (long)(windowIn / samples);
            averageOut = (long)(windowOut / samples);
            windowIn = windowOut = 0;
            samples = 0;
            history[cursor] = peak;
            cursor = (cursor + 1) % history.length;
            micros = (int) (nanos / 20000);
            peak = nanos = 0;
        }
    }

    private void transfer() {
        long supply = 0, fromPlugs = 0;
        for (int i = 0; i < sources.size(); i++) {
            Port p = sources.get(i);
            p.flow = p.received;
            input = sum(input, p.received);
            p.received = 0;
            p.available = Math.min(p.energy, p.rate());
            supply = sum(supply, p.available);
            if (p.kind == Kind.PLUG) fromPlugs = supply;
        }
        int index = 0;
        boolean moved = false;
        for (int i = 0; i < sinks.size(); i++) {
            Port p = sinks.get(i);
            if (!p.kind.storage()) p.flow = 0;
            long offer = Math.min(p.rate(), supply);
            if (p.kind.storage()) {
                // Never circulate power between batteries or charge one that just discharged.
                offer = p.flow < 0 ? 0 : Math.min(Math.min(offer, fromPlugs), p.capacity - p.energy);
            }
            if (offer <= 0) continue;
            long used = p.kind.storage() ? offer : p.send(offer);
            if (used <= 0) continue;
            if (used > offer) throw new IllegalStateException("Sink exceeded offer");
            if (p.kind.storage()) {
                p.energy += used;
                p.flow = used;
                p.changed();
            } else {
                p.flow = -used;
                output = sum(output, used);
            }
            moved = true;
            supply -= used;
            while (used > 0) {
                Port src = sources.get(index);
                long take = Math.min(src.available, used);
                if (take > 0) {
                    src.energy -= take;
                    src.available -= take;
                    used -= take;
                    if (src.kind.storage()) src.flow -= take;
                    else fromPlugs -= take;
                    src.changed();
                }
                if (src.available == 0) index++;
            }
        }
        storage = capacity = buffer = 0;
        for (int i = 0; i < sources.size(); i++) {
            Port p = sources.get(i);
            if (p.kind.storage()) {
                storage = sum(storage, p.energy);
                capacity = sum(capacity, p.capacity);
            } else buffer = sum(buffer, p.energy);
        }
        if (!moved && input == 0) sleep = 7;
    }
}
