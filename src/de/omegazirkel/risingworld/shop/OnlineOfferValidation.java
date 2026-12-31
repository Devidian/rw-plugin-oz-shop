package de.omegazirkel.risingworld.shop;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import net.risingworld.api.definitions.Definitions;

/** Strict input boundary for the historical flat offer format. The existing Shop loader owns conversion. */
public final class OnlineOfferValidation {
    public static final int MAX_BYTES = 3 * 1024 * 1024;
    private static final int MAX_OFFERS = 5000;
    private static final Set<String> INTEGERS = Set.of("stock", "targetStock", "stockLimit", "price",
            "buyPrice", "sellPrice", "drainMax", "restockMax", "perPlayerDailySellLimit", "globalDailySellLimit");
    private static final Set<String> DECIMALS = Set.of("basePrice", "drainRate", "refillRate", "minPriceMultiplier",
            "maxPriceMultiplier", "spreadPercent", "drainPercent", "restockPercent");
    private static final Set<String> FLAGS = Set.of("isEnabled", "enabled", "sellEnabled", "buyEnabled");

    private OnlineOfferValidation() {}

    public static List<ShopOffer> parse(String json, Supplier<String> catalog) {
        var variants = new java.util.HashMap<String, Set<Integer>>();
        List<Map<String, Object>> rows = validate(json, (item, variant) -> knownVariant(item, variant, variants), catalog);
        List<ShopOffer> offers = SystemOfferFile.parseOffers(json, "");
        long enabled = rows.stream().filter(SystemOfferFile::enabledValue).count();
        if (offers.stream().filter(ShopOffer::isEnabled).count() != enabled)
            throw new IllegalArgumentException("invalidOffer");
        return offers;
    }

    static List<Map<String, Object>> validate(String json, BiPredicate<String, Integer> knownVariant) {
        return validate(json, knownVariant, () -> "[]");
    }

