package de.omegazirkel.risingworld.shop.online;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.omegazirkel.risingworld.shop.TraderService;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Set;
import net.risingworld.api.definitions.Clothing.ClothingDefinition;
import net.risingworld.api.definitions.Clothing.Type;
import net.risingworld.api.definitions.Definitions;
import net.risingworld.api.objects.Clothes;

final class TraderClothing {
    private TraderClothing() {}

    static JsonArray read(Clothes clothes) {
        JsonArray result = new JsonArray();
        if (clothes == null) return result;
        for (Type slot : Type.values()) {
            var garment = clothes.get(slot);
            if (garment == null || garment.getDefinition() == null) continue;
            JsonObject entry = new JsonObject();
            entry.addProperty("slot", slot.name());
            entry.addProperty("itemName", garment.getDefinition().name);
            entry.addProperty("color", garment.getColor() & 0xFFFFFF);
            result.add(entry);
        }
        return result;
    }

    static void checkColor(int requested, int existing) {
        if (requested != existing) throw new IllegalArgumentException("colorUnsupported");
    }

    static void update(TraderService service, long npcId, Clothes clothes, JsonObject request) {
        if (clothes == null) throw new IllegalStateException("clothingUnavailable");
        var complete = request.get("complete");
        var array = request.get("clothing");
        if (complete == null || !complete.isJsonPrimitive() || !complete.getAsJsonPrimitive().isBoolean()
                || array == null || !array.isJsonArray() || array.getAsJsonArray().size() > Type.values().length)
            throw new IllegalArgumentException("clothing");
        var selections = new EnumMap<Type, ClothingDefinition>(Type.class);
        var occupied = EnumSet.noneOf(Type.class);
        for (var entry : array.getAsJsonArray()) {
            if (!entry.isJsonObject()) throw new IllegalArgumentException("clothing");
            JsonObject garment = entry.getAsJsonObject();
            if (!Set.of("slot", "itemName", "color").containsAll(garment.keySet()) || !garment.has("itemName"))
                throw new IllegalArgumentException("clothing");
            Type slot = Type.valueOf(TraderRequests.string(garment, "slot"));
            if (selections.containsKey(slot)) throw new IllegalArgumentException("slot");
            if (garment.get("itemName").isJsonNull()) {
                selections.put(slot, null);
                continue;
            }
            var definition = Definitions.getClothingDefinition(TraderRequests.string(garment, "itemName"));
            if (definition == null || definition.types == null || !Arrays.asList(definition.types).contains(slot))
                throw new IllegalArgumentException("itemName");
            // Clothes.add(short, int) takes a variant, not an RGB value.
            var current = clothes.get(slot);
            if (garment.has("color") && current != null && current.getID() == definition.id)
                checkColor((int) TraderRequests.number(garment, "color", 0xFFFFFF), current.getColor() & 0xFFFFFF);
            for (Type type : definition.types) {
                if (!occupied.add(type) && selections.values().stream().noneMatch(s -> s != null && s.id == definition.id))
                    throw new IllegalArgumentException("slotConflict");
            }
            selections.put(slot, definition);
        }
        byte[] before = clothes.serialize();
        try {
            // Keep unchanged garments, including their native color and variant.
            for (Type slot : Type.values()) {
                if (!complete.getAsBoolean() && !selections.containsKey(slot)) continue;
                var current = clothes.get(slot);
                var desired = selections.get(slot);
                if (current != null && (desired == null || desired.id != current.getID()))
                    clothes.remove(current.getID());
            }
            for (var definition : selections.values()) {
                if (definition != null && !clothes.has(definition.id)) clothes.add(definition.id);
            }
            for (var entry : selections.entrySet()) {
                var garment = clothes.get(entry.getKey());
                var desired = entry.getValue();
                if (desired == null ? garment != null : garment == null || garment.getID() != desired.id)
                    throw new IllegalArgumentException("slotConflict");
            }
            if (!service.saveClothing(npcId, clothes.serialize())) throw new IllegalStateException("persistenceFailed");
        } catch (RuntimeException ex) {
            if (!clothes.deserialize(before)) throw new IllegalStateException("uncertain");
            throw ex;
        }
    }
}
