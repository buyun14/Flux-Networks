package sonar.fluxnetworks;

import net.neoforged.neoforge.common.ModConfigSpec;

final class Config {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    static final ModConfigSpec.BooleanValue CHUNKS = B.define("enableChunkLoading", true);
    static final ModConfigSpec.BooleanValue DUST = B.define("enableFluxRecipe", true);
    static final ModConfigSpec.BooleanValue SUPER = B.define("enableSuperAdmin", true);
    static final ModConfigSpec.IntValue MAX = B.defineInRange("maximumPerPlayer", 5, -1, Integer.MAX_VALUE);
    static final ModConfigSpec.LongValue LIMIT = value("defaultLimit", 800000);
    static final ModConfigSpec.LongValue[] CAPACITY = {value("basicCapacity", 2000000),
            value("herculeanCapacity", 16000000), value("gargantuanCapacity", 128000000)};
    static final ModConfigSpec.LongValue[] RATE = {value("basicTransfer", 20000),
            value("herculeanTransfer", 120000), value("gargantuanTransfer", 720000)};
    static final ModConfigSpec SPEC = B.build();

    private static ModConfigSpec.LongValue value(String key, long initial) {
        return B.defineInRange(key, initial, 0L, Long.MAX_VALUE);
    }

    static long capacity(Kind kind) { return kind.storage() ? CAPACITY[kind.ordinal()-3].get() : 0; }
    static long rate(Kind kind) { return kind.storage() ? RATE[kind.ordinal()-3].get() : LIMIT.get(); }
}
