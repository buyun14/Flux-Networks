package sonar.fluxnetworks;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

final class Configurator extends Item {
    Configurator(Properties properties) { super(properties.stacksTo(1)); }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer sp) Terminals.open(sp, null, hand);
        return InteractionResult.SUCCESS;
    }
    @Override public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getPlayer() instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!(ctx.getLevel().getBlockEntity(ctx.getClickedPos()) instanceof DeviceEntity d)) {
            return use(ctx.getLevel(), sp, ctx.getHand());
        }
        ItemStack tool = ctx.getItemInHand();
        String result = "denied";
        if (tool.is(FluxNetworks.ADMIN.get())) {
            if (!Terminals.operator(sp)) {
                sp.sendSystemMessage(Component.translatable("flux.denied"));
                return InteractionResult.FAIL;
            }
            if (sp.isShiftKeyDown() && d.kind.storage()) {
                d.port().energy = d.port().capacity;
                d.setChanged();
                d.wake();
                d.updateVisuals();
                return InteractionResult.SUCCESS;
            }
            Terminals.open(sp, d, null);
            return InteractionResult.SUCCESS;
        }
        if (d.network == null || Terminals.allowed(sp, d.network)) {
            var settings = tool.get(FluxNetworks.SETTINGS.get());
            if (sp.isShiftKeyDown()) {
                tool.set(FluxNetworks.SETTINGS.get(), d.settings());
                result = "copied";
            } else if (settings == null) {
                Terminals.open(sp, d, null);
                return InteractionResult.SUCCESS;
            } else if (settings.network() == 0 || Terminals.allowed(sp, d.directory().all.get(settings.network()))) {
                result = d.configure(settings) ? "pasted" : "controller_exists";
            }
        }
        sp.sendSystemMessage(Component.translatable("flux." + result));
        return InteractionResult.SUCCESS;
    }
}