    static List<Map<String, Object>> validate(String json, BiPredicate<String, Integer> knownVariant,
            Supplier<String> catalog) {
        if (json == null || json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("fileTooLarge");
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginArray();
            int count = 0;
            while (reader.hasNext()) {
                if (++count > MAX_OFFERS) throw new IllegalArgumentException("tooManyOffers");
                reader.beginObject();
                Set<String> fields = new HashSet<>();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (!fields.add(key)) throw new IllegalArgumentException("duplicateField:" + key);
                    if (reader.peek() == JsonToken.BEGIN_ARRAY || reader.peek() == JsonToken.BEGIN_OBJECT)
                        throw new IllegalArgumentException("flatFieldsOnly:" + key);
                    reader.skipValue();
                }
                reader.endObject();
            }
            reader.endArray();
            if (reader.peek() != JsonToken.END_DOCUMENT || json.contains("\\u"))
                throw new IllegalArgumentException("invalidJson");
        } catch (IOException | IllegalStateException ex) {
            throw new IllegalArgumentException("invalidJson");
        }
        List<Map<String, Object>> rows = new JsonObjects(json, false).parseArray();
        Set<String> ids = new HashSet<>();
        Set<String> items = new HashSet<>();
        Map<String, Map<String, Object>> placeholders = null;
        int index = 0;
        for (Map<String, Object> row : rows) {
            try {
                String id = string(row, "id");
                if (!ids.add(id.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("duplicateId");
                String item = string(row, "itemName");
                int variant = (int) integer(row, "itemVariant", Integer.MAX_VALUE);
                if (!items.add(item.toLowerCase(Locale.ROOT) + ":" + variant))
                    throw new IllegalArgumentException("duplicateItem");
                if (!knownVariant.test(item, variant)) {
                    // The complete catalog includes inert placeholder rows for invalid definitions.
                    if (!Boolean.FALSE.equals(row.get("isEnabled")) || !"invalid".equals(row.get("_economyTier")))
                        throw new IllegalArgumentException("itemVariant");
                    if (placeholders == null) {
                        placeholders = new java.util.HashMap<>();
                        for (var entry : new JsonObjects(catalog.get(), false).parseArray())
                            if (Boolean.FALSE.equals(entry.get("isEnabled")))
                                placeholders.put((String) entry.get("id"), entry);
                    }
                    if (!row.equals(placeholders.get(id))) throw new IllegalArgumentException("itemVariant");
                }
                if (integer(row, "amount", Integer.MAX_VALUE) == 0) throw new IllegalArgumentException("amount");
                for (String key : INTEGERS) if (row.containsKey(key)) integer(row, key, 9007199254740991L);
                for (String key : DECIMALS) if (row.containsKey(key)) decimal(row, key);
                for (String key : FLAGS) if (row.containsKey(key) && !(row.get(key) instanceof Boolean))
                    throw new IllegalArgumentException(key);
                if (row.containsKey("stockMode")) {
                    String mode = string(row, "stockMode");
                    if (!ShopStockMode.from(mode).name().equalsIgnoreCase(mode.replace('-', '_')))
                        throw new IllegalArgumentException("stockMode");
                }
                if (row.containsKey("currency") && !(row.get("currency") instanceof String))
                    throw new IllegalArgumentException("currency");
                if (!row.containsKey("price") && !row.containsKey("basePrice"))
                    throw new IllegalArgumentException("basePrice");
                long limit = ((Number) row.getOrDefault("stockLimit", 0L)).longValue();
                if (limit > 0) {
                    for (String key : List.of("stock", "targetStock"))
                        if (((Number) row.getOrDefault(key, 0L)).longValue() > limit) throw new IllegalArgumentException(key);
                }
                double min = ((Number) row.getOrDefault("minPriceMultiplier", 0.25)).doubleValue();
                double max = ((Number) row.getOrDefault("maxPriceMultiplier", 4.0)).doubleValue();
                if (min <= 0 || max < min) throw new IllegalArgumentException("priceMultiplier");
                if (((Number) row.getOrDefault("drainPercent", 0L)).doubleValue() > 100)
                    throw new IllegalArgumentException("drainPercent");
                if (((Number) row.getOrDefault("basePrice", 0L)).doubleValue() * max
                        * ((Number) row.get("amount")).longValue() > 9007199254740991L)
                    throw new IllegalArgumentException("basePrice");
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("offers[" + index + "]." + ex.getMessage());
            }
            index++;
        }
        return rows;
    }

    private static String string(Map<String, Object> row, String key) {
        if (!(row.get(key) instanceof String value) || value.isBlank() || value.length() > 128
                || !value.equals(value.trim()) || value.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException(key);
        return value;
    }

    private static long integer(Map<String, Object> row, String key, long max) {
        if (!(row.get(key) instanceof Number value) || value.doubleValue() < 0 || value.doubleValue() > max
                || value.doubleValue() != value.longValue())
            throw new IllegalArgumentException(key);
        return value.longValue();
    }

    private static double decimal(Map<String, Object> row, String key) {
        if (!(row.get(key) instanceof Number value) || !Double.isFinite(value.doubleValue()) || value.doubleValue() < 0)
            throw new IllegalArgumentException(key);
        return value.doubleValue();
    }

    private static boolean knownVariant(String item, int variant, Map<String, Set<Integer>> variants) {
        Set<Integer> supported = variants.computeIfAbsent(item, name -> {
            Set<Integer> ids = new HashSet<>();
            for (var export : SystemOfferFile.resolveDefinitionExports(name))
                for (int id : export.itemVariants()) ids.add(id);
            if (ids.isEmpty()) {
                var itemDef = Definitions.getItemDefinition(name);
                if (itemDef != null)
                    for (int id : SystemOfferFile.itemVariants(itemDef)) ids.add(id);
                var object = Definitions.getObjectDefinition(name);
                if (object != null)
                    for (int id : SystemOfferFile.objectVariants(object)) ids.add(id);
            }
            return ids;
        });
        if (!supported.isEmpty()) return supported.contains(variant);
        var construction = Definitions.getConstructionDefinition(item);
        if (construction != null) {
            var textures = SystemOfferFile.constructionItemVariants(construction, "constructionitem", Definitions.getAllRecipes());
            return textures.length == 0 ? variant == 0 : java.util.Arrays.binarySearch(textures, variant) >= 0;
        }
        var clothing = Definitions.getClothingDefinition(item);
        if (clothing != null) return variant < Math.max(1, clothing.variations);
        return variant == 0 && Definitions.getPlantDefinition(item) != null;
    }
}
