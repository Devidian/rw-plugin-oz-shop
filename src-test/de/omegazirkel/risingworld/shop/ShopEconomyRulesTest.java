package de.omegazirkel.risingworld.shop;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import net.risingworld.api.definitions.Items.Modifier;

public class ShopEconomyRulesTest {
    @Test
    public void currencyAssignmentsPersistAcrossTraderEditsAndDefaultChanges() throws Exception {
        assertEquals("RWC", ShopZone.currencyFor(null, null, "", "RWC"));
        assertEquals("OZGC", ShopZone.currencyFor(null, "OZGC", "", "RWC"));
        assertEquals("OZSC", ShopZone.currencyFor("OZSC", "OZGC", "", "RWC"));
        assertEquals("RWC", ShopZone.currencyFor("", "OZGC", "", "RWC"));
        assertEquals("OZSC", ShopZone.currencyFor("", "OZGC", "", "OZSC"));
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            TraderService service = new TraderService(connection);
            try (var statement = connection.createStatement()) {
                statement.executeUpdate("""
                        INSERT INTO shop_traders(npc_id, name, created_by, created_at)
                        VALUES (7, 'Trader', 'Admin', 1)
                        """);
            }
            assertEquals(null, service.find(7).orElseThrow().currency());
            assertEquals("OZSC", service.setCurrency(7, "OZSC").orElseThrow().currency());
            assertEquals("OZSC", service.rename(7, "Renamed").orElseThrow().currency());
            assertEquals("OZSC", new TraderService(connection).find(7).orElseThrow().currency());
            assertEquals("", service.setCurrency(7, "").orElseThrow().currency());
            assertEquals("", new TraderService(connection).find(7).orElseThrow().currency());
        }
    }

    @Test
    public void currencySnapshotRetainsPluginCallbacksAndPriceResolvers() {
        ShopOffer offer = new ShopOffer("test", "Offer", "", 4L, "", "", "test", true, false,
                (player, item) -> ShopPurchaseResult.success("Paid", item), (player, item) -> 7L);
        offer.setPurchaseContextCallback(context -> ShopPurchaseResult.success("Paid", context.offer()));
        offer.setPurchasePolicy((player, item, amount) -> ShopPurchaseAuthorization.allowPlayer());
        ShopOffer priced = offer.withCurrency("OZGC");
        assertEquals("", offer.getCurrencyIdentifier());
        assertEquals("OZGC", priced.getCurrencyIdentifier());
        assertEquals(7L, priced.getPrice(null));
        assertEquals(offer.getCallback(), priced.getCallback());
        assertEquals(offer.getContextCallback(), priced.getContextCallback());
        assertEquals(offer.getPurchasePolicy(), priced.getPurchasePolicy());
    }

    @Test
    public void factionStockReservationsAreDurableAndNeverOversellOrCreateUnpaidStock() throws Exception {
        ShopOffer offer = offer(ShopStockMode.PLAYER_SUPPLIED);
        String scope = "trader:47";
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection);
            assertFalse(store.reserveFactionStock(scope, offer, "OUT", "missing"));
            store.initializeFactionOffer(scope, offer);
            assertEquals(0L, store.stateForWithoutTick(scope, offer).stock());
            assertTrue(store.reserveFactionStock(scope, offer, "IN", "buy-1"));
            assertEquals(0L, store.stateForWithoutTick(scope, offer).stock());
            assertFalse(store.reserveFactionStock(scope, offer, "OUT", "sell-early"));
            assertTrue(store.finishFactionStock("buy-1", true));
            assertEquals(1L, store.stateForWithoutTick(scope, offer).stock());
            assertTrue(store.reserveFactionStock(scope, offer, "OUT", "sell-1"));
            assertFalse(store.reserveFactionStock(scope, offer, "OUT", "sell-2"));
            assertTrue(store.finishFactionStock("sell-1", false));
            assertEquals(1L, store.stateForWithoutTick(scope, offer).stock());
            assertTrue(store.reserveFactionStock(scope, offer, "OUT", "sell-3"));
            assertTrue(store.finishFactionStock("sell-3", true));
            assertEquals(0L, store.stateForWithoutTick(scope, offer).stock());
            assertFalse(store.hasPendingFactionOperations(scope, null));
        }
    }

    @Test
    public void factionTraderScopeRejectsDirectStockConfiguration() throws Exception {
        ShopOffer offer = offer(ShopStockMode.PLAYER_SUPPLIED);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection);
            new TraderService(connection);
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO shop_traders(npc_id,name,created_by,created_at,system_offers_file,plugin_shop_enabled,faction_id)
                    VALUES(47,'Mara','Officer',1,'faction.Test.Mara.json',0,12)
                    """)) { statement.executeUpdate(); }
            store.initializeFactionOffer("trader:47", offer);
            assertFalse(store.configure("trader:47", offer.getId(), 100L, 0.0d, 0.0d));
            store.recordSystemBuy("trader:47", 1L, offer, 100L);
            assertEquals(0L, store.stateForWithoutTick("trader:47", offer).stock());
        }
    }
    @Test
    public void durabilityAdjustedPayoutIsLinearPerItemAndFloorsWholeCurrency() {
        assertEquals(100L, ShopService.durabilityAdjustedPayout(100L, 100, 100));
        assertEquals(10L, ShopService.durabilityAdjustedPayout(100L, 10, 100));
        assertEquals(3L, ShopService.durabilityAdjustedPayout(35L, 10, 100));
        assertEquals(0L, ShopService.durabilityAdjustedPayout(100L, 0, 100));
        assertEquals(100L, ShopService.durabilityAdjustedPayout(100L, 0, 0));
    }

    @Test
    public void stackPayoutRetainsFractionalUnitValueUntilTheWholeStackIsTotaled() {
        double unitPayout = 25L / 100.0d;

        assertEquals(25L, (long) Math.floor(
                ShopService.conditionAdjustedPayoutExact(unitPayout, 0, 0, Modifier.Normal) * 100));
    }

    @Test
    public void modifierAdjustedPayoutUsesDefinedBrokenNormalAndGodlyBounds() {
        assertEquals(10L, ShopService.conditionAdjustedPayout(100L, 100, 100, Modifier.Broken));
        assertEquals(100L, ShopService.conditionAdjustedPayout(100L, 100, 100, Modifier.Normal));
        assertEquals(1_000L, ShopService.conditionAdjustedPayout(100L, 100, 100, Modifier.Godly));
        assertTrue(ShopService.modifierPayoutMultiplier(Modifier.Shoddy) < 1.0d);
        assertTrue(ShopService.modifierPayoutMultiplier(Modifier.Nice) > 1.0d);
    }

    @Test
    public void modifierPayoutStillAppliesWhenTheItemHasNoDurabilityDefinition() {
        assertTrue(ShopService.conditionAdjustedPayout(100L, 0, 0, Modifier.Godly) > 100L);
    }

    @Test
    public void automaticTicksOnlyRunForSuppliedModes() {
        assertFalse(ShopEconomyStore.automaticTicksEnabled(offer(ShopStockMode.STATIC)));
        assertFalse(ShopEconomyStore.automaticTicksEnabled(offer(ShopStockMode.PLAYER_SUPPLIED)));
        assertTrue(ShopEconomyStore.automaticTicksEnabled(offer(ShopStockMode.LOOT)));
        assertTrue(ShopEconomyStore.automaticTicksEnabled(offer(ShopStockMode.SYSTEM_SUPPLIED)));
        assertTrue(ShopEconomyStore.automaticTicksEnabled(offer(ShopStockMode.HYBRID)));
        assertFalse(ShopEconomyStore.automaticDrainEnabled(offer(ShopStockMode.SYSTEM_SUPPLIED)));
        assertTrue(ShopEconomyStore.automaticRestockEnabled(offer(ShopStockMode.SYSTEM_SUPPLIED)));
        assertTrue(ShopEconomyStore.automaticDrainEnabled(offer(ShopStockMode.HYBRID)));
        assertTrue(ShopEconomyStore.automaticRestockEnabled(offer(ShopStockMode.HYBRID)));
        assertTrue(ShopEconomyStore.automaticDrainEnabled(offer(ShopStockMode.LOOT)));
        assertFalse(ShopEconomyStore.automaticRestockEnabled(offer(ShopStockMode.LOOT)));
    }

    @Test
    public void drainUsesCurrentStockAndRestockUsesFixedPerTickAmount() {
        assertEquals(50L, ShopEconomyStore.stockDrainAmount(1_000L, 10.0d, 50L, 1.0d));
        assertEquals(50L, ShopEconomyStore.stockDrainAmount(100L, 50.0d, 50L, 1.0d));
        assertEquals(1L, ShopEconomyStore.stockDrainAmount(10L, 1.0d, 5L, 1.0d));
        assertEquals(2L, ShopEconomyStore.stockDrainAmount(100L, 100.0d, 2L, 1.0d));
        assertEquals(0L, ShopEconomyStore.stockDrainAmount(10L, 0.0d, 5L, 1.0d));
        assertEquals(0L, ShopEconomyStore.stockDrainAmount(1_000L, 10.0d, 50L, 0.5d));
        assertEquals(0L, ShopEconomyStore.fixedRestockAmount(5L, 0.5d));
        assertEquals(120L, ShopEconomyStore.fixedRestockAmount(5L, 24.0d));
        assertEquals(5L, ShopEconomyStore.fixedRestockAmount(5L, 1.0d));
        assertEquals(50L, ShopEconomyStore.fixedRestockAmount(5L, 10.0d));
    }

    @Test
    public void drainUsesTheConfiguredEconomyIntervalLikeRestock() throws Exception {
        long[] now = { 1_000L };
        ShopOffer offer = offer(ShopStockMode.LOOT).economyConfigCopy(100L, 100L, 0.0d, 0.0d,
                ShopStockMode.LOOT, 0.25d, 4.0d, 25.0d, 10.0d, 0L, 0L, 0L, 0L);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection, () -> now[0]);
            store.setTickIntervalHours(2);
            store.configure("global", offer.getId(), 120L, 0.0d, 0.0d);
            setLastTick(connection, offer.getId(), now[0]);

            now[0] += 3_600_000L;
            store.applyTicks(java.util.List.of(offer), java.util.List.of());
            assertEquals(120L, store.stateFor("global", offer).stock());

            now[0] += 3_600_000L;
            store.applyTicks(java.util.List.of(offer), java.util.List.of());
            assertEquals(100L, store.stateFor("global", offer).stock());
        }
    }

    @Test
    public void tickStatusUsesTheConfiguredEconomyIntervalForDrainAndRestock() throws Exception {
        long[] now = { 1_000L };
        ShopOffer offer = offer(ShopStockMode.HYBRID);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection, () -> now[0]);
            store.setTickIntervalHours(2);
            store.configure("global", offer.getId(), 50L, 0.0d, 0.0d);
            setLastTick(connection, offer.getId(), now[0]);

            ShopEconomyStore.EconomyTickStatus status = store.tickStatusFor("global", offer);

            assertEquals(7_201_000L, status.nextDrainAt());
            assertEquals(7_201_000L, status.nextRestockAt());
        }
    }

    @Test
    public void fixedRestockAddsItsConfiguredAmountEachTick() throws Exception {
        long[] now = { 1_000L };
        ShopOffer offer = offer(ShopStockMode.SYSTEM_SUPPLIED).economyConfigCopy(10L, 10L, 0.0d, 0.0d,
                ShopStockMode.SYSTEM_SUPPLIED, 0.25d, 4.0d, 25.0d, 0.0d, 0L, 1L, 0L, 0L);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection, () -> now[0]);
            store.configure("global", offer.getId(), 0L, 0.0d, 0.0d);
            setLastTick(connection, offer.getId(), now[0]);

            now[0] += 3_600_000L;
            store.applyTicks(java.util.List.of(offer), java.util.List.of());
            assertEquals(1L, store.stateFor("global", offer).stock());
            assertEquals(now[0], lastTick(connection, offer.getId()));
        }
    }

    @Test
    public void lootTicksDrainButNeverRestock() throws Exception {
        long[] now = { 1_000L };
        ShopOffer offer = offer(ShopStockMode.LOOT).economyConfigCopy(10L, 10L, 0.0d, 0.0d,
                ShopStockMode.LOOT, 0.25d, 4.0d, 25.0d, 10.0d, 5L, 5L, 0L, 0L);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection, () -> now[0]);
            store.configure("global", offer.getId(), 0L, 0.0d, 0.0d);
            setLastTick(connection, offer.getId(), now[0]);

            now[0] += 3_600_000L;
            store.applyTicks(java.util.List.of(offer), java.util.List.of());

            assertEquals(0L, store.stateFor("global", offer).stock());
        }
    }

    @Test
    public void zoneAndGlobalTicksKeepStockOnTheCorrectSideOfTarget() throws Exception {
        long[] now = { 1_000L };
        ShopOffer system = offer(ShopStockMode.SYSTEM_SUPPLIED);
        ShopOffer hybrid = offer(ShopStockMode.HYBRID);
        ShopOffer loot = offer(ShopStockMode.LOOT);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection, () -> now[0]);
            store.configure("global", system.getId(), 5L, 0.0d, 0.0d);
            store.configure("area:42", hybrid.getId(), 15L, 0.0d, 0.0d);
            store.configure("area:42", loot.getId(), 5L, 0.0d, 0.0d);
            setLastTick(connection, system.getId(), now[0]);
            setLastTick(connection, "area:42", hybrid.getId(), now[0]);
            setLastTick(connection, "area:42", loot.getId(), now[0]);
            assertEquals(15L, store.stateForWithoutTick("area:42", hybrid).stock());

            now[0] += 3_600_000L;
            store.applyTicks(java.util.List.of(system, hybrid, loot),
                    java.util.List.of(new ShopZone(42L, "Test", "admin", now[0])));

            assertEquals(6L, store.stateFor("global", system).stock());
            assertEquals(14L, store.stateFor("area:42", hybrid).stock());
            assertEquals(5L, store.stateFor("area:42", loot).stock());
        }
    }

    @Test
    public void scopeReconciliationCommitsAllChangedOffersWithOneScopeTimestamp() throws Exception {
        long[] now = { 1_000L };
        ShopOffer first = offer(ShopStockMode.SYSTEM_SUPPLIED);
        ShopOffer second = new ShopOffer("second", "Second", "", "stone", (short) 0, 0, 1, 10.0d, 0L, 0L,
                "COINS", "", "", "system", "system", true, false, true, 1L, 10L, 20L, 0.0d, 0.0d,
                ShopStockMode.SYSTEM_SUPPLIED, 0.25d, 4.0d, 25.0d, 10.0d, 5L, 1L, 10L, 20L, null, null);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection, () -> now[0]);
            store.configure("global", first.getId(), 5L, 0.0d, 0.0d);
            store.configure("global", second.getId(), 5L, 0.0d, 0.0d);
            setLastTick(connection, first.getId(), now[0]); setLastTick(connection, second.getId(), now[0]);
            now[0] += 3_600_000L;
            ShopEconomyStore.ScopeTickResult result = store.reconcile(java.util.List.of(first, second), java.util.List.of()).get(0);
            assertEquals(2, result.changes().size());
            assertEquals(6L, store.stateForWithoutTick("global", first).stock());
            assertEquals(6L, store.stateForWithoutTick("global", second).stock());
            try (PreparedStatement statement = connection.prepareStatement("SELECT last_tick_at FROM shop_economy_scope_ticks WHERE scope = 'global'")) {
                try (java.sql.ResultSet rows = statement.executeQuery()) { assertTrue(rows.next()); assertEquals(now[0], rows.getLong(1)); }
            }
        }
    }

    @Test
    public void immediateScopeTickMakesTheSharedCountdownDue() throws Exception {
        long[] now = { 7_200_000L };
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection, () -> now[0]);
            store.setTickIntervalHours(1);
            store.initializeScope("trader:joe");

            store.requestImmediateScopeTick("trader:joe");

            assertTrue(store.scopeTickDue("trader:joe"));
            assertEquals(now[0], store.nextScopeTickAt("trader:joe"));
        }
    }

    private static void setLastTick(Connection connection, String offerId, long tick) throws Exception {
        setLastTick(connection, "global", offerId, tick);
    }

    private static void setLastTick(Connection connection, String scope, String offerId, long tick) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE shop_offer_economy_state SET last_tick_at = ? WHERE scope = ? AND offer_id = ?")) {
            statement.setLong(1, tick);
            statement.setString(2, scope);
            statement.setString(3, offerId);
            statement.executeUpdate();
        }
    }

    private static long lastTick(Connection connection, String offerId) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT last_tick_at FROM shop_offer_economy_state WHERE scope = 'global' AND offer_id = ?")) {
            statement.setString(1, offerId);
            try (java.sql.ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    @Test
    public void legacyFlagsRemainCompatibleButNewFlagWins() {
        Map<String, Object> legacy = new HashMap<>();
        legacy.put("buyEnabled", true);
        assertTrue(SystemOfferFile.enabledValue(legacy));

        legacy.put("isEnabled", false);
        assertFalse(SystemOfferFile.enabledValue(legacy));
    }

    @Test
    public void stockModesDefinePlayerSellCapability() {
        assertFalse(offer(ShopStockMode.STATIC).canPlayerSellToSystem());
        assertFalse(offer(ShopStockMode.SYSTEM_SUPPLIED).canPlayerSellToSystem());
        assertTrue(offer(ShopStockMode.PLAYER_SUPPLIED).canPlayerSellToSystem());
        assertTrue(offer(ShopStockMode.LOOT).canPlayerSellToSystem());
        assertTrue(offer(ShopStockMode.HYBRID).canPlayerSellToSystem());
    }

    @Test
    public void traderDrainOnlyUsesStockAboveTargetIncludingZero() {
        for (ShopStockMode mode : List.of(ShopStockMode.LOOT, ShopStockMode.HYBRID)) {
            ShopOffer offer = offer(mode);
            assertEquals(0L, TraderService.automaticDrainBase(offer, 0L, 0L));
            assertEquals(1L, TraderService.automaticDrainBase(offer, 1L, 0L));
            assertEquals(0L, TraderService.automaticDrainBase(offer, 10L, 10L));
            assertEquals(1L, TraderService.automaticDrainBase(offer, 11L, 10L));
        }
        assertEquals(0L, TraderService.automaticDrainBase(offer(ShopStockMode.SYSTEM_SUPPLIED), 10L, 10L));
    }

    @Test
    public void traderDrainPersistsOnlyAfterWalletSettlementForZeroAndPositiveTargets() throws Exception {
        for (ShopStockMode mode : List.of(ShopStockMode.LOOT, ShopStockMode.HYBRID)) {
            for (long target : new long[] { 0L, 10L }) {
                ShopOffer configured = offer(mode).economyConfigCopy(target, target + 20L, 0.0d, 0.0d,
                        mode, 0.25d, 4.0d, 25.0d, 100.0d, 1L, 0L, 0L, 0L);
                try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
                    Trader trader = new Trader(1L, "Test", "Test", 1L, "test.json", true);
                    TraderService service = new TraderService(connection);
                    ShopEconomyStore store = new ShopEconomyStore(connection);
                    assertTrue(store.configure(trader.economyScope(), configured.getId(), target + 1L, 0.0d, 0.0d));
                    WalletBridge failedWallet = new WalletBridge(null) {
                        @Override
                        public WalletTransferCallResult transferWorldToSystemIdempotent(String payeeAccountId,
                                long value, String reason, String currencyIdentifier, String pluginIdentifier,
                                String correlationId) {
                            return new WalletTransferCallResult(false, "failed", correlationId);
                        }
                    };
                    assertTrue(service.reconcileEconomy(trader, List.of(configured), store, failedWallet,
                            "COINS", false, true).changes().isEmpty());
                    assertEquals(target + 1L, store.stateForWithoutTick(trader.economyScope(), configured).stock());

                    WalletBridge successfulWallet = new WalletBridge(null) {
                        @Override
                        public WalletTransferCallResult transferWorldToSystemIdempotent(String payeeAccountId,
                                long value, String reason, String currencyIdentifier, String pluginIdentifier,
                                String correlationId) {
                            return new WalletTransferCallResult(true, "", correlationId);
                        }
                    };
                    assertEquals(1, service.reconcileEconomy(trader, List.of(configured), store, successfulWallet,
                            "COINS", false, true).changes().size());
                    assertEquals(target, store.stateForWithoutTick(trader.economyScope(), configured).stock());
                }
            }
        }
    }

    @Test
    public void lowPercentTraderDrainReachesZeroOnlyAfterWalletSettlement() throws Exception {
        for (ShopStockMode mode : List.of(ShopStockMode.LOOT, ShopStockMode.HYBRID)) {
            ShopOffer hammer = offer(mode).economyConfigCopy(0L, 20L, 0.0d, 0.0d,
                    mode, 0.25d, 4.0d, 25.0d, 1.0d, 5L, 2L, 0L, 0L);
            try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
                long[] now = { System.currentTimeMillis() };
                ShopEconomyStore store = new ShopEconomyStore(connection, () -> now[0]);
                TraderService service = new TraderService(connection);
                Trader theresa = new Trader(1L, "Theresa", "Test", 1L, "test.json", true);
                assertTrue(store.configure(theresa.economyScope(), hammer.getId(), 10L, 0.0d, 0.0d));
                now[0] = System.currentTimeMillis() + 1_000L;
                store.initializeScope(theresa.economyScope());
                AtomicInteger walletCalls = new AtomicInteger();
                WalletBridge wallet = new WalletBridge(null) {
                    @Override
                    public WalletTransferCallResult transferWorldToSystemIdempotent(String payeeAccountId,
                            long value, String reason, String currencyIdentifier, String pluginIdentifier,
                            String correlationId) {
                        return new WalletTransferCallResult(walletCalls.incrementAndGet() > 1, "", correlationId);
                    }
                };

                assertTrue(service.reconcileEconomy(theresa, List.of(hammer), store, wallet,
                        "COINS", false, false).changes().isEmpty());
                assertEquals(10L, store.stateForWithoutTick(theresa.economyScope(), hammer).stock());
                assertEquals(0, walletCalls.get());

                now[0] += 3_600_000L;
                assertTrue(service.reconcileEconomy(theresa, List.of(hammer), store, wallet,
                        "COINS", false, false).changes().isEmpty());
                assertEquals(10L, store.stateForWithoutTick(theresa.economyScope(), hammer).stock());
                assertEquals(1, walletCalls.get());

                for (long expectedStock = 9L; expectedStock >= 0L; expectedStock--) {
                    now[0] += 3_600_000L;
                    assertEquals(1, service.reconcileEconomy(theresa, List.of(hammer), store, wallet,
                            "COINS", false, false).changes().size());
                    assertEquals(expectedStock, store.stateForWithoutTick(theresa.economyScope(), hammer).stock());
                }
                assertEquals(11, walletCalls.get());
                now[0] += 3_600_000L;
                assertTrue(service.reconcileEconomy(theresa, List.of(hammer), store, wallet,
                        "COINS", false, false).changes().isEmpty());
                assertEquals(0L, store.stateForWithoutTick(theresa.economyScope(), hammer).stock());
                assertEquals(11, walletCalls.get());
            }
        }
    }

    @Test
    public void traderBuybackRequiresTheNormalModifierPayoutBeforeWorldPremiumFunding() {
        assertFalse(TraderService.hasSufficientBasePayoutBalance(19L, 20L));
        assertTrue(TraderService.hasSufficientBasePayoutBalance(20L, 20L));
        assertTrue(TraderService.hasSufficientBasePayoutBalance(100L, 20L));
    }

    @Test
    public void traderNormalModifierCapUsesAggregatePayoutRounding() {
        assertEquals(290L, ShopService.traderPayoutCap(290L, 96.75d * 3.0d));
        assertEquals(290L, ShopService.traderPayoutCap(350L, 290.25d));
    }

    @Test
    public void quantityAwareStockCapRejectsFullRequestedAmount() throws Exception {
        ShopOffer offer = offer(ShopStockMode.HYBRID).economyCopy(3, 10.0d, 25L, 35L);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection);
            assertTrue(store.configure("global", offer.getId(), 18L, 0.0d, 0.0d));

            ShopEconomyStore.EconomyCheck check = store.canBuyFromPlayer("global", 7L, offer);

            assertFalse(check.allowed());
        assertEquals("tc.shop.dynamic.stock.full", check.messageKey());
        }
    }

    @Test
    public void persistedDailySellCountersRejectFurtherPlayerSales() throws Exception {
        ShopOffer offer = offer(ShopStockMode.HYBRID).economyCopy(6, 10.0d, 50L, 70L);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection);
            store.recordSystemBuy("global", 7L, offer, 50L);

            ShopEconomyStore.EconomyCheck check = store.canBuyFromPlayer("global", 7L, offer);

            assertFalse(check.allowed());
        assertEquals("tc.shop.daily.sell.limit.player", check.messageKey());
        }
    }

    @Test
    public void dailySellLimitUsesTheRequestedAmountAtTheRemainingBoundary() throws Exception {
        ShopOffer base = offer(ShopStockMode.HYBRID).economyConfigCopy(10L, 20L, 0.0d, 0.0d,
                ShopStockMode.HYBRID, 0.25d, 4.0d, 25.0d, 0.0d, 0L, 0L, 5L, 0L);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ShopEconomyStore store = new ShopEconomyStore(connection);
            store.recordSystemBuy("global", 7L, base.economyCopy(4, 10.0d, 40L, 40L), 40L);

            assertTrue(store.canBuyFromPlayer("global", 7L, base).allowed());
            assertFalse(store.canBuyFromPlayer("global", 7L, base.economyCopy(2, 10.0d, 20L, 20L)).allowed());
        }
    }

    private static ShopOffer offer(ShopStockMode mode) {
        return new ShopOffer("test-" + mode.name().toLowerCase(), "Test", "", "stone", (short) 0, 0, 1, 10.0d, 0L, 0L,
                "COINS", "", "", "system", "system", true, false, true, 1L, 10L, 20L, 0.0d, 0.0d,
                mode, 0.25d, 4.0d, 25.0d, 10.0d, 5L, 1L, 10L, 20L, null, null);
    }
}
