package sonar.fluxnetworks;

import net.minecraft.server.level.*;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class Charging {
    static long charge(DeviceEntity controller, long offer) {
        var server = ((ServerLevel)controller.getLevel()).getServer();
        Networks data = controller.directory();
        long left = offer;
        for (var entry : data.wireless.entrySet()) {
            var w = entry.getValue();
            if (w.network() != controller.networkId || controller.network.role(entry.getKey()) == 0) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            if (p == null || !p.isAlive() || w.slots() == 0) continue;
            var inv = p.getInventory();
            for (int i = 0; i <= 40 && left > 0; i++) {
                int bit = i == inv.getSelectedSlot() ? 1 : i == 40 ? 2 : i < 9 ? 4 : i < 36 ? 8 : 16;
                if ((w.slots() & bit) == 0 || inv.getItem(i).isEmpty()) continue;
                left -= insert(ItemAccess.forPlayerSlot(p, i), left);
            }
            if ((w.slots() & 32) != 0 && ModList.get().isLoaded("curios")) left = Curios.charge(p, left);
            if (left == 0) break;
        }
        return offer - left;
    }

    private static int insert(ItemAccess access, long amount) {
        var handler = access.getCapability(Capabilities.Energy.ITEM);
        if (handler == null) return 0;
        try (var tx = Transaction.openRoot()) {
            int sent = handler.insert((int)Math.min(Integer.MAX_VALUE, amount), tx);
            if (sent <= 0 || sent > amount) return 0;
            tx.commit();
            return sent;
        }
    }

    private static final class Curios {
        static long charge(ServerPlayer p, long left) {
            var inv = top.theillusivec4.curios.api.CuriosApi.getCuriosInventoryOrNull(p);
            if (inv == null) return left;
            var handler = inv.getEquippedCurios();
            for (int i = 0; i < handler.size() && left > 0; i++) {
                if (handler.getAmountAsInt(i) > 0) left -= insert(ItemAccess.forHandlerIndex(handler, i), left);
            }
            return left;
        }
    }
}
