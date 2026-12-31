package de.omegazirkel.risingworld.shop.online;

import java.util.UUID;
import java.util.function.BooleanSupplier;

import com.google.gson.JsonObject;

import de.omegazirkel.risingworld.OZTools;
import de.omegazirkel.risingworld.Shop;
import de.omegazirkel.risingworld.shop.TraderGameData;
import net.risingworld.api.Server;
import net.risingworld.api.Timer;

/** Tools dispatches the authenticated requests and readiness callback on the server thread. */
public final class TraderConnector implements AutoCloseable {
    private static final String FEATURE = "traderManagementV1";

    @FunctionalInterface
    public interface Operation {
        JsonObject execute(String operation, JsonObject payload, String administrator, String requestId);
    }

    private final BooleanSupplier enabled;
    private final Operation operations;
    private final TraderGameData data = new TraderGameData();
    private AutoCloseable requests;
    private AutoCloseable events;
    private String version;
    private String announced;
    private Timer timer;
    private String pendingChange;
    private String pendingTrader;

    public TraderConnector(BooleanSupplier enabled, Operation operations) {
        this.enabled = enabled;
        this.operations = operations;
    }

    public void start() {
        try {
            version = Server.getVersion() + "+build." + Server.getBuild() + "-" + UUID.randomUUID();
            // Older Tools installations still support all in-game workflows.
            var registration = OZTools.class.getMethod("registerGameConnectorDocumentRequest",
                    String.class, java.util.function.Function.class);
            java.util.function.Function<JsonObject, JsonObject> handler = this::handle;
            requests = (AutoCloseable) registration.invoke(null, FEATURE, handler);
            events = OZTools.registerGameConnectorFeature(FEATURE, this::changed);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            close();
            Shop.logger().warn("Online trader management unavailable. Check Tools connector compatibility: "
                    + failure.getClass().getSimpleName());
        }
    }

    JsonObject handle(JsonObject request) {
        if (!enabled.getAsBoolean()) return error("disabled");
        String operation = string(request, "operation");
        String admin = string(request, "adminId");
        String id = string(request, "requestId");
        if (!admin.matches("[0-9]{1,20}") || !id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"))
            return error("invalid_request");
        return switch (operation) {
            case "getGameDataVersion", "getAllItems", "getAllRecipes" -> data.read(operation, request, version);
            case "getIngredientPrices", "getTraderList", "getTraderDetails", "updateTraderFile", "updateTraderOffer",
                    "triggerTraderCycle", "triggerAllTraderCycle", "updateTraderClothing", "updateTraderName",
                    "getOfferFileList", "getOfferFileContent", "createNewOfferFile", "updateOfferFile",
                    "validateOfferFile", "duplicateOfferFile", "previewTraderOffer" ->
                    operations.execute(operation, request, admin, id);
            default -> error("unsupported");
        };
    }

    public static String string(JsonObject request, String key) {
        var value = request.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : "";
    }

    public static JsonObject error(String code) {
        JsonObject result = new JsonObject();
        result.addProperty("error", code);
        return result;
    }

    public void changed() {
        if (requests == null) return;
        boolean active = enabled.getAsBoolean();
        if (!active) {
            cancel();
            data.clear();
        }
        publish(active ? "enabled" : "disabled", null, null);
    }

    public void invalidate(String change, String traderId) {
        if (requests == null || !"enabled".equals(announced) || !OZTools.isGameConnectorFeatureReady(FEATURE)) return;
        if (timer != null) {
            if (!change.equals(pendingChange)) {
                pendingChange = "files".equals(change) || "files".equals(pendingChange) ? "files" : "traders";
            }
            if (!java.util.Objects.equals(pendingTrader, traderId)) pendingTrader = null;
            return;
        }
        pendingChange = change;
        pendingTrader = traderId;
        timer = new Timer(1, 1, 1, () -> {
            timer = null;
            if (requests != null && enabled.getAsBoolean()) publish("enabled", pendingChange, pendingTrader);
        });
        timer.start();
    }

    private void publish(String status, String change, String id) {
        JsonObject message = new JsonObject();
        message.addProperty("status", status);
        message.addProperty("version", version);
        if (change != null) message.addProperty("change", change);
        if (id != null) message.addProperty("traderId", id);
        try {
            if (OZTools.publishGameConnectorEvent(FEATURE, message) && !status.equals(announced)) {
                announced = status;
                Shop.logger().info("Online trader management status sent: " + status);
            }
        } catch (RuntimeException | LinkageError failure) {
            Shop.logger().warn("Trader notification unavailable " + failure.getClass().getSimpleName());
        }
    }

    private void cancel() {
        if (timer != null && !timer.isKilled()) timer.kill();
        timer = null;
    }

    @Override public void close() {
        cancel();
        data.clear();
        if (requests != null) {
            try { publish("unavailable", null, null); }
            finally {
                unregister(events);
                unregister(requests);
                events = requests = null;
            }
        }
    }

    private static void unregister(AutoCloseable handle) {
        if (handle == null) return;
        try { handle.close(); }
        catch (Exception | LinkageError failure) { Shop.logger().warn("Trader connector cleanup failed " + failure); }
    }
}
