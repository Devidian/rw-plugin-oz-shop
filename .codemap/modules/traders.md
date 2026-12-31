# Traders, economy and exports
<!-- codemap-id: rw-plugin-oz-shop/traders -->

## Responsibility

Manage system offer files, trader state, dynamic economy, zones and export routes. SQLite stores currency assignments. Explicit offer codes take precedence over the trader, zone, central fallback and Wallet default in that order.

## Source and tests

- [OnlineTraderService](../../src/de/omegazirkel/risingworld/shop/online/OnlineTraderService.java) dispatches opt-in, server-thread administration via [TraderConnector](../../src/de/omegazirkel/risingworld/shop/online/TraderConnector.java) and the existing Tools GameConnector. [TraderRequests](../../src/de/omegazirkel/risingworld/shop/online/TraderRequests.java) records durable mutation claims.
- [OfferFiles](../../src/de/omegazirkel/risingworld/shop/online/OfferFiles.java) indexes [ingredient prices](../../src/de/omegazirkel/risingworld/shop/online/IngredientPrices.java), protects packaged files and checks stock compatibility before atomic publication. [OnlineOfferValidation](../../src/de/omegazirkel/risingworld/shop/OnlineOfferValidation.java) validates the flat format. [TraderClothing](../../src/de/omegazirkel/risingworld/shop/online/TraderClothing.java) applies slot changes. [TraderGameData](../../src/de/omegazirkel/risingworld/shop/TraderGameData.java) supplies game definitions and shares item and object variant IDs with validation through [SystemOfferFile](../../src/de/omegazirkel/risingworld/shop/SystemOfferFile.java).
- [Activation and recovery](../../docs/active/online-traders.md), [validation tests](../../src-test/de/omegazirkel/risingworld/shop/OnlineOfferValidationTest.java) and [request tests](../../src-test/de/omegazirkel/risingworld/shop/online/TraderRequestsTest.java).

- [TraderMapProvider](../../src/de/omegazirkel/risingworld/shop/TraderMapProvider.java) supplies live trader locations via the optional Tools MapLayers bridge.

- [`TraderService`](../../src/de/omegazirkel/risingworld/shop/TraderService.java) — trader management.
- [`TraderPositioning`](../../src/de/omegazirkel/risingworld/shop/TraderPositioning.java) checks management rights and uses the shared OZ Tools NPC overlay. TraderService stores confirmed transforms by NPC ID and restores them on startup and spawn. [SQLite tests](../../src-test/de/omegazirkel/risingworld/shop/TraderServiceFactionMigrationTest.java).
- [`ShopPlayerPreferences`](../../src/de/omegazirkel/risingworld/shop/ShopPlayerPreferences.java) stores Show all across merchants in the world database. [Player isolation test](../../src-test/de/omegazirkel/risingworld/shop/ShopPlayerPreferencesTest.java).
- [`TraderAppearance`](../../src/de/omegazirkel/risingworld/shop/TraderAppearance.java) — generated visual attributes, clothing application and appearance checks. [Seeded tests](../../src-test/de/omegazirkel/risingworld/shop/TraderAppearanceTest.java) characterize selection.
- [`ShopEconomyStore`](../../src/de/omegazirkel/risingworld/shop/ShopEconomyStore.java) — economy persistence.
- [`SystemOfferFile`](../../src/de/omegazirkel/risingworld/shop/SystemOfferFile.java) — system offer input. The local [flat object parser](../../src/de/omegazirkel/risingworld/shop/JsonObjects.java) retains the established zone and offer formats. [Compatibility tests](../../src-test/de/omegazirkel/risingworld/shop/JsonObjectsCompatibilityTest.java) cover their distinct rules.
- [`ShopOverlay`](../../src/de/omegazirkel/risingworld/shop/ui/ShopOverlay.java) renders scoped stock, Buy/Sell visibility and merchant-price tooltips with the shared Tools item socket.
- [`ShopTraderRoute`](../../src/de/omegazirkel/risingworld/shop/web/ShopTraderRoute.java) — trader export route.
- [Tests](../../src-test/de/omegazirkel/risingworld/shop/) cover repository behavior. Verify relevant scenarios before implementing changes.
- [Repository index](../README.md) and [settings defaults](../../src/settings.default.json).

## Dependencies

- `rw-plugin-oz-player-factions/factions` — optional faction trader integration. [Integration source](../../src/de/omegazirkel/risingworld/shop/FactionTraderBridge.java)

- `rw-plugin-oz-wallet/runtime` — [ShopOverlay](../../src/de/omegazirkel/risingworld/shop/ui/ShopOverlay.java) uses commerceBalances. System and trader offers support Buy, Sell and Show all. Wallet sockets use enabled offers from the permitted assortments before search, stock and inventory filters.
