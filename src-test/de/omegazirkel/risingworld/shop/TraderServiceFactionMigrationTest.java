package de.omegazirkel.risingworld.shop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import org.junit.Test;
import net.risingworld.api.utils.Quaternion;
import net.risingworld.api.utils.Vector3d;

public class TraderServiceFactionMigrationTest {
    @Test
    public void existingTraderRecordsReceiveZeroFactionId() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            try (var statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TABLE shop_traders(npc_id BIGINT PRIMARY KEY,name TEXT NOT NULL,created_by TEXT NOT NULL,
                        created_at BIGINT NOT NULL,system_offers_file TEXT NOT NULL DEFAULT 'default-trader.json',
                        plugin_shop_enabled INTEGER NOT NULL DEFAULT 1)
                        """);
                statement.execute("INSERT INTO shop_traders(npc_id,name,created_by,created_at) VALUES(1,'Old','Admin',1)");
            }
            TraderService traders = new TraderService(connection);
            Trader old = traders.find(1L).orElseThrow();
            assertEquals(0, old.factionId());
            assertEquals(0, traders.factionTraderCount(12));
            assertFalse(traders.factionTraderNameExists(12, "Old", 0));
            assertNull(traders.clothing(1L));
            byte[] wornClothing = new byte[] { 1, 2, 3, 4 };
            assertTrue(traders.saveClothing(1L, wornClothing));
            assertArrayEquals(wornClothing, new TraderService(connection).clothing(1L));
            assertTrue(traders.transform(1L).isEmpty());
        }
    }

    @Test
    public void confirmedTransformSurvivesMetadataChangesAndFailedWritesUntilDeletion() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            TraderService traders = new TraderService(connection);
            try (var statement = connection.createStatement()) {
                statement.execute("INSERT INTO shop_traders(npc_id,name,created_by,created_at) VALUES(1,'Old','Admin',1)");
            }
            Vector3d position = new Vector3d(30000.000123, -1.25, 4.875);
            Quaternion rotation = new Quaternion(0.5f, -0.5f, 0.5f, 0.5f);
            assertFalse(traders.saveTransform(2L, position, rotation));
            assertTrue(traders.saveTransform(1L, position, rotation));
            assertFalse(traders.saveTransform(1L, new Vector3d(Double.POSITIVE_INFINITY, 0, 0), rotation));
            assertFalse(traders.saveTransform(1L, position, new Quaternion(0, 0, Float.NaN, 1)));
            connection.setAutoCommit(false);
            assertFalse(traders.saveTransform(1L, position, rotation));
            connection.setAutoCommit(true);
            assertTrue(traders.rename(1L, "New").isPresent());
            try (var statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TRIGGER reject_update BEFORE UPDATE ON shop_trader_transforms
                        BEGIN SELECT RAISE(IGNORE); END
                        """);
            }
            assertFalse(traders.saveTransform(1L, new Vector3d(), new Quaternion()));
            TraderService reopened = new TraderService(connection);
            var saved = reopened.transform(1L).orElseThrow();
            assertEquals(position.x, saved.position().x, 0.0);
            assertEquals(position.y, saved.position().y, 0.0);
            assertEquals(position.z, saved.position().z, 0.0);
            assertEquals(rotation.x, saved.rotation().x, 0.0f);
            assertEquals(rotation.y, saved.rotation().y, 0.0f);
            assertEquals(rotation.z, saved.rotation().z, 0.0f);
            assertEquals(rotation.w, saved.rotation().w, 0.0f);
            assertTrue(reopened.delete(1L));
            assertTrue(reopened.transform(1L).isEmpty());
        }
    }
}
