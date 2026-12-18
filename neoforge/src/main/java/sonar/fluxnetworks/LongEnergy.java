package sonar.fluxnetworks;

import net.minecraft.core.Direction;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** Optional transaction-aware FE extension for a transfer larger than 2^31-1 FE. */
public interface LongEnergy {
    BlockCapability<LongEnergy, Direction> BLOCK = BlockCapability.createSided(FluxNetworks.id("fn_energy"), LongEnergy.class);
    long insertLong(long amount, TransactionContext transaction);
}
