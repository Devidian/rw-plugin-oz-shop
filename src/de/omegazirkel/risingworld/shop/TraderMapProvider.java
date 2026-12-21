package de.omegazirkel.risingworld.shop;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import de.omegazirkel.risingworld.Shop;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.bridge.MapLayers;
import de.omegazirkel.risingworld.tools.bridge.MapLayers.*;
import net.risingworld.api.World;
import net.risingworld.api.objects.Player;

/** Read-only snapshot of live trader NPCs. Never exports creator or account identifiers. */
public final class TraderMapProvider implements Provider {
    private static final String LAYER = "traders";
    private final Shop shop;
    private final I18n translations;

    private TraderMapProvider(Shop shop, I18n translations) {
        this.shop = shop;
        this.translations = translations;
    }

    public static AutoCloseable register(Shop shop, I18n translations) {
        return MapLayers.register(shop, "shop", new TraderMapProvider(shop, translations));
    }

    @Override public List<Layer> layers(Player viewer) {
        return List.of(new Layer(LAYER, translations.get("tc.shop.map.layer", viewer), Visibility.ALWAYS_VISIBLE));
    }

    @Override public List<Element> elements(Player viewer, String layer, Viewport view) {
        if (viewer == null || !LAYER.equals(layer)) return List.of();
        WalletBridge wallet = new WalletBridge(shop);
        FactionTraderBridge factions = new FactionTraderBridge(shop);
        String configured = PluginSettings.getInstance().systemShopCurrency;
        String currency = configured.isBlank() ? wallet.defaultCurrencyIdentifier() : configured;
        Function<String, String> label = key -> translations.get("tc.shop.map." + key, viewer);
        List<Element> result = new ArrayList<>();
        for (Trader trader : shop.listTraders()) {
            var npc = World.getNpc(trader.npcId());
            if (npc == null) continue;
            var position = npc.getPosition();
            if (position == null || !inside(view, position.x, position.z)) continue;
            int faction = trader.factionId();
            String owner = faction == 0 ? "System" : factions.factionName(faction);
            String balance = null;
            if (currency != null && !currency.isBlank() && (faction == 0 || shop.canManageTrader(viewer, trader))) {
                String account = faction == 0 ? trader.accountId() : factions.accountId(faction);
                if (account != null && !account.isBlank()) {
                    balance = wallet.systemAccountBalances(account).stream()
                            .filter(b -> currency.equalsIgnoreCase(b.currencyIdentifier()))
                            .map(b -> b.balance() + " " + clean(currency)).findFirst().orElse(null);
                }
            }
            String text = tooltip(trader, owner, balance, shop.nextEconomyTickAt(trader), System.currentTimeMillis(), label);
            result.add(new Element("trader-" + trader.npcId(), new Point(position.x, position.z),
                    0xFFAD28FF, null, text, false));
        }
        return result;
    }

    static boolean inside(Viewport view, double x, double z) {
        return x >= view.minX() && x < view.maxX() && z >= view.minZ() && z < view.maxZ();
    }

    static String tooltip(Trader trader, String owner, String balance, long next, long now, Function<String, String> label) {
        String text = clean(trader.name()) + "\n" + label.apply("owner") + ": "
                + (owner == null ? label.apply("faction") : clean(owner));
        if (balance != null) text += "\n" + label.apply("balance") + ": " + balance;
        if (next <= 0) return text + "\n" + label.apply("manual");
        long seconds = Math.max(0, next - now) / 1000;
        return text + "\n" + label.apply("cycle") + ": " + String.format(Locale.ROOT,
                "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    private static String clean(String value) {
        return value.replaceAll("[<>\\p{Cntrl}]", " ").trim();
    }
}
