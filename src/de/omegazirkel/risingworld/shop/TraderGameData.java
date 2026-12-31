package de.omegazirkel.risingworld.shop;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import de.omegazirkel.risingworld.shop.online.TraderConnector;
import net.risingworld.api.definitions.Clothing.ClothingDefinition;
import net.risingworld.api.definitions.Crafting.Recipe;
import net.risingworld.api.definitions.Definitions;
import net.risingworld.api.definitions.Items.ItemDefinition;

/** Keep API access on the server thread. Localize only the requested page, once per language. */
public final class TraderGameData {
    static final int PAGE_SIZE = 256;
    private List<Entry> items;
    private List<Entry> recipes;

    record Entry(String type, Function<String, JsonObject> export, Map<String, JsonObject> localized) {
        Entry(String type, Function<String, JsonObject> export) { this(type, export, new HashMap<>(2)); }
    }

    public void clear() {
        items = recipes = null;
    }

    public JsonObject read(String operation, JsonObject request, String version) {
        JsonObject result = new JsonObject();
        result.addProperty("version", version);
        for (String key : request.keySet()) {
            if ("operation".equals(key) || "adminId".equals(key) || "requestId".equals(key)) continue;
            if ("getAllItems".equals(operation) && "itemType".equals(key)) continue;
            if (!"getGameDataVersion".equals(operation) && ("language".equals(key) || "offset".equals(key))) continue;
            return TraderConnector.error("invalid_request");
        }
        if ("getGameDataVersion".equals(operation)) return result;
        String language = request.has("language") ? TraderConnector.string(request, "language") : "en";
        String filter = TraderConnector.string(request, "itemType");
        String offsetText = request.has("offset") ? request.get("offset").toString() : "0";
        if (!("en".equals(language) || "de".equals(language)) || !offsetText.matches("[0-9]{1,8}")
                || (request.has("itemType") && (filter.isBlank() || filter.length() > 80)))
            return TraderConnector.error("invalid_request");
        int offset = Integer.parseInt(offsetText);
        boolean itemList = "getAllItems".equals(operation);
        if (itemList && items == null) items = collectItems();
        if (!itemList && recipes == null) recipes = collectRecipes();
        page(result, itemList ? items : recipes, offset, filter, language);
        return result;
    }

    static void page(JsonObject result, List<Entry> source, int offset, String filter, String language) {
        JsonArray entries = new JsonArray();
        int matched = 0;
        Integer next = null;
        for (Entry entry : source) {
            if (!filter.isEmpty() && !filter.equalsIgnoreCase(entry.type)) continue;
            if (matched++ < offset) continue;
            if (entries.size() == PAGE_SIZE) {
                next = offset + PAGE_SIZE;
                break;
            }
            entries.add(entry.localized.computeIfAbsent(language, entry.export));
        }
        result.add("entries", entries);
        result.addProperty("nextOffset", next);
    }

    private static List<Entry> collectItems() {
        List<Entry> result = new ArrayList<>();
        var seen = new java.util.HashSet<String>();
        for (var item : Definitions.getAllItemDefinitions()) {
            if (item == null || item.name == null || item.name.isBlank()) continue;
            var exports = SystemOfferFile.resolveDefinitionExports(item.name);
            if (exports.length == 0 && seen.add(item.name))
                result.add(new Entry(String.valueOf(item.type), language -> item(item, language)));
            for (var definition : exports) {
                if (definition.source() instanceof ClothingDefinition || !seen.add(definition.name())) continue;
                result.add(new Entry(definition.definitionType(), language -> {
                    var entry = named(definition.name(), ShopItemNames.label(definition.name(), 0, definition.name(), language));
                    entry.addProperty("type", definition.definitionType());
                    entry.addProperty("category", String.valueOf(item.category));
                    entry.addProperty("stackSize", item.stacksize);
                    JsonArray variants = new JsonArray();
                    for (int id : definition.itemVariants()) variants.add(id);
                    entry.add("variants", variants);
                    return entry;
                }));
            }
        }
        for (var clothing : Definitions.getAllClothingDefinitions()) {
            if (clothing == null || clothing.name == null || clothing.name.isBlank()) continue;
            result.add(new Entry("clothing", language -> clothing(clothing, language)));
        }
        return result;
    }

    private static List<Entry> collectRecipes() {
        List<Entry> result = new ArrayList<>();
        for (var recipe : Definitions.getAllRecipes()) {
            if (recipe != null && recipe.name != null && !recipe.name.isBlank())
                result.add(new Entry("", language -> recipe(recipe, language)));
        }
        return result;
    }

    private static JsonObject named(String id, String label) {
        JsonObject entry = new JsonObject();
        entry.addProperty("id", id);
        entry.addProperty("name", label == null || label.isBlank() || label.startsWith("null_")
                || label.startsWith("<missing") ? id : label);
        return entry;
    }

    private static JsonArray variants(int count) {
        JsonArray result = new JsonArray();
        for (int i = 0; i < Math.max(1, count); i++) result.add(i);
        return result;
    }

    private static JsonObject item(ItemDefinition item, String language) {
        var result = named(item.name, item.getLocalizedName(language));
        result.addProperty("type", String.valueOf(item.type));
        result.addProperty("category", String.valueOf(item.category));
        result.addProperty("group", String.valueOf(item.group));
        result.addProperty("stackSize", item.stacksize);
        JsonArray ids = new JsonArray();
        for (int id : SystemOfferFile.itemVariants(item)) ids.add(id);
        result.add("variants", ids);
        return result;
    }

    private static JsonObject clothing(ClothingDefinition clothing, String language) {
        var result = named(clothing.name, clothing.getLocalizedName(language));
        result.addProperty("type", "clothing");
        result.addProperty("category", String.valueOf(clothing.function));
        result.addProperty("stackSize", 1);
        result.add("variants", variants(clothing.variations));
        JsonArray slots = new JsonArray();
        if (clothing.types != null) for (var slot : clothing.types) if (slot != null) slots.add(slot.name());
        result.add("slots", slots);
        return result;
    }

    static JsonObject recipe(Recipe recipe, String language) {
        var result = named(Short.toString(recipe.id), recipe.itemDef == null ? recipe.name
                : recipe.itemDef.getLocalizedName(language));
        result.addProperty("result", recipe.itemDef == null ? recipe.name : recipe.itemDef.name);
        result.addProperty("definition", recipe.name);
        result.addProperty("hasVariants", recipe.hasVariants);
        result.addProperty("amount", recipe.amount);
        result.addProperty("texture", recipe.texture);
        result.addProperty("category", String.valueOf(recipe.category));
        result.addProperty("type", String.valueOf(recipe.type));
        JsonArray ingredients = new JsonArray();
        if (recipe.ingredients != null) for (var ingredient : recipe.ingredients) {
            if (ingredient == null) continue;
            var part = ingredient.itemDef == null ? named(String.valueOf(ingredient.group), null)
                    : named(ingredient.itemDef.name, ingredient.itemDef.getLocalizedName(language));
            part.addProperty("groupOnly", ingredient.itemDef == null);
            part.addProperty("count", ingredient.count);
            part.addProperty("consume", ingredient.consume);
            part.addProperty("texture", ingredient.texture);
            ingredients.add(part);
        }
        result.add("ingredients", ingredients);
        JsonArray stations = new JsonArray();
        if (recipe.requiredCraftingStations != null) for (var station : recipe.requiredCraftingStations)
            if (station != null && station.name != null) stations.add(station.name);
        result.add("stations", stations);
        return result;
    }
}
