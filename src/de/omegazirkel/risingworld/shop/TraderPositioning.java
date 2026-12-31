package de.omegazirkel.risingworld.shop;

import java.util.HashSet;
import java.util.Set;

import de.omegazirkel.risingworld.Shop;
import de.omegazirkel.risingworld.tools.ui.NpcPositioningOverlay;
import net.risingworld.api.World;
import net.risingworld.api.objects.Npc;
import net.risingworld.api.objects.Player;

/** Shop owns trader access and persistence. Tools owns the temporary NPC transform and lock. */
public final class TraderPositioning implements AutoCloseable {
    private final Shop shop;
    private final TraderService traders;
    private final Set<Long> editing = new HashSet<>();
    private boolean closed;
    private boolean supported = true;

    public TraderPositioning(Shop shop, TraderService traders) {
        this.shop = shop;
        this.traders = traders;
    }

    public boolean open(Player player, Trader trader) {
        if (!supported || !available(player, trader)) return false;
        long id = trader.npcId();
        Npc npc = World.getNpc(id);
        if (npc == null || npc.isDead()) return false;
        try {
            boolean opened = NpcPositioningOverlay.open(player, npc, () -> available(player, trader),
                    (position, rotation) -> {
                        if (!available(player, trader) || !traders.saveTransform(id, position, rotation)) return false;
                        editing.remove(id);
                        shop.invalidateTraderManagement("traders", trader);
                        return true;
                    }, () -> editing.remove(id));
            if (opened) editing.add(id);
            return opened;
        } catch (LinkageError incompatibleTools) {
            unsupported(incompatibleTools);
            return false;
        }
    }

    private boolean available(Player player, Trader trader) {
        return !closed && player != null && player.isConnected() && shop.canManageTrader(player, trader);
    }

    public boolean editing(long npcId) {
        if (!supported) return false;
        try {
            return NpcPositioningOverlay.isEditing(npcId);
        } catch (LinkageError incompatibleTools) {
            unsupported(incompatibleTools);
            return false;
        }
    }

    private void unsupported(LinkageError failure) {
        supported = false;
        Shop.logger().warn("Trader positioning requires a matching OZ Tools build: " + failure);
    }

    @Override
    public void close() {
        closed = true;
        for (long id : Set.copyOf(editing)) NpcPositioningOverlay.cancelNpc(id);
        editing.clear();
    }
}
