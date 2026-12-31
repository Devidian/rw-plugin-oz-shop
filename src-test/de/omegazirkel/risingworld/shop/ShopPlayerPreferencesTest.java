package de.omegazirkel.risingworld.shop;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.sql.DriverManager;
import org.junit.Test;

import de.omegazirkel.risingworld.Shop;
import de.omegazirkel.risingworld.tools.PlayerSettings;

public class ShopPlayerPreferencesTest {
    @Test
    public void showAllDefaultsOffAndSurvivesReopeningForOnlyTheSelectedPlayer() throws Exception {
        PlayerSettings previous = Shop.ps;
        try (var connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            Shop.ps = new PlayerSettings(connection);
            assertFalse(ShopPlayerPreferences.showAllSystemOffers(1));
            ShopPlayerPreferences.setShowAllSystemOffers(1, true);
            Shop.ps = new PlayerSettings(connection);
            assertTrue(ShopPlayerPreferences.showAllSystemOffers(1));
            assertFalse(ShopPlayerPreferences.showAllSystemOffers(2));
            ShopPlayerPreferences.setShowAllSystemOffers(1, false);
            assertFalse(ShopPlayerPreferences.showAllSystemOffers(1));
        } finally {
            Shop.ps = previous;
        }
    }
}
