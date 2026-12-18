package sonar.fluxnetworks;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class FluxGameTests {
    private static final SimpleEnergyHandler SINK = new SimpleEnergyHandler(77);

    static void register(IEventBus bus) {
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent e) ->
                e.registerBlock(Capabilities.Energy.BLOCK, (level, pos, state, entity, side) ->
                        side == Direction.WEST ? SINK : null, Blocks.IRON_BLOCK));
        DeferredRegister<Consumer<GameTestHelper>> functions = DeferredRegister.create(Registries.TEST_FUNCTION, FluxNetworks.ID);
        var flow = functions.register("transfer", () -> FluxGameTests::transfer);
        var access = functions.register("access", () -> FluxGameTests::access);
        var craft = functions.register("recipes", () -> FluxGameTests::recipes);
        var dimensions = functions.register("dimensions", () -> FluxGameTests::dimensions);
        var controllers = functions.register("controllers", () -> FluxGameTests::controllers);
        var protection = functions.register("protection", () -> FluxGameTests::protection);
        var protocol = functions.register("protocol", () -> FluxGameTests::protocol);
        var tools = functions.register("tools", () -> FluxGameTests::tools);
        var dust = functions.register("dust", () -> FluxGameTests::dust);
        functions.register(bus);
        bus.addListener((RegisterGameTestsEvent event) -> {
            var env = event.registerEnvironment(FluxNetworks.id("default"));
            var test = new TestData<>(env, Identifier.withDefaultNamespace("empty"), 100, 0, true);
            for (var f : List.of(flow, access, craft, dimensions, controllers, protection, protocol, tools, dust)) event.registerTest(f.getId(), new FunctionGameTestInstance(f.key(), test));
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

    private static void recipes(GameTestHelper h) {
        var level = h.getLevel();
        var manager = level.getServer().getRecipeManager();
        var battery = new ItemStack(FluxNetworks.DEVICES.get(Kind.BASIC).get());
        battery.set(FluxNetworks.ENERGY.get(), 213L);
        var settings = new Settings(12, "A", 20000, -9, false, true);
        battery.set(FluxNetworks.SETTINGS.get(), settings);
        var glass = new ItemStack(Items.GLASS_PANE);
        var input = CraftingInput.of(3, 3, List.of(battery, battery, battery, glass, ItemStack.EMPTY, glass, battery, battery, battery));
        var result = manager.getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value().assemble(input);
        h.assertTrue(result.is(FluxNetworks.DEVICES.get(Kind.HERCULEAN).get().asItem()), "Upgrade result");
        h.assertTrue(result.get(FluxNetworks.ENERGY.get()) == 1278 && settings.equals(result.get(FluxNetworks.SETTINGS.get())), "Component inheritance");
        var wipe = CraftingInput.of(1, 1, List.of(result));
        var clean = manager.getRecipeFor(RecipeType.CRAFTING, wipe, level).orElseThrow().value().assemble(wipe);
        h.assertTrue(!clean.has(FluxNetworks.SETTINGS.get()) && clean.get(FluxNetworks.ENERGY.get()) == 1278, "Wipe lost charge");
        h.succeed();
    }

    private static void controllers(GameTestHelper h) {
        BlockPos pos = new BlockPos(1,1,1);
        var block = FluxNetworks.DEVICES.get(Kind.CONTROLLER).get();
        h.setBlock(pos, block);
        h.setBlock(pos.east(), block);
        var a = h.getBlockEntity(pos, DeviceEntity.class);
        var b = h.getBlockEntity(pos.east(), DeviceEntity.class);
        var data = a.directory();
        var n = data.create(UUID.randomUUID(), "Owner", "test", 123, 0, "");
        h.assertTrue(a.configure(a.settings().withNetwork(n.id)), "First controller rejected");
        h.assertTrue(!b.configure(b.settings().withNetwork(n.id)), "Duplicate controller");
        a.setRemoved();
        h.assertTrue(n.grid.size() == 0 && n.locations.size() == 1 && !n.canJoin(b), "Unloaded controller reservation");
        a.clearRemoved();
        a.onLoad();
        h.assertTrue(n.grid.size() == 1, "Reattach failed");
        a.disconnect();
        h.assertTrue(b.configure(b.settings().withNetwork(n.id)), "Controller reservation leaked");
        data.delete(n);
        h.assertTrue(b.network == null, "Deleted network still active");
        h.succeed();
    }

    private static void dimensions(GameTestHelper h) {
        var level = h.getLevel();
        var other = Objects.requireNonNull(level.getServer().getLevel(Level.NETHER));
        var pos = new BlockPos(1,1,1);
        var remote = new BlockPos(0, 180, 0);
        var before = other.getBlockState(remote);
        h.assertTrue(before.isAir() && other.getBlockState(remote.east()).isAir(), "Test space occupied");
        h.setBlock(pos, FluxNetworks.DEVICES.get(Kind.PLUG).get());
        other.setBlockAndUpdate(remote, FluxNetworks.DEVICES.get(Kind.POINT).get().defaultBlockState());
        var a = h.getBlockEntity(pos, DeviceEntity.class);
        var b = (DeviceEntity)other.getBlockEntity(remote);
        var data = a.directory();
        var n = data.create(UUID.randomUUID(), "Owner", "test", 123, 0, "");
        try {
            b.onLoad();
            a.configure(a.settings().withNetwork(n.id));
            b.configure(b.settings().withNetwork(n.id));
            SINK.set(0);
            other.setBlockAndUpdate(remote.east(), Blocks.IRON_BLOCK.defaultBlockState());
            other.invalidateCapabilities(remote.east()); // Our synthetic sink has no block entity to signal this.
            var cap = level.getCapability(Capabilities.Energy.BLOCK, a.getBlockPos(), Direction.UP);
            try (var tx = Transaction.openRoot()) {
                cap.insert(123, tx);
                tx.commit();
            }
            n.grid.tick(1);
            h.assertTrue(SINK.getAmountAsLong() == 77 && a.port().energy == 46, "Cross-dimensional transfer " + SINK.getAmountAsLong() + " left=" + a.port().energy + " loaded=" + other.hasChunkAt(remote) + " cap=" + other.getCapability(Capabilities.Energy.BLOCK, remote.east(), Direction.WEST));
        } finally {
            data.delete(n);
            other.setBlockAndUpdate(remote, before);
            other.removeBlock(remote.east(), false);
        }
        h.succeed();
    }

    private static void dust(GameTestHelper h) {
        var level = h.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Miner"));
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, FluxNetworks.BLOCK.get());
        h.setBlock(pos.above(2), Blocks.OBSIDIAN);
        var gap = h.absolutePos(pos.above());
        level.addFreshEntity(new ItemEntity(level, gap.getX()+0.5, gap.getY(), gap.getZ()+0.5, new ItemStack(Items.REDSTONE, 7)));
        var event = new LeftClickBlock(player, gap.above(), Direction.UP, LeftClickBlock.Action.START);
        FluxEvents.crush(event);
        h.assertTrue(event.isCanceled() && level.getBlockState(gap).is(Blocks.OBSIDIAN)
                && level.getBlockState(gap.above()).isAir(), "Obsidian did not drop");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(gap.above()));
        h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(FluxNetworks.DUST.get())
                && drops.getFirst().getItem().getCount() == 7, "Flux dust amount");
        h.succeed();
    }

    private static void tools(GameTestHelper h) {
        var level = h.getLevel();
        var owner = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Builder"));
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, FluxNetworks.DEVICES.get(Kind.PLUG).get());
        h.setBlock(pos.east(), FluxNetworks.DEVICES.get(Kind.POINT).get());
        var source = h.getBlockEntity(pos, DeviceEntity.class);
        var target = h.getBlockEntity(pos.east(), DeviceEntity.class);
        var n = source.directory().create(owner.getUUID(), "Builder", "Grid", 0, Networks.PRIVATE, "");
        var settings = new Settings(n.id, "A", 50, -5, false, true);
        source.configure(settings);
        var tool = new ItemStack(FluxNetworks.TOOL.get());
        owner.setItemInHand(InteractionHand.MAIN_HAND, tool);
        Consumer<BlockPos> use = at -> FluxNetworks.TOOL.get().useOn(new UseOnContext(owner, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
        owner.setShiftKeyDown(true);
        use.accept(source.getBlockPos());
        h.assertTrue(settings.equals(tool.get(FluxNetworks.SETTINGS.get())), "Configurator copy");
        owner.setShiftKeyDown(false);
        use.accept(target.getBlockPos());
        h.assertTrue(settings.equals(target.settings()) && target.network == n, "Configurator paste");
        var input = CraftingInput.of(1, 1, List.of(tool));
        var clean = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow().value().assemble(input);
        h.assertTrue(clean.is(FluxNetworks.TOOL.get()) && !clean.has(FluxNetworks.SETTINGS.get()), "Configurator reset");
        target.force(true);
        h.assertTrue(ForcedChunkManager.hasForcedChunks(level), "Ticket missing");
        source.directory().delete(n);
        h.assertTrue(!ForcedChunkManager.hasForcedChunks(level), "Ticket leaked after deletion");
        h.succeed();
    }

    private static void protection(GameTestHelper h) {
        var level = h.getLevel();
        var owner = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Owner"));
        var guest = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Guest"));
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, FluxNetworks.DEVICES.get(Kind.POINT).get());
        var d = h.getBlockEntity(pos, DeviceEntity.class);
        var n = d.directory().create(owner.getUUID(), "Owner", "Private", 0, Networks.PRIVATE, "");
        d.configure(d.settings().withNetwork(n.id));
        java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> blocked = player -> {
            var event = new BreakBlockEvent(level, d.getBlockPos(), d.getBlockState(), player);
            FluxEvents.protect(event);
            return event.isCanceled();
        };
        h.assertTrue(!blocked.test(owner) && blocked.test(guest), "Private device unprotected");
        n.changeRole(owner.getUUID(), false, guest.getUUID(), "Guest", Networks.USER);
        h.assertTrue(!blocked.test(guest), "Member blocked");
        n.changeRole(owner.getUUID(), false, guest.getUUID(), "Guest", Networks.NONE);
        h.assertTrue(blocked.test(guest), "Revocation ignored");
        d.directory().delete(n);
        h.succeed();
    }

    private static void protocol(GameTestHelper h) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var action = new Protocol.Action(1, Protocol.Op.CREATE, 0, "主网", "example", 1, 0, 123);
            Protocol.Action.CODEC.encode(buffer, action);
            int request = buffer.readableBytes();
            h.assertTrue(action.equals(Protocol.Action.CODEC.decode(buffer)) && !buffer.isReadable(), "Action codec");
            var view = new Protocol.View(1, true, Protocol.Tab.HOME, 1, "Aurora", 123, Networks.OWNER,
                    Networks.PRIVATE, "flux_plug", "输入", 80000, -5, 12, 31, List.of(), 0, 0, "");
            Protocol.View.CODEC.encode(buffer, view);
            int snapshot = buffer.readableBytes();
            h.assertTrue(view.equals(Protocol.View.CODEC.decode(buffer)) && !buffer.isReadable(), "View codec");
            for (int length : new int[] {0, new Grid().history.length}) {
                long[] samples = new long[length];
                Arrays.fill(samples, 5000);
                var meter = new Protocol.Meter(1, 5000, 5000, 73000000, 80000000, 9000, 6, 12, -5000, 9000, samples);
                Protocol.Meter.CODEC.encode(buffer, meter);
                int bytes = buffer.readableBytes();
                var read = Protocol.Meter.CODEC.decode(buffer);
                h.assertTrue(read.sameReadings(meter)
                        && !buffer.isReadable() && bytes < 512, "Meter codec or packet budget");
                System.out.printf("Flux payload bytes: action=%d view=%d history=%d meter=%d%n", request, snapshot, length, bytes);
            }
        } finally {
            buffer.release();
        }
        h.succeed();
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
