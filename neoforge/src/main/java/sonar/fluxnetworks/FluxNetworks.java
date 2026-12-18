package sonar.fluxnetworks;

import com.mojang.serialization.Codec;
import java.util.*;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.*;

@Mod(FluxNetworks.ID)
public final class FluxNetworks {
    public static final String ID = "fluxnetworks";
    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, ID);
    static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, ID);
    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    static final Map<Kind, DeferredBlock<DeviceBlock>> DEVICES = new EnumMap<>(Kind.class);
    static final Map<Kind, DeferredHolder<BlockEntityType<?>, BlockEntityType<DeviceEntity>>> ENTITIES = new EnumMap<>(Kind.class);

    static final DeferredHolder<DataComponentType<?>, DataComponentType<Settings>> SETTINGS =
            COMPONENTS.register("device_config", () -> DataComponentType.<Settings>builder().persistent(Settings.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodec(Settings.CODEC)).build());
    static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> ENERGY =
            COMPONENTS.register("stored_energy", () -> DataComponentType.<Long>builder().persistent(net.minecraft.util.ExtraCodecs.NON_NEGATIVE_LONG)
                    .networkSynchronized(ByteBufCodecs.VAR_LONG).build());

    static final DeferredBlock<Block> BLOCK = BLOCKS.registerSimpleBlock("flux_block", FluxNetworks::metal);
    static final DeferredItem<Item> DUST = ITEMS.registerSimpleItem("flux_dust");
    static final DeferredItem<Item> CORE = ITEMS.registerSimpleItem("flux_core");
    static final DeferredItem<Configurator> TOOL = ITEMS.registerItem("flux_configurator", Configurator::new);
    static final DeferredItem<Configurator> ADMIN = ITEMS.registerItem("admin_configurator", Configurator::new);

    static final TicketController TICKETS = new TicketController(id("device"), (level, helper) -> {
        for (var pos : helper.getBlockTickets().keySet()) {
            if (!Config.CHUNKS.get() || !(level.getBlockEntity(pos) instanceof DeviceEntity d) || !d.forced ||
                    !Networks.get(level.getServer()).all.containsKey(d.networkId)) helper.removeAllTickets(pos);
        }
    });

    private static BlockBehaviour.Properties metal(BlockBehaviour.Properties p) {
        return p.sound(SoundType.METAL).strength(1, 1000);
    }

    public FluxNetworks(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SYNCED, Config.SPEC);
        if (Boolean.getBoolean("fluxnetworks.tests")) FluxGameTests.register(bus);
        ITEMS.registerSimpleBlockItem(BLOCK);
        for (Kind k : Kind.values()) {
            DeferredBlock<DeviceBlock> b = BLOCKS.registerBlock(k.id,
                    p -> k.connector() ? new DeviceBlock.Connector(p, k) : new DeviceBlock(p, k),
                    p -> metal(p).noOcclusion());
            DEVICES.put(k, b);
            ITEMS.registerSimpleBlockItem(b);
            ENTITIES.put(k, TYPES.register(k.id, () -> new BlockEntityType<>(DeviceEntity::new, b.get())));
        }
        RECIPES.register("flux_storage_recipe", () -> DeviceRecipe.UPGRADE);
        RECIPES.register("config_wipe_recipe", () -> DeviceRecipe.WIPE);
        TABS.register(ID, () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.fluxnetworks"))
                .icon(() -> new ItemStack(DEVICES.get(Kind.CONTROLLER).get()))
                .displayItems((params, output) -> ITEMS.getEntries().forEach(i -> output.accept(i.get()))).build());
        for (var registry : List.of(BLOCKS, ITEMS, TYPES, COMPONENTS, RECIPES, TABS)) registry.register(bus);
        bus.addListener((RegisterTicketControllersEvent e) -> e.register(TICKETS));
        bus.addListener((RegisterCapabilitiesEvent e) -> {
            var type = ENTITIES.get(Kind.PLUG).get();
            e.registerBlockEntity(Capabilities.Energy.BLOCK, type, (d, side) -> d.inlet);
            e.registerBlockEntity(LongEnergy.BLOCK, type, (d, side) -> d.inlet);
        });
        bus.addListener(Terminals::register);
        bus.addListener((net.neoforged.fml.event.lifecycle.InterModEnqueueEvent e) -> {
            if (net.neoforged.fml.ModList.get().isLoaded("theoneprobe"))
                net.neoforged.fml.InterModComms.sendTo("theoneprobe", "getTheOneProbe", () -> new ProbeIntegration());
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            var server = e.getServer();
            Networks.get(server).all.values().forEach(n -> n.grid.tick(server.getTickCount()));
            Terminals.tick(server);
        });
        NeoForge.EVENT_BUS.addListener(FluxEvents::crush);
        NeoForge.EVENT_BUS.addListener(FluxEvents::protect);
        NeoForge.EVENT_BUS.addListener(FluxEvents::commands);
        NeoForge.EVENT_BUS.addListener(Terminals::stop);
    }
}
