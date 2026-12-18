package sonar.fluxnetworks;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class DeviceEntity extends BlockEntity implements Networks.Device {
    final Kind kind;
    final Inlet inlet;
    private final Grid.Port port;
    Networks.Network network;
    int networkId;
    String name = "";
    boolean forced;
    int color = 0x58cde1;
    private int lastRender = -1;
    private final Map<Direction, BlockCapabilityCache<EnergyHandler, Direction>> neighbors = new EnumMap<>(Direction.class);
    private final Map<Direction, BlockCapabilityCache<LongEnergy, Direction>> extended = new EnumMap<>(Direction.class);
    private static final Direction[] SIDES = Direction.values();

    DeviceEntity(BlockPos pos, BlockState state) {
        super(FluxNetworks.ENTITIES.get(((DeviceBlock)state.getBlock()).kind).get(), pos, state);
        kind = ((DeviceBlock)state.getBlock()).kind;
        port = new Grid.Port(kind, Config.rate(kind), Config.capacity(kind)) {
            protected long send(long offer) {
                return kind == Kind.CONTROLLER ? Charging.charge(DeviceEntity.this, offer) : push(offer);
            }
            protected void changed() {
                setChanged();
                if (kind.storage() && fill() != lastRender) updateVisuals();
            }
        };
        inlet = new Inlet(this);
    }

    public Grid.Port port() { return port; }
    public GlobalPos position() { return GlobalPos.of(level.dimension(), worldPosition); }
    public Settings settings() {
        return new Settings(networkId, name, port.limit, port.priority, port.unlimited, port.surge);
    }
    private void readSettings(Settings s) {
        networkId = s.network();
        name = s.name();
        port.limit = s.limit();
        port.priority = s.priority();
        port.unlimited = s.unlimited();
        port.surge = s.surge();
    }
    Networks directory() { return Networks.get(((ServerLevel)level).getServer()); }

    public boolean configure(Settings s) {
        Networks data = directory();
        Networks.Network next = data.all.get(s.network());
        if (s.network() != 0 && (next == null || !next.canJoin(this))) return false;
        if (network != null && network != next) network.detach(this, data, true);
        network = next;
        readSettings(s);
        if (next != null) next.attach(this, data);
        else if (forced) force(false);
        setChanged();
        updateVisuals();
        return true;
    }
    public void disconnect() { configure(settings().withNetwork(0)); }

    @Override public void onLoad() {
        super.onLoad();
        if (!(level instanceof ServerLevel server)) return;
        Networks data = directory();
        network = data.all.get(networkId);
        if (network == null || !network.attach(this, data)) {
            if (networkId != 0) {
                networkId = 0;
                network = null;
                setChanged();
            }
        }
        if (forced) force(network != null && Config.CHUNKS.get());
        if (kind.connector()) {
            for (Direction side : SIDES) {
                var neighbor = worldPosition.relative(side);
                neighbors.put(side, BlockCapabilityCache.create(Capabilities.Energy.BLOCK, server, neighbor,
                        side.getOpposite(), () -> !isRemoved(), this::wake));
                extended.put(side, BlockCapabilityCache.create(LongEnergy.BLOCK, server, neighbor,
                        side.getOpposite(), () -> !isRemoved(), this::wake));
            }
            refreshConnections();
        }
        updateVisuals();
    }

    void wake() { if (network != null) network.grid.wake(); }

    void refreshConnections() {
        if (!(level instanceof ServerLevel server) || neighbors.isEmpty() || isRemoved()) return;
        var state = getBlockState();
        for (Direction side : SIDES) {
            BlockPos other = worldPosition.relative(side);
            boolean connected = server.hasChunkAt(other) && !(server.getBlockState(other).getBlock() instanceof DeviceBlock)
                    && (neighbors.get(side).getCapability() != null || extended.get(side).getCapability() != null);
            state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), connected);
        }
        if (state != getBlockState()) server.setBlock(worldPosition, state, 2);
        wake();
    }

    private long push(long amount) {
        if (isRemoved() || neighbors.isEmpty()) return 0;
        long left = amount;
        for (Direction dir : SIDES) {
            if (left == 0) break;
            var cache = neighbors.get(dir);
            if (!level.hasChunkAt(cache.pos()) || level.getBlockState(cache.pos()).getBlock() instanceof DeviceBlock) continue;
            LongEnergy large = extended.get(dir).getCapability();
            EnergyHandler handler = cache.getCapability();
            if (large == null && handler == null) continue;
            try (var tx = Transaction.openRoot()) {
                long accepted = large != null ? large.insertLong(left, tx)
                        : handler.insert((int)Math.min(left, Integer.MAX_VALUE), tx);
                if (accepted > 0 && accepted <= left) {
                    tx.commit();
                    left -= accepted;
                }
            }
        }
        return amount - left;
    }

    void force(boolean enable) {
        forced = enable && Config.CHUNKS.get() && !kind.storage() && network != null;
        FluxNetworks.TICKETS.forceChunk((ServerLevel)level, worldPosition,
                worldPosition.getX() >> 4, worldPosition.getZ() >> 4, forced, false);
        setChanged();
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel) {
            if (forced) force(false);
            if (network != null) network.detach(this, directory(), true);
            network = null;
        }
        super.preRemoveSideEffects(pos, state);
    }
    @Override public void setRemoved() {
        if (network != null) network.detach(this, directory(), false);
        network = null;
        neighbors.clear();
        extended.clear();
        super.setRemoved();
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("settings", Settings.CODEC, settings());
        out.putLong("energy", port.energy);
        out.putBoolean("forced", forced);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        in.read("settings", Settings.CODEC).ifPresent(this::readSettings);
        port.energy = Math.max(0, in.getLongOr("energy", 0));
        forced = in.getBooleanOr("forced", false);
        color = in.getIntOr("color", color);
    }

    @Override protected void collectImplicitComponents(DataComponentMap.Builder out) {
        super.collectImplicitComponents(out);
        out.set(FluxNetworks.SETTINGS.get(), settings());
        if (port.energy > 0) out.set(FluxNetworks.ENERGY.get(), port.energy);
    }
    @Override protected void applyImplicitComponents(DataComponentGetter in) {
        super.applyImplicitComponents(in);
        Settings s = in.get(FluxNetworks.SETTINGS.get());
        if (s != null) readSettings(s.withNetwork(0)); // Placement revalidates access before linking.
        port.energy = Math.max(0, in.getOrDefault(FluxNetworks.ENERGY.get(), 0L));
    }

    int fill() { return port.capacity <= 0 ? 0 : (int)Math.min(16, 16.0 * port.energy / port.capacity); }
    void updateVisuals() {
        lastRender = fill();
        color = network == null ? 0x58cde1 : network.color;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("color", color);
        tag.putLong("energy", port.energy);
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
