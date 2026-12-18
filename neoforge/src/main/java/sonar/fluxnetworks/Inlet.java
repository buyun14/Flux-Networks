package sonar.fluxnetworks;

import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.*;

final class Inlet extends SnapshotJournal<Inlet.State> implements EnergyHandler, LongEnergy {
    record State(long energy, long received) {}
    private final DeviceEntity device;
    private final Grid.Port port;

    Inlet(DeviceEntity device) {
        this.device = device;
        port = device.port();
    }
    protected State createSnapshot() { return new State(port.energy, port.received); }
    protected void revertToSnapshot(State state) {
        port.energy = state.energy;
        port.received = state.received;
    }
    protected void onRootCommit(State original) {
        device.setChanged();
        if (device.network != null) device.network.grid.wake();
    }
    public long getAmountAsLong() { return port.energy; }
    public long getCapacityAsLong() { return port.rate(); }
    public int extract(int amount, TransactionContext tx) {
        if (amount < 0) throw new IllegalArgumentException();
        return 0;
    }
    public int insert(int amount, TransactionContext tx) { return (int) insertLong(amount, tx); }
    public long insertLong(long amount, TransactionContext tx) {
        if (amount < 0) throw new IllegalArgumentException();
        if (device.isRemoved() || device.network == null) return 0;
        long accepted = Math.min(amount, port.room());
        if (accepted > 0) {
            updateSnapshots(tx);
            port.energy += accepted;
            port.received += accepted;
        }
        return accepted;
    }
}
