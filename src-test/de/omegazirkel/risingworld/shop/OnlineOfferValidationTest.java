package de.omegazirkel.risingworld.shop;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class OnlineOfferValidationTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private static final String VALID = """
            [{"id":"axe.0","itemName":"axe","itemVariant":0,"amount":1,"basePrice":1.5,
              "stock":5,"stockLimit":10,"stockMode":"HYBRID","isEnabled":true,"_meta":"kept"}]
            """;

    @Test public void rainbowEggIsSelectableAndValidButVariantFourIsNot() {
        var ids = SystemOfferFile.variantIds(3, java.util.stream.IntStream.of(0, 1, 2, 3));
        assertArrayEquals(new int[]{0, 1, 2, 3}, ids);
        assertArrayEquals(ids, SystemOfferFile.variantIds(3, java.util.stream.IntStream.empty()));
        assertArrayEquals(new int[]{0, 3}, SystemOfferFile.variantIds(3, java.util.stream.IntStream.of(3)));
        var egg = VALID.replace("axe.0", "egg.3").replace("axe", "egg").replace("Variant\":0", "Variant\":3.0");
        java.util.function.BiPredicate<String, Integer> known = (name, id) ->
                name.equals("egg") && java.util.Arrays.binarySearch(ids, id) >= 0;
        assertEquals(1, OnlineOfferValidation.validate(egg, known).size());
        try {
            OnlineOfferValidation.validate(egg.replace("3.0", "4.0"), known);
            fail("Accepted egg.4");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("itemVariant"));
        }
    }

    private static void rejected(String content) {
        try {
            OnlineOfferValidation.validate(content, (item, variant) -> item.equals("axe") && variant == 0);
            fail("Accepted invalid content");
        } catch (IllegalArgumentException expected) {
            assertFalse(expected.getMessage().isBlank());
        }
    }

    @Test public void strictSyntaxAndExistingFlatFormat() {
        var rows = OnlineOfferValidation.validate(VALID, (item, variant) -> true);
        assertEquals("kept", rows.get(0).get("_meta"));
        assertTrue(OnlineOfferValidation.validate("[]", (item, variant) -> true).isEmpty());
        rejected(VALID + "trailing");
        rejected(VALID.replace("\"id\"", "\"id\":\"a\",\"id\""));
        rejected(VALID.replace("\"kept\"", "[]"));
        rejected(VALID.replace("\"kept\"", "\"\\u0041\""));
        rejected(VALID.replace("\"stock\":5", "\"stock\":-1"));
        rejected(VALID.replace("\"stock\":5", "\"stock\":11"));
        rejected(VALID.replace("\"stock\":5", "\"stock\":1.5"));
        rejected(VALID.replace("\"amount\":1", "\"amount\":0"));
        rejected(VALID.replace("HYBRID", "INVALID"));
        rejected(VALID.replace("axe.0", "axe.1").replace("\"itemVariant\":0", "\"itemVariant\":1"));
        rejected(VALID.replace("1.5", "1e10"));
        rejected("[" + VALID.strip().substring(1, VALID.strip().length() - 1) + "," + VALID.strip().substring(1));
    }

    @Test public void catalogPlaceholdersMustStayInertAndUnmodified() throws Exception {
        String catalog = Files.readString(Path.of("src/system-offers.complete.json"));
        var rows = OnlineOfferValidation.validate(catalog, (item, variant) -> true, () -> catalog);
        assertFalse(rows.isEmpty());
        var invalid = rows.stream().filter(row -> "invalid".equals(row.get("_economyTier"))).findFirst().orElseThrow();
        String placeholder = new com.google.gson.Gson().toJson(java.util.List.of(invalid));
        assertEquals(1, OnlineOfferValidation.validate(placeholder, (item, variant) -> false, () -> catalog).size());
        rejected(placeholder.replace("\"isEnabled\":false", "\"isEnabled\":true"));
        rejected(placeholder);
    }

    @Test public void settingRevocationAppliesBeforeReloadAndMalformedSettingsFailClosed() throws Exception {
        Path settings = folder.newFile("settings.world.json").toPath();
        PluginSettings plugin = PluginSettings.getInstance();
        Files.writeString(settings, "{}");
        plugin.initSettings(settings.toString());
        assertFalse(plugin.onlineTraderManagementAllowed());
        Files.writeString(settings, "{\"onlineTraderManagement\":true}");
        plugin.initSettings(settings.toString());
        assertTrue(plugin.onlineTraderManagementAllowed());
        Files.writeString(settings, "{\"onlineTraderManagement\":false}");
        assertFalse(plugin.onlineTraderManagementAllowed());
        Files.writeString(settings, "{\"onlineTraderManagement\":true,\"economyTickIntervalHours\":\"invalid\"}");
        plugin.initSettings(settings.toString());
        assertFalse(plugin.onlineTraderManagementAllowed());
    }

    @Test public void inspectingStockDoesNotInitializeRowsOrAdvanceCycles() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            var store = new ShopEconomyStore(connection);
            var trader = new Trader(1L, "Test", "Test", 1L, "test.json", true);
            var offer = new ShopOffer("axe.0", "Test", "", "axe", (short) 0, 0, 1, 10.0d, 0L, 0L,
                    "COINS", "", "", "system", "system", true, false, true, 5L, 10L, 20L, 0.0d, 0.0d,
                    ShopStockMode.HYBRID, 0.25d, 4.0d, 25.0d, 10.0d, 5L, 1L, 10L, 20L, null, null);
            assertEquals(5L, store.inspectTraderState(trader, offer).stock());
            try (var query = connection.createStatement();
                    var rows = query.executeQuery("SELECT count(*) FROM shop_offer_economy_state")) {
                assertTrue(rows.next());
                assertEquals(0, rows.getInt(1));
            }
            assertTrue(store.configure(trader.economyScope(), offer.getId(), 15L, 0.0d, 0.0d));
            assertEquals(15L, store.inspectTraderState(trader, offer).stock());
            assertEquals(5L, store.inspectTraderState(new Trader(2L, "Other", "Test", 1L, "test.json", true), offer).stock());
        }
    }
}
