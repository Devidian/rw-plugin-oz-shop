package de.omegazirkel.risingworld.shop;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import de.omegazirkel.risingworld.Shop;
import net.risingworld.api.objects.Npc;
import net.risingworld.api.objects.Player;
import net.risingworld.api.definitions.Npcs;
import net.risingworld.api.utils.Quaternion;
import net.risingworld.api.utils.Vector3d;

/** Trader persistence and NPC invariants; Wallet money movement stays in ShopRuntime. */
public final class TraderService {
    private final Connection connection;

    public TraderService(Connection connection) {
        this.connection = connection;
        initialize();
    }

    public synchronized Optional<Trader> register(Npc npc, Player creator) {
        if (npc == null || creator == null || npc.getGlobalID() <= 0L) return Optional.empty();
        long id = npc.getGlobalID();
        Trader existing = find(id).orElse(null);
        String name = npc.getName();
        if (name == null || name.isBlank()) {
            name = "Trader-" + id;
            npc.setName(name);
        }
        applyNpcFlags(npc);
        Trader trader = existing == null
                ? new Trader(id, name, creator.getName(), System.currentTimeMillis(), "default-trader.json", true)
                : new Trader(id, name, existing.createdBy(), existing.createdAt(), existing.systemOffersFile(),
                        existing.pluginShopEnabled(), existing.factionId(), existing.currency());
        return save(trader) ? Optional.of(trader) : Optional.empty();
    }

    public synchronized Optional<Trader> registerFaction(Npc npc, Player creator, int factionId, String offerFile,
            String name) {
        if (npc == null || creator == null || factionId <= 0 || offerFile == null || offerFile.isBlank()
                || name == null || name.isBlank() || find(npc.getGlobalID()).isPresent()) return Optional.empty();
        npc.setName(name);
        applyNpcFlags(npc);
        Trader trader = new Trader(npc.getGlobalID(), name, creator.getName(), System.currentTimeMillis(),
                offerFile, false, factionId);
        return save(trader) ? Optional.of(trader) : Optional.empty();
    }

