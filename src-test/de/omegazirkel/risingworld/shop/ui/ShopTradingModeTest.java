package de.omegazirkel.risingworld.shop.ui;

import static de.omegazirkel.risingworld.shop.ui.ShopOverlay.OfferAction.BUY;
import static de.omegazirkel.risingworld.shop.ui.ShopOverlay.OfferAction.SELL;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import de.omegazirkel.risingworld.shop.ShopEconomyStore.EconomyState;
import de.omegazirkel.risingworld.shop.ShopOffer;
import de.omegazirkel.risingworld.shop.ShopStockMode;
import org.junit.Test;

public class ShopTradingModeTest {
    @Test
    public void buyingRequiresEnoughLimitedStockForOneOfferAndIncludesUnlimitedStock() {
        ShopOffer offer = offer(ShopStockMode.HYBRID, true, true);
        assertFalse(BUY.showsSystemOffer(false, offer, stock(0, 100), () -> true));
        assertFalse(BUY.showsSystemOffer(false, offer, stock(2, 100), () -> true));
        assertTrue(BUY.showsSystemOffer(false, offer, stock(3, 100), () -> false));
        assertTrue(BUY.showsSystemOffer(false, offer, stock(0, 0), () -> false));
        assertTrue(BUY.showsSystemOffer(false, offer(ShopStockMode.STATIC, true, true), stock(0, 100), () -> false));
    }

    @Test
    public void sellingUsesPlayerOwnershipIndependentlyOfStock() {
        ShopOffer offer = offer(ShopStockMode.HYBRID, true, true);
        assertFalse(SELL.showsSystemOffer(false, offer, stock(100, 100), () -> false));
        assertTrue(SELL.showsSystemOffer(false, offer, stock(0, 100), () -> true));
    }

    @Test
    public void showAllOnlyBypassesTradingModeVisibility() {
        ShopOffer offer = offer(ShopStockMode.STATIC, true, true);
        assertFalse(offer.canPlayerSellToSystem());
        assertTrue(SELL.showsSystemOffer(true, offer, stock(0, 100), () -> false));
        assertTrue(BUY.showsSystemOffer(true, offer(ShopStockMode.HYBRID, true, true), stock(0, 100), () -> false));
        assertFalse(BUY.showsSystemOffer(true, offer(ShopStockMode.HYBRID, false, true), stock(100, 100), () -> true));
        assertFalse(SELL.showsSystemOffer(true, offer(ShopStockMode.HYBRID, true, false), stock(100, 100), () -> true));
    }

    private static ShopOffer offer(ShopStockMode mode, boolean enabled, boolean system) {
        return new ShopOffer("stone", "Stone", "", "stone", (short) 1, 0, 3,
                1.0, 2L, 3L, "OZ", "", "", "", "", false, enabled, system,
                0L, 100L, 100L, 0.0, 0.0, mode, 0.25, 4.0, 25.0, null, null);
    }

    private static EconomyState stock(long stock, long limit) {
        return new EconomyState(stock, 100L, limit, 0.0, 0.0);
    }
}
