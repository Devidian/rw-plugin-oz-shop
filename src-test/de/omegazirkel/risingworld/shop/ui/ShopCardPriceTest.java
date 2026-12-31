package de.omegazirkel.risingworld.shop.ui;

import static de.omegazirkel.risingworld.shop.ui.ShopOverlay.OfferAction.BUY;
import static de.omegazirkel.risingworld.shop.ui.ShopOverlay.OfferAction.SELL;
import static org.junit.Assert.assertEquals;

import de.omegazirkel.risingworld.shop.DynamicEconomyPricing;
import de.omegazirkel.risingworld.shop.ShopEconomyStore.EconomyState;
import de.omegazirkel.risingworld.shop.ShopOffer;
import de.omegazirkel.risingworld.shop.ShopStockMode;
import org.junit.Test;

public class ShopCardPriceTest {
    @Test
    public void workbenchUsesOutgoingStockForPurchasesAndIncomingStockForSales() {
        ShopOffer offer = new ShopOffer("bench", "Workbench", "", "bench", (short) 0, 0, 1,
                52.8, 0L, 0L, "RWC", "", "", "", "", false, true, true,
                1L, 5L, 100L, 0.0, 0.0, ShopStockMode.HYBRID, 0.25, 4.0, 25.0, null, null);
        EconomyState stock = new EconomyState(1, 5, 100, 0, 0);
        var prices = DynamicEconomyPricing.prices(offer, stock, 1, true);
        ShopOffer priced = offer.economyCopy(1, prices.averageUnitPrice(), prices.buyPrice(), prices.sellPrice());

        assertEquals(238L, BUY.packagePrice(priced));
        assertEquals(115L, SELL.packagePrice(priced));
    }
}
