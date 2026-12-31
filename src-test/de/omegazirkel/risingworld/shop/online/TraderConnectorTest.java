package de.omegazirkel.risingworld.shop.online;

import static org.junit.Assert.*;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import com.google.gson.JsonObject;

public class TraderConnectorTest {
    private static JsonObject request(String operation) {
        JsonObject request = new JsonObject();
        request.addProperty("adminId", "76561198000000000");
        request.addProperty("requestId", UUID.randomUUID().toString());
        request.addProperty("operation", operation);
        return request;
    }

    @Test public void revocationAndInvalidRequestsNeverReachDomain() {
        var enabled = new AtomicBoolean(true);
        var calls = new AtomicInteger();
        var connector = new TraderConnector(enabled::get, (operation, payload, admin, id) -> {
            calls.incrementAndGet();
            assertEquals("getTraderList", operation);
            assertEquals("76561198000000000", admin);
            assertEquals(id, payload.get("requestId").getAsString());
            JsonObject result = new JsonObject();
            result.add("traders", new com.google.gson.JsonArray());
            return result;
        });
        var list = request("getTraderList");
        assertTrue(connector.handle(list).has("traders"));
        for (String op : new String[]{"createTrader", "deleteTrader", "moveTrader", "updateBalance",
                "deleteOfferFile", "renameOfferFile", "executeCommand"}) {
            assertEquals("unsupported", connector.handle(request(op)).get("error").getAsString());
        }
        var invalid = request("getTraderList");
        invalid.remove("adminId");
        assertEquals("invalid_request", connector.handle(invalid).get("error").getAsString());
        enabled.set(false);
        for (var query : new JsonObject[]{list, request("triggerAllTraderCycle"), request("getGameDataVersion")})
            assertEquals("disabled", connector.handle(query).get("error").getAsString());
        assertEquals(1, calls.get());
    }

    @Test public void invalidPageDoesNotCollectNativeData() {
        var connector = new TraderConnector(() -> true, (op, payload, admin, id) -> { throw new AssertionError(); });
        var request = request("getAllItems");
        request.addProperty("offset", -1);
        assertEquals("invalid_request", connector.handle(request).get("error").getAsString());
        request.addProperty("offset", 0);
        request.addProperty("language", "xx");
        assertEquals("invalid_request", connector.handle(request).get("error").getAsString());
    }
}
