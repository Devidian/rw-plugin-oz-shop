package de.omegazirkel.risingworld.shop.online;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Unit prices only. No live stock, wallet lookups or cross-currency conversions. */
final class IngredientPrices {
    record Price(String itemName, int itemVariant, double basePrice, String currency) {}
    private final Set<String> items = new HashSet<>();
    private final boolean includeSystem;
    private final JsonArray prices = new JsonArray();

    IngredientPrices(JsonObject request) {
        var names = request.get("items");
        var system = request.get("includeSystem");
        if (names == null || !names.isJsonArray() || names.getAsJsonArray().isEmpty()
                || names.getAsJsonArray().size() > 256 || system == null || !system.isJsonPrimitive()
                || !system.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException("ingredients");
        includeSystem = system.getAsBoolean();
        for (var name : names.getAsJsonArray()) {
            if (!name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString()
                    || name.getAsString().isBlank() || name.getAsString().length() > 128)
                throw new IllegalArgumentException("items");
            items.add(name.getAsString());
        }
    }

    static List<Price> index(JsonArray rows) {
        List<Price> result = new ArrayList<>();
        for (var entry : rows) {
            var row = entry.getAsJsonObject();
            try {
                String name = row.get("itemName").getAsString();
                int variant = row.has("itemVariant") ? row.get("itemVariant").getAsBigDecimal().intValueExact() : 0;
                String code = row.has("currency") ? row.get("currency").getAsString() : "";
                if (!row.has("basePrice") && (!row.has("price") || !row.has("amount"))) continue;
                double price = row.has("basePrice") ? row.get("basePrice").getAsDouble()
                        : row.get("price").getAsDouble() / row.get("amount").getAsDouble();
                if (variant >= 0 && name.length() <= 128 && code.length() <= 128 && Double.isFinite(price) && price >= 0)
                    result.add(new Price(name, variant, price, code));
            } catch (IllegalStateException | UnsupportedOperationException | ArithmeticException | NumberFormatException ignored) {
                // Incomplete rows remain editable without becoming price references.
            }
        }
        return List.copyOf(result);
    }

    void collect(String file, List<Price> rows) {
        String lower = file.toLowerCase(Locale.ROOT);
        if (!includeSystem && OfferFiles.protectedFile(file) && !lower.startsWith("faction.")) return;
        for (var row : rows) {
            if (!items.contains(row.itemName())) continue;
            if (prices.size() >= 5000) throw new IllegalArgumentException("tooManyPrices");
            var hit = new JsonObject();
            hit.addProperty("file", file);
            hit.addProperty("itemName", row.itemName());
            hit.addProperty("itemVariant", row.itemVariant());
            hit.addProperty("basePrice", row.basePrice());
            hit.addProperty("currency", row.currency());
            prices.add(hit);
        }
    }

    JsonObject result() {
        var result = new JsonObject();
        result.add("prices", prices);
        return result;
    }
}
