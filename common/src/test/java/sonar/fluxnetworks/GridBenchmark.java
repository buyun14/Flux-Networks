package sonar.fluxnetworks;

import java.lang.management.ManagementFactory;
import java.util.Locale;

public final class GridBenchmark {
    public static void main(String[] args) {
        var bean = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        for (int count : new int[]{100,1000,5000}) {
            for (boolean active : new boolean[]{false,true}) {
                Grid grid = new Grid();
                for (int i=0; i<count; i++) {
                    var p = new GridTest.Port(i%2 == 0 ? Kind.PLUG : Kind.POINT, 100);
                    if (active && p.kind == Kind.PLUG) p.energy = 1000000000;
                    grid.join(p);
                }
                for (int i=0;i<3000;i++) grid.tick(i);
                long bytes = bean.getCurrentThreadAllocatedBytes();
                long start = System.nanoTime();
                for (int i=0;i<10000;i++) grid.tick(i);
                long elapsed = System.nanoTime()-start;
                long allocated = bean.getCurrentThreadAllocatedBytes()-bytes;
                if (grid.output != (active ? count*50L : 0)) throw new AssertionError();
                System.out.printf(Locale.ROOT, "%d %s %.3f us/t %.2f B/t%n", count,
                        active?"active":"idle", elapsed/1e7, allocated/10000.0);
            }
        }
    }
}
