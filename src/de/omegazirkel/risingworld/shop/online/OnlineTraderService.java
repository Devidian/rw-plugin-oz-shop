package de.omegazirkel.risingworld.shop.online;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.omegazirkel.risingworld.Shop;
import de.omegazirkel.risingworld.shop.PluginSettings;
import de.omegazirkel.risingworld.shop.ShopEconomyStore;
import de.omegazirkel.risingworld.shop.ShopOffer;
import de.omegazirkel.risingworld.shop.Trader;
import de.omegazirkel.risingworld.shop.TraderService;
import de.omegazirkel.risingworld.shop.WalletBridge;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Function;
import net.risingworld.api.World;
import net.risingworld.api.objects.Npc;

import static de.omegazirkel.risingworld.shop.online.TraderRequests.string;

/** Runs under the Shop runtime lock on the server thread. */
public final class OnlineTraderService {
    private final Shop shop;
    private final TraderService traders;
    private final ShopEconomyStore economy;
    private final TraderRequests requests;
    private final OfferFiles files;
    private final Function<Trader, ShopEconomyStore.ScopeTickResult> cycle;

    public OnlineTraderService(Shop shop, TraderService traders, ShopEconomyStore economy, Connection database,
            PluginSettings settings, Function<Trader, ShopEconomyStore.ScopeTickResult> cycle) {
        this.shop = shop;
        this.traders = traders;
        this.economy = economy;
        this.cycle = cycle;
        requests = new TraderRequests(database);
        files = new OfferFiles(shop, settings, database);
    }

    public JsonObject execute(String operation, JsonObject request, String adminId, String requestId) {
        boolean claimed = false;
        String outcome = "uncertain";
        try {
            if (!shop.onlineTraderManagementEnabled()) return TraderConnector.error("disabled");
            if (!adminId.matches("[0-9]{1,20}") || !requestId.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
                    || !operation.equals(string(request, "operation")) || !adminId.equals(string(request, "adminId"))
                    || !requestId.equals(string(request, "requestId"))) throw new IllegalArgumentException("invalid_request");
            files.requireLocalRoot();
            if (TraderRequests.validate(operation, request)) {
                String target = request.has("id") ? string(request, "id") : request.has("file")
                        ? string(request, "file") : "all";
                claimed = requests.claim(requestId, adminId, operation, target);
                if (!claimed) return TraderConnector.error("duplicateRequest");
                Shop.logger().info("Online trader operation " + operation + " by " + adminId + " target " + target
                        + " request " + requestId);
            }
            JsonObject result = dispatch(operation, request);
            outcome = result.has("error") ? result.get("error").getAsString() : "success";
            if (result.has("results")) {
                for (var entry : result.getAsJsonArray("results"))
                    if (entry.getAsJsonObject().has("error")) outcome = "partial";
            }
            return result;
        } catch (IllegalArgumentException ex) {
            outcome = "rejected";
            return TraderConnector.error(ex.getMessage());
        } catch (IOException | SQLException | RuntimeException | LinkageError ex) {
            Shop.logger().error("Online trader operation " + operation + " failed " + requestId + " "
                    + ex.getClass().getSimpleName());
            return TraderConnector.error(claimed ? "uncertain" : "unavailable");
        } finally {
            if (claimed) {
                requests.finish(requestId, outcome);
                Shop.logger().info("Online trader operation " + requestId + " outcome " + outcome);
            }
        }
    }

    private JsonObject dispatch(String operation, JsonObject request) throws IOException, SQLException {
        return switch (operation) {
            case "getTraderList" -> list();
            case "getTraderDetails" -> details(trader(request));
            case "updateTraderName", "updateTraderOffer", "updateTraderFile", "updateTraderClothing" ->
                    update(operation, trader(request), request);
            case "triggerTraderCycle" -> cycles(List.of(trader(request)));
            case "triggerAllTraderCycle" -> cycles(traders.list());
            case "getOfferFileList" -> files.list();
            case "getIngredientPrices" -> files.ingredientPrices(request);
            case "getOfferFileContent" -> files.get(string(request, "file"));
            case "createNewOfferFile" -> files.write(string(request, "file"),
                    request.has("content") ? string(request, "content") : "[]", null);
            case "duplicateOfferFile" -> files.write(string(request, "file"), files.read(string(request, "source")), null);
            case "updateOfferFile" -> files.write(string(request, "file"), string(request, "content"), string(request, "revision"));
            case "previewTraderOffer" -> preview(request);
            case "validateOfferFile" -> validate(request);
            default -> throw new IllegalArgumentException("unsupported");
        };
    }

