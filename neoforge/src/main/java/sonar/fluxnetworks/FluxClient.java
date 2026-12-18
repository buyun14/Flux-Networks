package sonar.fluxnetworks;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

@Mod(value = FluxNetworks.ID, dist = Dist.CLIENT)
public final class FluxClient {
    public FluxClient(IEventBus bus) {
        bus.addListener((RegisterClientPayloadHandlersEvent e) -> {
            e.register(Protocol.View.TYPE, (v, ctx) -> {
                var gui = Minecraft.getInstance().gui;
                if (v.open()) gui.setScreen(new FluxScreen(v, ClientPacketDistributor::sendToServer));
                else if (gui.screen() instanceof FluxScreen screen) screen.update(v);
            });
            e.register(Protocol.Meter.TYPE, (m, ctx) -> {
                if (Minecraft.getInstance().gui.screen() instanceof FluxScreen screen) screen.update(m);
            });
        });
        bus.addListener((RegisterColorHandlersEvent.BlockTintSources e) -> {
            BlockTintSource tint = new BlockTintSource() {
                public int color(BlockState state) { return 0xff58cde1; }
                public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                    return level.getBlockEntity(pos) instanceof DeviceEntity d ? 0xff000000 | d.color : color(state);
                }
            };
            e.register(List.of(s -> -1, tint), FluxNetworks.DEVICES.values().stream().map(b -> b.get()).toArray(Block[]::new));
        });
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            for (Kind k : Kind.values()) if (k.storage())
                e.registerBlockEntityRenderer(FluxNetworks.ENTITIES.get(k).get(), ctx -> new StorageRenderer());
        });
        NeoForge.EVENT_BUS.addListener((ItemTooltipEvent e) -> {
            var stack = e.getItemStack();
            if (stack.is(FluxNetworks.DUST.get())) e.getToolTip().add(Component.translatable("flux.dust"));
            if (stack.getItem() instanceof Configurator) e.getToolTip().add(Component.translatable("flux.tool"));
            var energy = stack.get(FluxNetworks.ENERGY.get());
            if (energy != null) e.getToolTip().add(Component.literal(energy + " FE"));
            var s = stack.get(FluxNetworks.SETTINGS.get());
            if (s != null) e.getToolTip().add(Component.literal("#" + s.network() + "   " + s.name() + "   " + s.limit() + " FE/t"));
        });
    }
}
