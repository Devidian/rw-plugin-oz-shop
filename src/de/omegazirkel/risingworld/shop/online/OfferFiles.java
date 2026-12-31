package de.omegazirkel.risingworld.shop.online;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import de.omegazirkel.risingworld.Shop;
import de.omegazirkel.risingworld.shop.OnlineOfferValidation;
import de.omegazirkel.risingworld.shop.PluginSettings;
import de.omegazirkel.risingworld.shop.ShopOffer;
import de.omegazirkel.risingworld.shop.SystemOfferFile;
import de.omegazirkel.risingworld.shop.Trader;
import de.omegazirkel.risingworld.shop.WalletBridge;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class OfferFiles {
    private static final Gson GSON = new Gson();
    private static final Set<String> DEFAULTS = Set.of("default-trader.json", "default-trader.default.json",
            "system-offers.default.json", "system-offers.complete.json", "system-offers.json");
    private static final Set<String> RESERVED = Set.of("system-offer-example.json", "system-offer-export.json",
            "system-recipes-export.json", "traders-config.json", "settings.json", "shop-zones.json");
    private final Shop shop;
    private final PluginSettings settings;
    private final Connection connection;
    private final Path root;
    private final Map<String, CachedFile> cache = new HashMap<>();

    private record CachedFile(long size, java.nio.file.attribute.FileTime modified, String revision, int count, List<IngredientPrices.Price> prices) {}

    OfferFiles(Shop shop, PluginSettings settings, Connection connection) {
        this.shop = shop;
        this.settings = settings;
        this.connection = connection;
        this.root = SystemOfferFile.offerFile(shop, "default-trader.json").getParent();
    }

    static String assignment(Trader trader) {
        return trader.systemOffersFile().isBlank() ? "default-trader.json" : trader.systemOffersFile();
    }

    static String revision(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    void requireLocalRoot() {
        String path = shop.getPath();
        if (path == null || !Path.of(path).toAbsolutePath().normalize().equals(root)
                || !SystemOfferFile.offerFile(shop, "default-trader.json").getParent().equals(root)
                || Files.isSymbolicLink(root)) throw new IllegalStateException("ambiguousOfferRoot");
    }

    private boolean reserved(String file) {
        String lower = file.toLowerCase(Locale.ROOT);
        return RESERVED.contains(lower) || lower.equalsIgnoreCase(settings.shopZonesFile)
                || lower.startsWith("settings.") || lower.startsWith("traders-config.")
                || lower.startsWith("shop-zones.") || lower.startsWith("system-recipes-")
                || lower.startsWith("system-offer-") || lower.endsWith(".default.json") && !DEFAULTS.contains(lower);
    }

    static boolean protectedFile(String file) {
        String lower = file.toLowerCase(Locale.ROOT);
        return DEFAULTS.contains(lower) || lower.startsWith("system-offers.tier-") || lower.startsWith("faction.");
    }

    private boolean editable(String file) {
        String lower = file.toLowerCase(Locale.ROOT);
        return !protectedFile(file) && !lower.equalsIgnoreCase(settings.systemOffersFile)
                && shop.listShopZones().stream().noneMatch(zone -> lower.equalsIgnoreCase(zone.getSystemOffersFile()));
    }

    Path path(String file) {
        if (reserved(file)) throw new IllegalArgumentException("invalidFile");
        return localFile(root, file);
    }

    static Path localFile(Path root, String file) {
        if (!file.matches("[A-Za-z0-9][A-Za-z0-9 ._-]{0,119}\\.json") || file.contains("..")
                || Files.isSymbolicLink(root)) throw new IllegalArgumentException("invalidFile");
        Path path = root.resolve(file);
        if (Files.isSymbolicLink(path)) throw new IllegalArgumentException("invalidFile");
        return path;
    }

    String read(String file) throws IOException {
        Path path = path(file);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IllegalArgumentException("fileNotFound");
        if (Files.size(path) > OnlineOfferValidation.MAX_BYTES) throw new IllegalArgumentException("fileTooLarge");
        String content = Files.readString(path, StandardCharsets.UTF_8);
        if (GSON.toJson(content).getBytes(StandardCharsets.UTF_8).length > 3_900_000)
            throw new IllegalArgumentException("fileTooLarge");
        if (!content.stripLeading().startsWith("[")) throw new IllegalArgumentException("invalidFile");
        var rows = com.google.gson.JsonParser.parseString(content).getAsJsonArray();
        if (rows.size() > 5000) throw new IllegalArgumentException("tooManyOffers");
        for (var entry : rows) {
            if (!entry.isJsonObject() || !entry.getAsJsonObject().has("id") || !entry.getAsJsonObject().has("itemName"))
                throw new IllegalArgumentException("invalidFile");
        }
        return content;
    }

    static int rowCount(String content) {
        return com.google.gson.JsonParser.parseString(content).getAsJsonArray().size();
    }

    private JsonObject metadata(String file, String content, List<Trader> traders, boolean includeContent) {
        JsonObject data = metadata(file, revision(content), rowCount(content), traders);
        if (includeContent) data.addProperty("content", content);
        return data;
    }

    private JsonObject metadata(String file, String revision, int count, List<Trader> traders) {
        JsonObject data = new JsonObject();
        data.addProperty("file", file);
        data.addProperty("revision", revision);
        data.addProperty("editable", editable(file));
        data.addProperty("offerCount", count);
        data.add("traders", GSON.toJsonTree(traders.stream().filter(t -> assignment(t).equals(file))
                .map(t -> Map.of("id", Long.toString(t.npcId()), "name", t.name())).toList()));
        return data;
    }

    JsonObject ingredientPrices(JsonObject request) throws IOException {
        var query = new IngredientPrices(request);
        // Refresh the same bounded, authorized file set as the editor, including disk edits.
        for (var entry : list().getAsJsonArray("files")) {
            String name = entry.getAsJsonObject().get("file").getAsString();
            query.collect(name, cache.get(name).prices());
        }
        return query.result();
    }

    JsonObject list() throws IOException {
        List<Trader> traders = shop.listTraders();
        List<JsonObject> files = new ArrayList<>();
        long bytes = 0;
        try (var entries = Files.list(root)) {
            List<Path> paths = entries.limit(1025).sorted().toList();
            if (paths.size() > 1024) throw new IllegalArgumentException("tooManyFiles");
            for (Path entry : paths) {
                String name = entry.getFileName().toString();
                if (!name.endsWith(".json") || reserved(name) || !Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) continue;
                long size = Files.size(entry);
                if (size > OnlineOfferValidation.MAX_BYTES) continue;
                if (files.size() >= 256 || (bytes += size) > 24 * 1024 * 1024)
                    throw new IllegalArgumentException("tooManyFiles");
                try {
                    var modified = Files.getLastModifiedTime(entry, LinkOption.NOFOLLOW_LINKS);
                    CachedFile cached = cache.get(name);
                    if (cached == null || cached.size != size || !cached.modified.equals(modified)) {
                        String content = read(name);
                        var rows = com.google.gson.JsonParser.parseString(content).getAsJsonArray();
                        cached = new CachedFile(size, modified, revision(content), rows.size(), IngredientPrices.index(rows));
                        cache.put(name, cached);
                    }
                    files.add(metadata(name, cached.revision, cached.count, traders));
                } catch (IllegalArgumentException | com.google.gson.JsonParseException ignored) {
                    // Ignore unrelated JSON and invalid files in the plugin directory.
                }
            }
        }
        cache.keySet().retainAll(files.stream().map(f -> f.get("file").getAsString()).toList());
        JsonObject result = new JsonObject();
        result.add("files", GSON.toJsonTree(files));
        return result;
    }

    JsonObject get(String file) throws IOException {
        return metadata(file, read(file), shop.listTraders(), true);
    }

    JsonObject write(String file, String content, String expectedRevision) throws IOException, SQLException {
        Path target = path(file);
        if (!editable(file)) throw new IllegalArgumentException("readOnly");
        boolean create = expectedRevision == null;
        if (create) {
            try (var entries = Files.list(root)) {
                if (entries.limit(1025).anyMatch(p -> file.equalsIgnoreCase(p.getFileName().toString())))
                    throw new IllegalArgumentException("fileExists");
            }
        } else if (!revision(read(file)).equals(expectedRevision)) throw new IllegalArgumentException("revisionConflict");

        checkCapacity(file, content);
        List<ShopOffer> replacements = validated(content);
        List<Trader> traders = shop.listTraders();
        List<Trader> assigned = traders.stream().filter(t -> assignment(t).equals(file)).toList();
        if (assigned.size() > 64 || (long) assigned.size() * replacements.size() > 10000)
            throw new IllegalArgumentException("tooManyOffers");
        if (!assigned.isEmpty()) {
            List<ShopOffer> previous = definitions(read(file));
            for (Trader trader : assigned) checkStock(trader, previous, replacements);
        }
        JsonObject response = metadata(file, content, traders, true);
        Path temporary = Files.createTempFile(root, ".shop-offers-", ".tmp");
        try {
            Files.writeString(temporary, content, StandardCharsets.UTF_8);
            if (!shop.onlineTraderManagementEnabled()) throw new IllegalStateException("disabled");
            if (create) Files.createLink(target, temporary);
            else {
                if (!revision(read(file)).equals(expectedRevision)) throw new IllegalArgumentException("revisionConflict");
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        cache.remove(file);
        shop.invalidateTraderManagement("files", null);
        for (Trader trader : assigned) shop.refreshTraderManagement(trader);
        return response;
    }

    private void checkCapacity(String target, String content) throws IOException {
        long bytes = content.getBytes(StandardCharsets.UTF_8).length;
        int count = 1;
        try (var entries = Files.list(root)) {
            List<Path> paths = entries.limit(1025).toList();
            if (paths.size() > 1024) throw new IllegalArgumentException("tooManyFiles");
            for (Path entry : paths) {
                String name = entry.getFileName().toString();
                if (name.equals(target) || !name.endsWith(".json") || reserved(name)
                        || !Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) continue;
                long size = Files.size(entry);
                if (size > OnlineOfferValidation.MAX_BYTES) continue;
                if (++count > 256 || (bytes += size) > 24 * 1024 * 1024)
                    throw new IllegalArgumentException("tooManyFiles");
            }
        }
    }

    List<ShopOffer> definitions(String content) {
        return OnlineOfferValidation.parse(content, () -> {
            try {
                return read("system-offers.complete.json");
            } catch (IOException ex) {
                throw new IllegalStateException("catalogUnavailable", ex);
            }
        });
    }

    List<ShopOffer> validated(String content) {
        if (GSON.toJson(content).getBytes(StandardCharsets.UTF_8).length > 3_900_000)
            throw new IllegalArgumentException("fileTooLarge");
        List<ShopOffer> offers = definitions(content);
        WalletBridge wallet = new WalletBridge(shop);
        for (ShopOffer offer : offers) {
            if (!offer.getCurrencyIdentifier().isBlank() && wallet.resolveCurrency(offer.getCurrencyIdentifier()) == null)
                throw new IllegalArgumentException("currency");
        }
        return offers;
    }

    /** The existing Shop loader reads the file on every trader lookup and initializes missing stock lazily. */
    void checkStock(Trader trader, List<ShopOffer> replacements) throws SQLException, IOException {
        checkStock(trader, definitions(read(assignment(trader))), replacements);
    }

    private void checkStock(Trader trader, List<ShopOffer> previousOffers, List<ShopOffer> replacements) throws SQLException {
        Map<String, ShopOffer> byId = new HashMap<>();
        for (ShopOffer offer : replacements) byId.put(offer.getId(), offer);
        Map<String, ShopOffer> previous = new HashMap<>();
        for (ShopOffer offer : previousOffers) previous.put(offer.getId(), offer);
        try (var query = connection.prepareStatement(
                "SELECT offer_id, stock FROM shop_offer_economy_state WHERE scope = ?")) {
            query.setString(1, trader.economyScope());
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    String id = rows.getString(1).trim().toLowerCase(Locale.ROOT);
                    ShopOffer old = previous.remove(id);
                    ShopOffer replacement = byId.get(id);
                    if (old == null && replacement != null) throw new IllegalArgumentException("orphanStock:" + id);
                    if (old != null) compatible(old, replacement, rows.getLong(2));
                }
            }
        }
        for (ShopOffer old : previous.values()) compatible(old, byId.get(old.getId()), old.getDefaultStock());
    }

    static void compatible(ShopOffer old, ShopOffer replacement, long stock) {
        if (replacement == null) {
            if (stock > 0) throw new IllegalArgumentException("stockRemoval:" + old.getId());
            return;
        }
        if (!old.getItemName().equalsIgnoreCase(replacement.getItemName())
                || old.getItemVariant() != replacement.getItemVariant())
            throw new IllegalArgumentException("itemIdentity:" + old.getId());
        if (replacement.getDefaultStockLimit() > 0 && stock > replacement.getDefaultStockLimit())
            throw new IllegalArgumentException("stockLimit:" + old.getId());
    }
}