    /** Preview one draft against each assigned scope without initializing or writing stock. */
    private JsonObject preview(JsonObject request) throws SQLException {
        String content = string(request, "content");
        if (content.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 16 * 1024)
            throw new IllegalArgumentException("fileTooLarge");
        String file = request.has("file") ? string(request, "file") : null;
        if (file != null) files.path(file);
        WalletBridge wallet = new WalletBridge(shop);
        JsonObject result = new JsonObject();
        JsonArray codes = new JsonArray();
        wallet.currencyIdentifiers().forEach(codes::add);
        result.add("currencies", codes);
        JsonArray prices = new JsonArray();
        result.add("prices", prices);
        if ("[]".equals(content.trim())) return result;
        List<ShopOffer> drafts = files.validated(content);
        if (drafts.size() != 1) throw new IllegalArgumentException("invalidOffer");
        ShopOffer draft = drafts.getFirst();
        List<Trader> assigned = file == null ? List.of() : traders.list().stream()
                .filter(trader -> OfferFiles.assignment(trader).equals(file)).toList();
        if (assigned.size() > 512 || (long) draft.getAmount() * Math.max(1, assigned.size()) > 100_000)
            throw new IllegalArgumentException("previewLimit");
        if (assigned.isEmpty()) {
            String currency = draft.getCurrencyIdentifier().isBlank() ? shop.zoneCurrency(null) : draft.getCurrencyIdentifier();
            var state = new ShopEconomyStore.EconomyState(draft.getDefaultStock(), draft.getDefaultTargetStock(),
                    draft.getDefaultStockLimit(), draft.getDefaultDrainRate(), draft.getDefaultRefillRate());
            prices.add(priceRow(draft.withCurrency(currency), state));
        }
        for (Trader trader : assigned) {
            for (ShopOffer offer : shop.traderOffers(trader, drafts)) {
                JsonObject row = priceRow(offer, economy.inspectTraderState(trader, offer));
                row.addProperty("id", Long.toString(trader.npcId()));
                row.addProperty("name", trader.name());
                prices.add(row);
            }
        }
        return result;
    }

    private JsonObject priceRow(ShopOffer offer, ShopEconomyStore.EconomyState state) {
        return quote(shop.priceTraderOffer(offer, state, offer.getAmount()), state.stock());
    }

    static JsonObject quote(ShopOffer priced, long stock) {
        JsonObject row = new JsonObject();
        row.addProperty("stock", stock);
        row.addProperty("currency", priced.getCurrencyIdentifier());
        row.addProperty("playerBuyPrice", priced.getSellPrice());
        row.addProperty("playerSellPrice", priced.getBuyPrice());
        return row;
    }

    private JsonObject validate(JsonObject request) {
        JsonObject result = new JsonObject();
        JsonArray errors = new JsonArray();
        try {
            files.validated(string(request, "content"));
        } catch (IllegalArgumentException ex) {
            errors.add(ex.getMessage());
        }
        result.addProperty("valid", errors.isEmpty());
        result.add("errors", errors);
        return result;
    }

    private Trader trader(JsonObject request) {
        String id = string(request, "id");
        if (!id.matches("[1-9][0-9]{0,18}")) throw new IllegalArgumentException("id");
        return traders.find(Long.parseLong(id)).orElseThrow(() -> new IllegalArgumentException("traderNotFound"));
    }

    private static Npc npc(Trader trader) {
        Npc npc = World.getNpc(trader.npcId());
        if (npc == null || npc.isDead()) throw new IllegalArgumentException("traderUnavailable");
        return npc;
    }

