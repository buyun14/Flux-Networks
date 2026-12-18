package sonar.fluxnetworks;

import com.mojang.brigadier.arguments.BoolArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;

final class FluxEvents {
    static void protect(net.neoforged.neoforge.event.level.block.BreakBlockEvent event) {
        if (event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer player
                && event.getState().getBlock() instanceof DeviceBlock
                && event.getLevel().getBlockEntity(event.getPos()) instanceof DeviceEntity d
                && d.network != null && !Terminals.allowed(player, d.network)) {
            event.setCanceled(true);
            event.setNotifyClient(true);
            player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("flux.denied"));
        }
    }

    static void crush(LeftClickBlock event) {
        if (event.getAction() != LeftClickBlock.Action.START || !(event.getLevel() instanceof ServerLevel level)
                || !Config.DUST.get()) return;
        var pos = event.getPos();
        var base = level.getBlockState(pos.below(2));
        if (!level.getBlockState(pos).is(Blocks.OBSIDIAN) || !level.getBlockState(pos.below()).isAir()
                || !(base.is(Blocks.BEDROCK) || base.is(FluxNetworks.BLOCK.get()))) return;
        int count = 0;
        for (var entity : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos.below()))) {
            if (!entity.getItem().is(Items.REDSTONE)) continue;
            int take = Math.min(512 - count, entity.getItem().getCount());
            count += take;
            entity.getItem().shrink(take);
            if (entity.getItem().isEmpty()) entity.discard();
            else entity.setItem(entity.getItem().copy());
            if (count == 512) break;
        }
        if (count == 0) return;
        level.removeBlock(pos, false);
        level.setBlockAndUpdate(pos.below(), (level.getRandom().nextDouble() > Math.pow(0.9, count >> 3)
                ? Blocks.COBBLESTONE : Blocks.OBSIDIAN).defaultBlockState());
        for (int left = count; left > 0; left -= 64) {
            level.addFreshEntity(new ItemEntity(level, pos.getX()+0.5, pos.getY(), pos.getZ()+0.5,
                    new ItemStack(FluxNetworks.DUST.get(), Math.min(64, left))));
        }
        level.sendParticles(ParticleTypes.LAVA, pos.getX()+0.5, pos.getY(), pos.getZ()+0.5, 12, 0, 0, 0, 0);
        event.setCanceled(true);
    }

    static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fluxnetworks")
                .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .then(Commands.literal("superadmin").then(Commands.argument("targets", EntityArgument.players())
                        .then(Commands.argument("enable", BoolArgumentType.bool()).executes(ctx -> {
                            var data = Networks.get(ctx.getSource().getServer());
                            boolean enable = BoolArgumentType.getBool(ctx, "enable");
                            var targets = EntityArgument.getPlayers(ctx, "targets");
                            for (var p : targets) {
                                if (enable) data.superAdmins.add(p.getUUID());
                                else data.superAdmins.remove(p.getUUID());
                                p.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                                        "gui.fluxnetworks.superadmin." + (enable ? "on" : "off")));
                            }
                            data.setDirty();
                            return targets.size();
                        })))));
    }
}
