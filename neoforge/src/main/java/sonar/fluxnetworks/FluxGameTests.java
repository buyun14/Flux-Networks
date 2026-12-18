package sonar.fluxnetworks;

import com.mojang.serialization.JsonOps;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class FluxGameTests {
    static void register(IEventBus bus) {
        DeferredRegister<Consumer<GameTestHelper>> functions = DeferredRegister.create(Registries.TEST_FUNCTION, FluxNetworks.ID);
        var flow = functions.register("transfer", () -> FluxGameTests::transfer);
        var access = functions.register("access", () -> FluxGameTests::access);
        functions.register(bus);
        bus.addListener((RegisterGameTestsEvent event) -> {
            var env = event.registerEnvironment(FluxNetworks.id("default"));
            var test = new TestData<>(env, Identifier.withDefaultNamespace("empty"), 100, 0, true);
            for (var f : List.of(flow, access)) event.registerTest(f.getId(), new FunctionGameTestInstance(f.getKey(), test));
        });
    }

    private static void transfer(GameTestHelper h) {
        BlockPos a = new BlockPos(1,1,1), b = a.east();
        h.setBlock(a, FluxNetworks.DEVICES.get(Kind.PLUG).get());
        h.setBlock(b, FluxNetworks.DEVICES.get(Kind.BASIC).get());
        h.runAfterDelay(2, () -> {
            var plug = h.getBlockEntity(a, DeviceEntity.class);
            var storage = h.getBlockEntity(b, DeviceEntity.class);
            var data = plug.directory();
            var n = data.create(UUID.randomUUID(), "Test", "test", 0xff1234, 0, "");
            plug.configure(plug.settings().withNetwork(n.id));
            storage.configure(storage.settings().withNetwork(n.id));
            try (var tx = Transaction.openRoot()) {
                h.assertTrue(plug.inlet.insert(500, tx) == 500, "Input refused");
            }
            h.assertTrue(plug.port().energy == 0 && plug.port().received == 0, "Rollback failed");
            try (var tx = Transaction.openRoot()) {
                plug.inlet.insert(50000, tx);
                tx.commit();
            }
            n.grid.tick(1);
            h.assertTrue(storage.port().energy == 20000 && plug.port().energy == 30000, "Transfer limit");
            var drops = Block.getDrops(storage.getBlockState(), h.getLevel(), storage.getBlockPos(), storage);
            h.assertTrue(drops.size() == 1 && drops.getFirst().getOrDefault(FluxNetworks.ENERGY.get(), 0L) == 20000L, "Battery drop");
            h.setBlock(b, Blocks.AIR);
            h.assertTrue(n.locations.size() == 1 && n.grid.size() == 1, "Stale battery");
            data.delete(n);
            h.succeed();
        });
    }

    private static void access(GameTestHelper h) {
        var data = new Networks();
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        var n = data.create(owner, "Owner", "test", 123, Networks.PRIVATE, "");
        h.assertTrue(n.role(other) == Networks.NONE, "Private access");
        h.assertTrue(!n.changeRole(other, false, owner, "Owner", 0), "Owner removal");
        h.assertTrue(n.changeRole(owner, false, other, "Other", Networks.ADMIN), "Promotion");
        h.assertTrue(!n.changeRole(other, false, UUID.randomUUID(), "Third", Networks.OWNER), "Privilege escalation");
        data.wireless.put(other, new Networks.Wireless(n.id, 31));
        var json = Networks.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        var restored = Networks.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        h.assertTrue(restored.all.get(n.id).role(other) == Networks.ADMIN && restored.wireless.get(other).slots() == 31, "Save roundtrip");
        h.succeed();
    }
}