    private JsonObject list() throws IOException {
        JsonArray rows = new JsonArray();
        List<Trader> all = traders.list();
        if (all.size() > 512) throw new IllegalArgumentException("tooManyTraders");
        int remaining = 10000;
        var counts = new java.util.HashMap<String, Integer>();
        for (Trader trader : all) {
            Npc npc = World.getNpc(trader.npcId());
            if (npc == null || npc.isDead()) continue;
            String file = OfferFiles.assignment(trader);
            // The overview only needs row counts. Validate individual offers on detail/edit.
            String key = (trader.factionId() > 0 ? "faction:" : "regular:") + file;
            if (!counts.containsKey(key) && remaining > 0) {
                try {
                    String content = files.read(file);
                    int size = OfferFiles.rowCount(content);
                    remaining -= size;
                    counts.put(key, trader.factionId() > 0
                            ? shop.traderOffers(trader, files.definitions(content)).size() : size);
                } catch (IllegalArgumentException | IOException | com.google.gson.JsonParseException ex) {
                    Shop.logger().warn("Cannot count offers for trader " + trader.npcId() + ": " + ex.getClass().getSimpleName());
                    counts.put(key, null);
                }
            }
            Integer count = counts.get(key);
            rows.add(summary(trader, npc, count));
        }
        JsonObject result = new JsonObject();
        result.add("traders", rows);
        return result;
    }

    private JsonObject summary(Trader trader, Npc npc, Integer count) {
        JsonObject data = new JsonObject();
        data.addProperty("id", Long.toString(trader.npcId()));
        data.addProperty("name", trader.name());
        data.addProperty("file", OfferFiles.assignment(trader));
        data.addProperty("faction", trader.factionId() > 0);
        data.addProperty("x", npc.getPosition().x);
        data.addProperty("y", npc.getPosition().y);
        data.addProperty("z", npc.getPosition().z);
        data.addProperty("offerCount", count);
        data.addProperty("nextCycleAt", trader.factionId() > 0 ? 0L : shop.nextEconomyTickAt(trader));
        String currency = shop.traderCurrency(trader);
        data.addProperty("currency", currency == null ? "" : currency);
        WalletBridge wallet = new WalletBridge(shop);
        if (wallet.hasSystemAccountApi() && wallet.resolveCurrency(currency) != null)
            data.addProperty("balance", shop.traderBalance(trader));
        else data.add("balance", com.google.gson.JsonNull.INSTANCE);
        return data;
    }

    private JsonObject details(Trader trader) throws IOException, SQLException {
        Npc npc = npc(trader);
        String fileContent = files.read(OfferFiles.assignment(trader));
        List<ShopOffer> offers = shop.traderOffers(trader, files.definitions(fileContent));
        JsonObject data = summary(trader, npc, offers.size());
        data.add("clothing", TraderClothing.read(npc.getClothes()));
        JsonArray rows = new JsonArray();
        for (ShopOffer offer : offers) {
            var state = economy.inspectTraderState(trader, offer);
            JsonObject row = priceRow(offer, state);
            row.addProperty("id", offer.getId());
            row.addProperty("itemName", offer.getItemName());
            row.addProperty("itemVariant", offer.getItemVariant());
            row.addProperty("amount", offer.getAmount());
            row.addProperty("targetStock", state.targetStock());
            row.addProperty("stockLimit", state.stockLimit());
            row.addProperty("stockMode", offer.getStockMode().name());
            row.addProperty("enabled", offer.isEnabled());
            rows.add(row);
        }
        data.add("offers", rows);
        data.addProperty("revision", OfferFiles.revision(trader.npcId() + "|" + trader.name() + "|"
                + OfferFiles.assignment(trader) + "|" + OfferFiles.revision(fileContent)
                + "|" + rows + "|" + data.get("clothing")));
        JsonObject result = new JsonObject();
        result.add("trader", data);
        return result;
    }