    public synchronized Optional<Trader> find(long npcId) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT npc_id, name, created_by, created_at, system_offers_file, plugin_shop_enabled, faction_id, currency_identifier
                FROM shop_traders WHERE npc_id = ?
                """)) {
            statement.setLong(1, npcId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(read(result)) : Optional.empty();
            }
        } catch (SQLException ex) {
            Shop.logger().error("Could not load trader " + npcId + ": " + ex.getMessage());
            return Optional.empty();
        }
    }

    public synchronized List<Trader> list() {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT npc_id, name, created_by, created_at, system_offers_file, plugin_shop_enabled, faction_id, currency_identifier
                FROM shop_traders ORDER BY name COLLATE NOCASE ASC, npc_id ASC
                """ ); ResultSet result = statement.executeQuery()) {
            java.util.ArrayList<Trader> traders = new java.util.ArrayList<>();
            while (result.next()) traders.add(read(result));
            return traders.stream().sorted(Comparator.comparing(Trader::name, String.CASE_INSENSITIVE_ORDER)
                    .thenComparingLong(Trader::npcId)).toList();
        } catch (SQLException ex) {
            Shop.logger().error("Could not list traders: " + ex.getMessage());
            return List.of();
        }
    }

    public synchronized int factionTraderCount(int factionId) {
        if (factionId <= 0) return 0;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM shop_traders WHERE faction_id = ?")) {
            statement.setInt(1, factionId);
            try (ResultSet rows = statement.executeQuery()) { return rows.next() ? rows.getInt(1) : 0; }
        } catch (SQLException ex) {
            Shop.logger().error("Could not count faction traders: " + ex.getMessage());
            return -1;
        }
    }

    public synchronized boolean factionTraderNameExists(int factionId, String name, long excludeNpcId) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM shop_traders WHERE faction_id = ? AND name = ? COLLATE NOCASE AND npc_id <> ? LIMIT 1")) {
            statement.setInt(1, factionId);
            statement.setString(2, name);
            statement.setLong(3, excludeNpcId);
            try (ResultSet rows = statement.executeQuery()) { return rows.next(); }
        } catch (SQLException ex) {
            Shop.logger().error("Could not check faction trader name: " + ex.getMessage());
            return true;
        }
    }

    public synchronized Optional<Trader> rename(long npcId, String name) {
        Trader old = find(npcId).orElse(null);
        if (old == null || old.factionId() > 0 || name == null || name.trim().isBlank()) return Optional.empty();
        Trader updated = new Trader(old.npcId(), name, old.createdBy(), old.createdAt(), old.systemOffersFile(),
                old.pluginShopEnabled(), old.factionId(), old.currency());
        return save(updated) ? Optional.of(updated) : Optional.empty();
    }

    public synchronized Optional<Trader> renameFaction(long npcId, String name, String file, SystemOfferEditor editor) {
        Trader old = find(npcId).orElse(null);
        if (old == null || old.factionId() <= 0 || name == null || name.isBlank() || file == null || file.isBlank()
                || editor == null || factionTraderNameExists(old.factionId(), name, npcId)
                || !editor.rename(old.systemOffersFile(), file))
            return Optional.empty();
        Trader updated = new Trader(old.npcId(), name, old.createdBy(), old.createdAt(), file, false, old.factionId(), old.currency());
        if (save(updated)) return Optional.of(updated);
        if (!editor.rename(file, old.systemOffersFile())) Shop.logger().error("Faction trader file rename rollback failed for " + npcId);
        return Optional.empty();
    }

    public synchronized Optional<Trader> setSystemOffersFile(long npcId, String file) {
        Trader old = find(npcId).orElse(null);
        if (old == null || old.factionId() > 0) return Optional.empty();
        Trader updated = new Trader(old.npcId(), old.name(), old.createdBy(), old.createdAt(), file,
                old.pluginShopEnabled(), old.factionId(), old.currency());
        return save(updated) ? Optional.of(updated) : Optional.empty();
    }

    public synchronized Optional<Trader> setPluginShopEnabled(long npcId, boolean enabled) {
        Trader old = find(npcId).orElse(null);
        if (old == null || old.factionId() > 0) return Optional.empty();
        Trader updated = new Trader(old.npcId(), old.name(), old.createdBy(), old.createdAt(), old.systemOffersFile(),
                enabled, old.factionId(), old.currency());
        return save(updated) ? Optional.of(updated) : Optional.empty();
    }

    public synchronized Optional<Trader> setCurrency(long npcId, String currency) {
        Trader old = find(npcId).orElse(null);
        if (old == null) return Optional.empty();
        Trader updated = new Trader(old.npcId(), old.name(), old.createdBy(), old.createdAt(), old.systemOffersFile(),
                old.pluginShopEnabled(), old.factionId(), currency);
        return save(updated) ? Optional.of(updated) : Optional.empty();
    }

    public synchronized boolean delete(long npcId) {
        try (PreparedStatement appearance = connection.prepareStatement("DELETE FROM shop_trader_clothing WHERE npc_id = ?")) {
            appearance.setLong(1, npcId); appearance.executeUpdate();
        } catch (SQLException ex) { Shop.logger().error("Could not remove trader clothing: " + ex.getMessage()); return false; }
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM shop_traders WHERE npc_id = ?")) {
            statement.setLong(1, npcId);
            return statement.executeUpdate() == 1;
        } catch (SQLException ex) {
            Shop.logger().error("Could not remove trader " + npcId + ": " + ex.getMessage());
            return false;
        }
    }

    /** Only explicit positioning saves write a transform. Ordinary trader updates leave it intact. */
    public synchronized boolean saveTransform(long npcId, Vector3d position, Quaternion rotation) {
        if (!Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)
                || !Float.isFinite(rotation.x) || !Float.isFinite(rotation.y)
                || !Float.isFinite(rotation.z) || !Float.isFinite(rotation.w)) return false;
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO shop_trader_transforms(npc_id, x, y, z, qx, qy, qz, qw)
                SELECT npc_id, ?, ?, ?, ?, ?, ?, ? FROM shop_traders WHERE npc_id = ?
                ON CONFLICT(npc_id) DO UPDATE SET x=excluded.x, y=excluded.y, z=excluded.z,
                    qx=excluded.qx, qy=excluded.qy, qz=excluded.qz, qw=excluded.qw
                """)) {
            if (!connection.getAutoCommit()) return false;
            statement.setDouble(1, position.x);
            statement.setDouble(2, position.y);
            statement.setDouble(3, position.z);
            statement.setFloat(4, rotation.x);
            statement.setFloat(5, rotation.y);
            statement.setFloat(6, rotation.z);
            statement.setFloat(7, rotation.w);
            statement.setLong(8, npcId);
            return statement.executeUpdate() == 1;
        } catch (SQLException ex) {
            Shop.logger().error("Could not save trader transform " + npcId + ": " + ex.getMessage());
            return false;
        }
    }

    record Transform(Vector3d position, Quaternion rotation) {}

    synchronized Optional<Transform> transform(long npcId) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT x, y, z, qx, qy, qz, qw FROM shop_trader_transforms WHERE npc_id = ?
                """)) {
            statement.setLong(1, npcId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return Optional.empty();
                return Optional.of(new Transform(
                        new Vector3d(row.getDouble("x"), row.getDouble("y"), row.getDouble("z")),
                        new Quaternion(row.getFloat("qx"), row.getFloat("qy"), row.getFloat("qz"), row.getFloat("qw"))));
            }
        } catch (SQLException ex) {
            Shop.logger().error("Could not load trader transform " + npcId + ": " + ex.getMessage());
            return Optional.empty();
        }
    }

    public void restoreTransform(Npc npc) {
        transform(npc.getGlobalID()).ifPresent(saved -> {
            npc.setPosition(saved.position());
            npc.setRotation(saved.rotation());
        });
    }

    public synchronized boolean saveClothing(long npcId, byte[] clothing) {
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO shop_trader_clothing(npc_id,clothing) VALUES(?,?) ON CONFLICT(npc_id) DO UPDATE SET clothing=excluded.clothing")) {
            statement.setLong(1, npcId); statement.setBytes(2, clothing); return statement.executeUpdate() == 1;
        } catch (SQLException ex) { Shop.logger().error("Could not save trader clothing: " + ex.getMessage()); return false; }
    }
    public synchronized byte[] clothing(long npcId) {
        try (PreparedStatement statement = connection.prepareStatement("SELECT clothing FROM shop_trader_clothing WHERE npc_id=?")) {
            statement.setLong(1, npcId);
            try (ResultSet result = statement.executeQuery()) { return result.next() ? result.getBytes(1) : null; }
        } catch (SQLException ex) { Shop.logger().error("Could not load trader clothing: " + ex.getMessage()); return null; }
    }

    public void applyNpcFlags(Npc npc) {
        if (npc == null) return;
        npc.setLocked(true);
        npc.setStatic(false);
        npc.setBehaviour(Npcs.Behaviour.Dummy);
        npc.setInteractable(true);
        npc.setInvincible(true);
    }

    /** Settles trader-only automatic stock movement before persisting the stock delta. */
    public ShopEconomyStore.ScopeTickResult reconcileEconomy(Trader trader, List<ShopOffer> offers, ShopEconomyStore economy, WalletBridge wallet,
            String currencyIdentifier, boolean dynamicEconomyEnabled, boolean force) {
        if (trader != null && trader.factionId() > 0)
            return new ShopEconomyStore.ScopeTickResult(trader.economyScope(), List.of(), 0L);
        if (trader == null || economy == null || wallet == null || currencyIdentifier == null || currencyIdentifier.isBlank())
            return new ShopEconomyStore.ScopeTickResult(trader == null ? "" : trader.economyScope(), List.of(), 0L);
        economy.initializeScope(trader.economyScope());
        boolean scopeDue = economy.scopeTickDue(trader.economyScope());
        if (!force && !scopeDue)
            return new ShopEconomyStore.ScopeTickResult(trader.economyScope(), List.of(), 0L);
        long now = System.currentTimeMillis();
        long scheduledAt = economy.nextScopeTickAt(trader.economyScope());
        List<ShopEconomyStore.OfferTick> changes = new java.util.ArrayList<>();
        int failedOffers = 0;
        for (ShopOffer offer : offers) {
            if (offer == null || !offer.isSystemOffer()) continue;
            String currency = offer.getCurrencyIdentifier().isBlank() ? currencyIdentifier : offer.getCurrencyIdentifier();
            ShopEconomyStore.EconomyState state = economy.stateForWithoutTick(trader.economyScope(), offer);
            long stock = state.stock();
            long drain = ShopEconomyStore.automaticDrainEnabled(offer)
                    ? Math.min(automaticDrainBase(offer, stock, state.targetStock()),
                            ShopEconomyStore.stockDrainAmount(stock, offer.getDrainPercent(),
                                    offer.getDrainMax(), 1.0d)) : 0L;
            long restock = ShopEconomyStore.automaticRestockEnabled(offer)
                    ? Math.min(Math.max(0L, state.targetStock() - stock),
                            ShopEconomyStore.fixedRestockAmount(offer.getRestockMax(), 1.0d)) : 0L;
            if (restock <= 0L && ShopEconomyStore.minimumSystemRestockEnabled(offer, state.refillRate())) {
                restock = Math.min(Math.max(0L, state.targetStock() - stock), 1L);
            }
            if (drain > 0L) {
                long value = DynamicEconomyPricing.outboundValue(offer, state, drain, dynamicEconomyEnabled);
                if (value > 0L && !wallet.transferWorldToSystemIdempotent(trader.accountId(), value,
                        "Trader drain: " + offer.getId(), currency,
                        "OZ - Shop", "trader:" + trader.npcId() + ":drain:" + offer.getId() + ":"
                                + scheduledAt).success()) {
                    failedOffers++;
                    continue;
                }
                stock -= drain;
            }
            if (restock > 0L) {
                long value = safeValue(restock, offer.getBasePrice());
                if (value > 0L) {
                    WalletBridge.WalletTransferCallResult payment = wallet.transferSystemToSystemIdempotent(
                            trader.accountId(), wallet.worldSystemAccountId(), value, "Trader restock: " + offer.getId(),
                            currency, "OZ - Shop", "trader:" + trader.npcId() + ":restock:" + offer.getId()
                                    + ":" + scheduledAt);
                    if (!payment.success()) {
                        failedOffers++;
                        restock = 0L;
                    }
                }
                stock += restock;
            }
            if (drain > 0L || restock > 0L) {
                if (economy.configure(trader.economyScope(), offer.getId(), stock, state.drainRate(), state.refillRate()))
                    changes.add(new ShopEconomyStore.OfferTick(offer.getId(), state.stock(), stock));
                else failedOffers++;
            }
        }
        economy.completeScopeTick(trader.economyScope());
        return new ShopEconomyStore.ScopeTickResult(trader.economyScope(), List.copyOf(changes), now, failedOffers);
    }

    static long automaticDrainBase(ShopOffer offer, long stock, long targetStock) {
        long safeStock = Math.max(0L, stock);
        if (ShopEconomyStore.automaticDrainEnabled(offer) && targetStock >= 0L) {
            return Math.max(0L, safeStock - targetStock);
        }
        return 0L;
    }

    public static boolean hasSufficientBasePayoutBalance(long traderBalance, long basePayout) {
        return Math.max(0L, traderBalance) >= Math.max(0L, basePayout);
    }

    private static long safeValue(long amount, double basePrice) {
        if (amount <= 0L || basePrice <= 0.0d || !Double.isFinite(basePrice)) return 0L;
        double value = amount * basePrice;
        return value >= Long.MAX_VALUE ? Long.MAX_VALUE : Math.max(0L, (long) Math.floor(value));
    }

    private void initialize() {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS shop_traders (
                        npc_id BIGINT PRIMARY KEY,
                        name TEXT NOT NULL,
                        created_by TEXT NOT NULL,
                        created_at BIGINT NOT NULL,
                        system_offers_file TEXT NOT NULL DEFAULT 'default-trader.json',
                        plugin_shop_enabled INTEGER NOT NULL DEFAULT 1,
                        faction_id INTEGER NOT NULL DEFAULT 0
                    )
                    """);
            boolean found = false;
            boolean hasCurrency = false;
            try (ResultSet columns = statement.executeQuery("PRAGMA table_info(shop_traders)")) {
                while (columns.next()) {
                    if ("faction_id".equalsIgnoreCase(columns.getString("name"))) found = true;
                    if ("currency_identifier".equalsIgnoreCase(columns.getString("name"))) hasCurrency = true;
                }
            }
            if (!hasCurrency) statement.execute("ALTER TABLE shop_traders ADD COLUMN currency_identifier TEXT");
            if (!found) statement.execute("ALTER TABLE shop_traders ADD COLUMN faction_id INTEGER NOT NULL DEFAULT 0");
            statement.execute("CREATE TABLE IF NOT EXISTS shop_trader_clothing (npc_id BIGINT PRIMARY KEY, clothing BLOB NOT NULL)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS shop_trader_transforms (
                        npc_id BIGINT PRIMARY KEY,
                        x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,
                        qx REAL NOT NULL, qy REAL NOT NULL, qz REAL NOT NULL, qw REAL NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TRIGGER IF NOT EXISTS shop_trader_transform_cleanup
                    AFTER DELETE ON shop_traders BEGIN
                        DELETE FROM shop_trader_transforms WHERE npc_id = OLD.npc_id;
                    END
                    """);
        } catch (SQLException ex) {
            Shop.logger().error("Could not initialize trader database: " + ex.getMessage());
        }
    }

    private boolean save(Trader trader) {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO shop_traders(npc_id, name, created_by, created_at, system_offers_file, plugin_shop_enabled, faction_id, currency_identifier)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(npc_id) DO UPDATE SET name=excluded.name, system_offers_file=excluded.system_offers_file,
                    plugin_shop_enabled=excluded.plugin_shop_enabled, faction_id=excluded.faction_id,
                    currency_identifier=excluded.currency_identifier
                """)) {
            statement.setLong(1, trader.npcId());
            statement.setString(2, trader.name());
            statement.setString(3, trader.createdBy());
            statement.setLong(4, trader.createdAt());
            statement.setString(5, trader.systemOffersFile());
            statement.setInt(6, trader.pluginShopEnabled() ? 1 : 0);
            statement.setInt(7, trader.factionId());
            statement.setString(8, trader.currency());
            statement.executeUpdate();
            return true;
        } catch (SQLException ex) {
            Shop.logger().error("Could not save trader " + trader.npcId() + ": " + ex.getMessage());
            return false;
        }
    }

    private static Trader read(ResultSet result) throws SQLException {
        return new Trader(result.getLong("npc_id"), result.getString("name"), result.getString("created_by"),
                result.getLong("created_at"), result.getString("system_offers_file"),
                result.getInt("plugin_shop_enabled") != 0, result.getInt("faction_id"), result.getString("currency_identifier"));
    }
}
