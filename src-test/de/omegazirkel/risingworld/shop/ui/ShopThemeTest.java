package de.omegazirkel.risingworld.shop.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ShopThemeTest {
    @Test
    public void missingThemeOrRolePreservesOriginalColor() {
        assertEquals(0x191614EF, ShopTheme.color("shop.unregisteredTestRole", 0x191614EF));
    }
}
