package de.omegazirkel.risingworld.shop.online;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import de.omegazirkel.risingworld.shop.ShopOffer;
import de.omegazirkel.risingworld.shop.ShopStockMode;
import java.sql.DriverManager;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class TraderRequestsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void ingredientPricesKeepEverySourceAndRespectSystemFilter() {
        var request = new JsonObject();
        request.add("items", com.google.gson.JsonParser.parseString("[\"yarn\"]"));
        request.addProperty("includeSystem", false);
        assertFalse(TraderRequests.validate("getIngredientPrices", request));
        var index = IngredientPrices.index(com.google.gson.JsonParser.parseString("""
                [{"itemName":"yarn","itemVariant":0.0,"basePrice":1.5,"currency":"OZ"},
                 {"itemName":"stone","basePrice":3},{"itemName":"yarn","itemVariant":1,"price":8,"amount":2},
                 {"itemName":"yarn","basePrice":"invalid"}]
                """).getAsJsonArray());
        var query = new IngredientPrices(request);
        query.collect("system-offers.tier-2.json", index);
        query.collect("system-offers.complete.json", index);
        query.collect("custom.json", index);
        var prices = query.result().getAsJsonArray("prices");
        assertEquals(2, prices.size());
        assertEquals("custom.json", prices.get(0).getAsJsonObject().get("file").getAsString());
        assertEquals(4.0, prices.get(1).getAsJsonObject().get("basePrice").getAsDouble(), 0.0);
        request.addProperty("includeSystem", true);
        query = new IngredientPrices(request);
        query.collect("system-offers.complete.json", index);
        query.collect("custom.json", index);
        assertEquals(4, query.result().getAsJsonArray("prices").size());
    }

    @Test public void unsupportedRecolorIsNotASlotConflict() {
        TraderClothing.checkColor(0x123456, 0x123456);
        try {
            TraderClothing.checkColor(0x123456, 0);
            fail("Recoloring is not supported");
        } catch (IllegalArgumentException ex) {
            assertEquals("colorUnsupported", ex.getMessage());
        }
    }

    @Test public void overviewCountsRowsWithoutRequiringEveryVariantToBeValid() {
        assertEquals(1, OfferFiles.rowCount("""
                [{"id":"egg.3","itemName":"egg","itemVariant":3.0}]
                """));
        assertEquals(0, OfferFiles.rowCount("[]"));
    }

    @Test public void pendingAndCompletedRequestsCannotReplayAfterReopen() throws Exception {
        String url = "jdbc:sqlite:" + folder.newFile("shop.sqlite");
        try (var connection = DriverManager.getConnection(url)) {
            var requests = new TraderRequests(connection);
            assertTrue(requests.claim("pending", "123", "triggerTraderCycle", "17"));
            assertTrue(requests.claim("done", "123", "triggerAllTraderCycle", "all"));
            requests.finish("done", "success");
        }
        try (var connection = DriverManager.getConnection(url)) {
            var requests = new TraderRequests(connection);
            assertFalse(requests.claim("pending", "123", "triggerTraderCycle", "17"));
            assertFalse(requests.claim("done", "456", "triggerTraderCycle", "19"));
            assertTrue(requests.claim("new", "123", "triggerTraderCycle", "17"));
        }
    }

    @Test public void protectedFilesAndLinksCannotBeUsedAsCustomTargets() throws Exception {
        var root = folder.getRoot().toPath();
        assertTrue(OfferFiles.protectedFile("system-offers.tier-10.json"));
        assertTrue(OfferFiles.protectedFile("DEFAULT-TRADER.JSON"));
        assertTrue(OfferFiles.protectedFile("faction.guild.name.json"));
        assertFalse(OfferFiles.protectedFile("custom.json"));
        assertEquals(root.resolve("custom.json"), OfferFiles.localFile(root, "custom.json"));
        java.nio.file.Files.createSymbolicLink(root.resolve("link.json"), root.resolve("custom.json"));
        for (String file : new String[] {"../other.json", "/tmp/file.json", "sub/file.json", "sub\\file.json",
                "link.json", "file.txt", "..json"}) {
            try {
                OfferFiles.localFile(root, file);
                fail(file);
            } catch (IllegalArgumentException expected) {
                assertEquals("invalidFile", expected.getMessage());
            }
        }
    }

    @Test public void forbiddenFieldsAndNonIntegerStockAreRejected() {
        JsonObject request = new JsonObject();
        request.addProperty("stock", 1.5);
        assertTrue(TraderRequests.validate("updateTraderOffer", request));
        try {
            TraderRequests.number(request, "stock", 100);
            fail();
        } catch (IllegalArgumentException expected) {
            assertEquals("stock", expected.getMessage());
        }
        for (String key : new String[] {"balance", "position", "npcId", "x", "y", "z"}) {
            request.addProperty(key, 0);
            try {
                TraderRequests.validate("updateTraderOffer", request);
                fail(key);
            } catch (IllegalArgumentException expected) {
                assertEquals("invalid_request", expected.getMessage());
            }
            request.remove(key);
        }
    }

    private static ShopOffer offer(String item, long limit) {
        return new ShopOffer("test", "Test", "", item, (short) 0, 0, 1, 10.0d, 0L, 0L,
                "COINS", "", "", "system", "system", true, false, true, 1L, 1L, limit, 0.0d, 0.0d,
                ShopStockMode.HYBRID, 0.25d, 4.0d, 25.0d, 10.0d, 5L, 1L, 10L, 20L, null, null);
    }

    @Test public void draftPricesUseTraderStockAndThePlayerPerspectiveWithoutClaimingAMutation() {
        var request = new JsonObject();
        request.addProperty("file", "custom.json");
        request.addProperty("content", "[]");
        assertFalse(TraderRequests.validate("previewTraderOffer", request));
        var priced = offer("axe", 20).economyCopy(1, 10.0, 9L, 12L);
        var row = OnlineTraderService.quote(priced, 7L);
        assertEquals(7, row.get("stock").getAsLong());
        assertEquals(12, row.get("playerBuyPrice").getAsLong());
        assertEquals(9, row.get("playerSellPrice").getAsLong());
        assertEquals("COINS", row.get("currency").getAsString());
        assertEquals(1L, priced.getDefaultStock());
    }

    @Test public void stockCannotBeLostOrReassigned() {
        ShopOffer old = offer("axe", 20);
        OfferFiles.compatible(old, offer("axe", 10), 10);
        OfferFiles.compatible(old, null, 0);
        for (ShopOffer replacement : new ShopOffer[] { null, offer("axe", 9), offer("hammer", 20) }) {
            try {
                OfferFiles.compatible(old, replacement, 10);
                fail();
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().endsWith(":test"));
            }
        }
    }
}
