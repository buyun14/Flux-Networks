package sonar.fluxnetworks;

import java.util.function.Function;
import mcjty.theoneprobe.api.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

final class ProbeIntegration implements IProbeInfoProvider, Function<ITheOneProbe, Void> {
    public Void apply(ITheOneProbe probe) { probe.registerProvider(this); return null; }
    public Identifier getID() { return FluxNetworks.id("device"); }
    public void addProbeInfo(ProbeMode mode, IProbeInfo info, Player player, Level level, BlockState state, IProbeHitData hit) {
        if (level.getBlockEntity(hit.getPos()) instanceof DeviceEntity d && player instanceof ServerPlayer p) {
            if (d.network == null) info.text(Component.translatable("flux.unlinked"));
            else if (Terminals.allowed(p, d.network)) {
                info.text(Component.literal(d.network.name + " #" + d.networkId));
                info.text(Component.literal(d.port().energy + " FE   " + d.port().flow + " FE/t"));
            }
        }
    }
}
