package de.omegazirkel.risingworld.shop;

import static org.junit.Assert.*;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class TraderGameDataTest {
    @Test public void paginationCountsFilteredRowsAndCachesEachLanguageSeparately() {
        var items = new ArrayList<TraderGameData.Entry>();
        var collected = new AtomicInteger();
        for (int i = 0; i < 2 * TraderGameData.PAGE_SIZE + 1; i++) {
            int id = i;
            items.add(new TraderGameData.Entry(i % 2 == 0 ? "clothing" : "other", language -> {
                collected.incrementAndGet();
                var item = new JsonObject();
                item.addProperty("id", id);
                item.addProperty("name", language);
                return item;
            }));
        }
        JsonObject page = new JsonObject();
        TraderGameData.page(page, items, 0, "Clothing", "de");
        int offset = page.get("nextOffset").getAsInt();
        assertEquals(TraderGameData.PAGE_SIZE, offset);
        TraderGameData.page(page, items, 0, "clothing", "de");
        assertEquals(offset, collected.get());
        TraderGameData.page(page, items, offset, "clothing", "de");
        assertTrue(page.get("nextOffset").isJsonNull());
        assertEquals(1, page.getAsJsonArray("entries").size());
        assertEquals(2 * offset, page.getAsJsonArray("entries").get(0).getAsJsonObject().get("id").getAsInt());
        TraderGameData.page(page, items, offset, "clothing", "en");
        assertEquals(offset + 2, collected.get());
        assertEquals("en", page.getAsJsonArray("entries").get(0).getAsJsonObject().get("name").getAsString());
    }
}