    private JsonObject update(String operation, Trader trader, JsonObject request) throws IOException, SQLException {
        if (trader.factionId() > 0) throw new IllegalArgumentException("readOnly");
        JsonObject existing = details(trader).getAsJsonObject("trader");
        if (!string(request, "revision").equals(existing.get("revision").getAsString()))
            throw new IllegalArgumentException("revisionConflict");
        switch (operation) {
            case "updateTraderName" -> {
                String name = string(request, "name").trim();
                if (name.length() > 64 || name.contains("<") || name.contains(">"))
                    throw new IllegalArgumentException("name");
                if (shop.renameTrader(trader.npcId(), name) == null) throw new IllegalStateException("persistenceFailed");
            }
            case "updateTraderFile" -> {
                String file = string(request, "file");
                if (file.toLowerCase(java.util.Locale.ROOT).startsWith("faction."))
                    throw new IllegalArgumentException("readOnly");
                files.checkStock(trader, files.validated(files.read(file)));
                if (shop.setTraderOffersFile(trader.npcId(), file) == null) throw new IllegalStateException("persistenceFailed");
            }
            case "updateTraderOffer" -> {
                String id = string(request, "offerId");
                long stock = TraderRequests.number(request, "stock", 9007199254740991L);
                ShopOffer offer = files.definitions(files.read(OfferFiles.assignment(trader))).stream()
                        .filter(o -> o.getId().equals(id))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException("offerNotFound"));
                if (offer.getDefaultStockLimit() > 0 && stock > offer.getDefaultStockLimit())
                    throw new IllegalArgumentException("stockLimit");
                if (!economy.configure(trader.economyScope(), id, stock, offer.getDefaultDrainRate(), offer.getDefaultRefillRate())
                        || economy.stateForWithoutTick(trader.economyScope(), offer).stock() != stock)
                    throw new IllegalStateException("persistenceFailed");
                shop.invalidateTraderManagement("stock", trader);
            }
            case "updateTraderClothing" -> {
                TraderClothing.update(traders, trader.npcId(), npc(trader).getClothes(), request);
                shop.invalidateTraderManagement("traders", trader);
            }
            default -> throw new IllegalArgumentException("unsupported");
        }
        Trader updated = traders.find(trader.npcId()).orElseThrow();
        shop.refreshTraderManagement(updated);
        return details(updated);
    }

    private JsonObject cycles(List<Trader> targets) {
        if (targets.size() > 64) throw new IllegalArgumentException("tooManyTraders");
        int remainingOffers = 5000;
        JsonObject result = new JsonObject();
        JsonArray rows = new JsonArray();
        WalletBridge wallet = new WalletBridge(shop);
        boolean available = wallet.hasSystemAccountApi() && !wallet.worldSystemAccountId().isBlank();
        for (Trader trader : targets) {
            JsonObject row = new JsonObject();
            row.addProperty("id", Long.toString(trader.npcId()));
            row.addProperty("completedAt", 0L);
            try {
                if (!shop.onlineTraderManagementEnabled()) row.addProperty("error", "disabled");
                else if (trader.factionId() > 0) row.addProperty("error", "readOnly");
                else if (!available || wallet.resolveCurrency(shop.traderCurrency(trader)) == null)
                    row.addProperty("error", "walletUnavailable");
                else {
                    npc(trader);
                    int count = files.definitions(files.read(OfferFiles.assignment(trader))).size();
                    if (count > remainingOffers) {
                        row.addProperty("error", "cycleLimit");
                        row.addProperty("nextCycleAt", shop.nextEconomyTickAt(trader));
                        rows.add(row);
                        continue;
                    }
                    remainingOffers -= count;
                    var tick = cycle.apply(trader);
                    row.addProperty("completedAt", tick.completedAt());
                    row.addProperty("changeCount", tick.changes().size());
                    if (tick.completedAt() == 0) row.addProperty("error", "cycleFailed");
                    if (tick.failedOffers() > 0) {
                        row.addProperty("failedOffers", tick.failedOffers());
                        row.addProperty("error", "partialCycle");
                    }
                }
            } catch (IllegalArgumentException ex) {
                row.addProperty("error", ex.getMessage());
            } catch (IOException | RuntimeException | LinkageError ex) {
                row.addProperty("error", "uncertain");
            }
            row.addProperty("nextCycleAt", trader.factionId() > 0 ? 0L : shop.nextEconomyTickAt(trader));
            rows.add(row);
        }
        result.add("results", rows);
        return result;
    }
}
