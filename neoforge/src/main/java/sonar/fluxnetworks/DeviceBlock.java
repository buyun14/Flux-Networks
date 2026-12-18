package sonar.fluxnetworks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

class DeviceBlock extends BaseEntityBlock {
    final Kind kind;
    DeviceBlock(Properties p, Kind kind) { super(p); this.kind = kind; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DeviceEntity(pos, state);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.getMainHandItem().getItem() instanceof Configurator) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof DeviceEntity d) {
            Terminals.open(sp, d, null);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        var s = stack.get(FluxNetworks.SETTINGS.get());
        if (s != null && by instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof DeviceEntity d
                && Terminals.allowed(sp, d.directory().all.get(s.network()))) d.configure(s);
    }

    static final class Connector extends DeviceBlock {
        private static final VoxelShape SHAPE = box(4, 4, 4, 12, 12, 12);
        Connector(Properties p, Kind k) {
            super(p, k);
            var state = defaultBlockState();
            for (var property : PipeBlock.PROPERTY_BY_DIRECTION.values()) state = state.setValue(property, false);
            registerDefaultState(state);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p -> b.add(p));
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }
        @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, Orientation orientation, boolean moved) {
            if (level.getBlockEntity(pos) instanceof DeviceEntity d) d.refreshConnections();
        }
    }
}
