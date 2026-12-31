package de.omegazirkel.risingworld.shop.online;

import com.google.gson.JsonObject;
import de.omegazirkel.risingworld.Shop;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;

final class TraderRequests {
    private final Connection connection;

    TraderRequests(Connection connection) {
        this.connection = connection;
    }

    static boolean validate(String operation, JsonObject request) {
        Set<String> fields = switch (operation) {
            case "getTraderList", "getOfferFileList", "triggerAllTraderCycle" -> Set.of();
            case "getTraderDetails", "triggerTraderCycle" -> Set.of("id");
            case "getIngredientPrices" -> Set.of("items", "includeSystem");
            case "getOfferFileContent" -> Set.of("file");
            case "previewTraderOffer" -> Set.of("content", "file");
            case "validateOfferFile" -> Set.of("content");
            case "createNewOfferFile" -> Set.of("file", "content");
            case "duplicateOfferFile" -> Set.of("file", "source");
            case "updateOfferFile" -> Set.of("file", "content", "revision");
            case "updateTraderName" -> Set.of("id", "name", "revision");
            case "updateTraderFile" -> Set.of("id", "file", "revision");
            case "updateTraderOffer" -> Set.of("id", "offerId", "stock", "revision");
            case "updateTraderClothing" -> Set.of("id", "complete", "clothing", "revision");
            default -> throw new IllegalArgumentException("unsupported");
        };
        for (String key : request.keySet()) {
            if (!fields.contains(key) && !Set.of("operation", "adminId", "requestId").contains(key))
                throw new IllegalArgumentException("invalid_request");
        }
        return !operation.startsWith("get") && !operation.equals("validateOfferFile") && !operation.equals("previewTraderOffer");
    }

    static String string(JsonObject request, String key) {
        String value = TraderConnector.string(request, key);
        if (value.isBlank() || ("content".equals(key) ? value.length() > 3 * 1024 * 1024 : value.length() > 128)
                || (!"content".equals(key) && value.chars().anyMatch(Character::isISOControl)))
            throw new IllegalArgumentException(key);
        return value;
    }

    static long number(JsonObject request, String key, long max) {
        var value = request.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                || !value.getAsString().matches("[0-9]{1,16}")) throw new IllegalArgumentException(key);
        long number = value.getAsLong();
        if (number > max) throw new IllegalArgumentException(key);
        return number;
    }

    /** Claim before any effect. A crash or uncertain result leaves a durable block against replay. */
    boolean claim(String requestId, String adminId, String operation, String target) throws SQLException {
        if (!connection.getAutoCommit()) throw new SQLException("databaseBusy");
        try (var schema = connection.createStatement()) {
            schema.execute("""
                    CREATE TABLE IF NOT EXISTS shop_online_requests (
                        request_id TEXT PRIMARY KEY, administrator TEXT NOT NULL, operation TEXT NOT NULL,
                        target TEXT NOT NULL, requested_at INTEGER NOT NULL, outcome TEXT NOT NULL
                    )
                    """);
        }
        try (var insert = connection.prepareStatement("""
                INSERT INTO shop_online_requests(request_id, administrator, operation, target, requested_at, outcome)
                VALUES (?, ?, ?, ?, ?, 'pending') ON CONFLICT(request_id) DO NOTHING
                """)) {
            insert.setString(1, requestId);
            insert.setString(2, adminId);
            insert.setString(3, operation);
            insert.setString(4, target);
            insert.setLong(5, System.currentTimeMillis());
            return insert.executeUpdate() == 1;
        }
    }

    void finish(String requestId, String outcome) {
        try (var update = connection.prepareStatement(
                "UPDATE shop_online_requests SET outcome = ? WHERE request_id = ?")) {
            update.setString(1, outcome);
            update.setString(2, requestId);
            update.executeUpdate();
        } catch (SQLException ex) {
            Shop.logger().error("Could not finalize online trader request " + requestId);
        }
    }
}
