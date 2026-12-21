package de.omegazirkel.risingworld.shop;

import static org.junit.Assert.*;
import org.junit.Test;
import de.omegazirkel.risingworld.tools.bridge.MapLayers.Viewport;

public class TraderMapProviderTest {
    @Test public void visibleBoundsFollowNpcPosition() {
        var view = new Viewport(-10, -5, 10, 5, 1);
        assertTrue(TraderMapProvider.inside(view, -10, -5));
        assertFalse(TraderMapProvider.inside(view, 10, 0));
        assertFalse(TraderMapProvider.inside(view, 0, 5));
        assertFalse(TraderMapProvider.inside(view, Double.NaN, 0));
    }

    @Test public void systemTraderShowsRealZeroAndCountdown() {
        Trader trader = new Trader(5, "Jane", "private", 0, "", false);
        assertEquals("Jane\nowner: System\nbalance: 0 OZ\ncycle: 01:02:03",
                TraderMapProvider.tooltip(trader, "System", "0 OZ", 3724000, 1000, key -> key));
    }

    @Test public void privateFieldsAndMarkupAreOmitted() {
        Trader trader = new Trader(5, "<Jane>\n", "private", 0, "", false, 1);
        assertEquals("Jane\nowner: faction\nmanual",
                TraderMapProvider.tooltip(trader, null, null, 0, 1000, key -> key));
    }
}
