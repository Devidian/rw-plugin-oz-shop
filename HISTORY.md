# History / Changelog / Commitlog

<https://www.conventionalcommits.org/en/v1.0.0/>

## Unreleased

## [0.18.0] - 2026-12-31

Shop remembers “Show all” across merchants. Check your preference under Saved Data. Merchant managers can preview a new position and rotation before saving. Requires OZ Tools 0.47.0.

## [0.17.2] - 2026-12-31

- Fixed shop cards and tooltips showing the wrong price for low stock. They now use the rounded price for each trading direction.

## [0.17.1] - 2026-12-31

- Fixed profitable resale loops in system shops and NPC trades. Buybacks now use the resulting stock level and round payouts down. Zero-payout sales are blocked before item removal.

## [0.17.0] - 2026-12-31

Add ingredient base-price lookup by source file. New custom hybrid offers restock one unit per tick with both daily limits set to zero. Preserve existing garment colors when changing outfits.

Fixed missing final item and object variants such as rainbow egg (egg.3) in the online editor. An unknown variant in one file no longer blocks the trader overview.

Systemshop and NPC trader offers use item sockets with Buy/Sell mode, Show all, scoped stock and merchant price tooltips.

Optional Manager administration for existing traders, stock, clothing, custom offer files and manual economic cycles. Disabled by default. Requires compatible OZ Tools GameConnector document requests.

## [0.16.0] - 2026-12-26

Shop zone and trader currency assignments, currency-aware quotes, payments and refunds. Requires OZ Tools 0.44.0 and multi-currency Wallet.

## [0.15.0] - 2026-12-22

Find traders on OZ Map and check their owners, available balances and goods countdowns. Faction balances require trader management rights.

Requires Rising World 0.9.4.5 and OZ Tools 0.42.0 or later. OZ Map is optional.

## [0.14.6] - 2026-12-18

- Shop and trader tabs highlight in gold or orange on hover. Buy and sell buttons retain their styling when their state changes.
- Requires Rising World 0.9.4.5 and OZ Tools 0.37.0.

## [0.14.5] - 2026-12-11 | UI theme support

- Shop cards, controls and balance displays adopt OZ Tools UI themes.
- Theme colors are provided by OZ Tools 0.34.0 or later. Older versions retain the existing appearance.

## [0.14.4] - 2026-12-04 | Localized tooltips

- The shop window close button now displays a German or English tooltip.

## [0.14.3] - 2026-12-01 | Rising World 0.9.4 compatibility

- Update compatibility for Rising World 0.9.4.
- Show technical water drops and smoke using the selected game language.


## [0.14.2] - 2026-11-27 | OZ Shop trader and configuration reliability

- Trader outfits still restore after reload. A failed appearance change restores the prior outfit.
- Offers and zone configuration use the same JSON reader. Existing formats and active commands are supported.

## [0.14.0] - 2026-10-15 | Trader clothing controls

- Trader settings now offer random catalog clothing and a copy of the player's worn clothing. Selected clothing is stored in an additive SQLite table and restored on plugin reload.

## [0.13.0] - 2026-10-14 | Faction traders

- feat: add faction traders with dedicated files, faction Wallet payouts, and reserved player-supplied stock.
- fix: exclude faction trader stock from automatic ticks and world-account liquidation.
- fix: offer male and female private/faction trader creation in the radial menu with distinct icons; keep registered dummies stationary after spawn and reload.
- fix: confirm all radial trader placements, write ASCII-safe faction offer filenames, and complete delayed NPC appearance and clothing setup after registration.
- change: allow faction trader stock limits while keeping target stock at zero; use native placement and dissolution confirmations with faction-specific account and removal text.
- change: display the owning faction's name in faction trader headers, with the stored faction ID as fallback.

## [0.12.0] - 2026-10-13 | Independent shop controls

- feat: control global system and plugin shops independently, with separate shop-area overrides and matching offer tabs.
- change: remove the redundant Shop enabled and Require shop zone settings; effective system and plugin switches determine access.

## [0.11.2] - 2026-10-13 | Trader drain at zero target

- fix: let LOOT and HYBRID trader offers drain stock to a zero target after successful Wallet settlement.
- fix: drain at least one unit per due tick when a positive percentage would otherwise round below one.
- build: compile with Java 25 and refresh the bundled Rising World PluginAPI 0.9.3.2 JAR.

## [0.11.1] - 2026-09-25 | Localized item modifiers

- fix: display game-localized item modifier names in sell condition details.

## [0.11.0] - 2026-09-23 | JSON-only settings runtime

- change: use world-scoped JSON settings only; transfer legacy Properties values manually.

## [0.10.0] - 2026-09-22 | Context offers

- feat: add an opt-in context-offer contract with per-player visibility, dynamic
  system-account payment and correlation IDs; failed fulfillment reverses the
  original Wallet transfer.

## [0.9.0] - 2026-09-15 | Complete catalog base-price API

- feat: expose cached per-unit base prices from the immutable complete system-offer catalog for sibling plugins.

## [0.8.0] - 2026-09-14 | System offer order

- feat: allow administrators to move editable system offers up or down while preserving their JSON order and economy state.
- fix: place offer-order controls clear of the target-stock action in the administrator overlay.

## [0.7.1] - 2026-09-12 | System economy limits and fixed restock

- fix: limit condition-confirmation sales to the requested amount and revalidate that amount before inventory or Wallet mutation.
- fix: calculate automatic drain from current scoped stock while retaining `drainMax` as its cap.
- change: use `restockMax` as the fixed amount added per economy tick; retired restock-rate JSON input remains tolerated and ignored.

## [0.7.0] - 2026-09-11 | Safe special-item sales and enriched trader maps

- fix: let players select the exact modified, damaged, or non-stackable items they sell and retain the correct payout.
- feat: export separate buy and sell prices, stock limits, and German and English item labels for compatible Manager maps.

## [0.6.2] - 2026-09-10 | Trader map export

- feat: export opt-in trader data with position, Wallet balance, current prices, and stock for compatible map views.

## [0.6.1] - 2026-09-06 | Item editor and localization fixes

- Fix adding items outside the enabled catalog with the requested HYBRID stock and pricing defaults.
- Restore German and English offer-editor field labels.
- Fix NPC offer removal with Wallet default currency and retry-safe remaining-stock settlement.
- build: ship JSON settings and translations only; retain existing-server migration and backups.

## [0.6.0] - 2026-09-05 | Native Shop route

- feat: expose Shop zones through the native PluginAPI webserver route.
- change: migrate Shop settings and translations to JSON and align trader overlays with the current PluginAPI runtime.

## [0.5.6] - 2026-08-12 | Trader buyback funding

- fix: fund only the modifier premium of NPC-trader buybacks from the world account, calculate that normal-modifier threshold with aggregate payout rounding, and block sales when the trader cannot cover it.

## [0.5.5] - 2026-08-10 | Economy-report setting translations

- fix: translate all economy-report settings in German and English.

## [0.5.4] - 2026-08-10 | Scope economy and trader reports

- fix: reconcile automatic stock consistently for global shops, zones, and NPC traders: system-supplied offers only restock, hybrids drain and restock, loot only drains, and player-supplied/static offers do not reconcile automatically.
- fix: keep one durable cadence per scope, initialize legacy scopes on enable, and let administrators schedule the viewed scope for its next scheduler pass.
- fix: hide global-shop tick controls when the global shop is unavailable, refresh affected open overlays after stock-changing ticks, and report a clear error for read-only trader offer files.
- feat: send optional localized economy reports with item movement, effective currency, trader name, position, balance, and profit/loss.

## [0.5.2] - 2026-08-09 | Trader quote consistency

- fix: calculate trader buyback and sale prices from the same scoped stock state in cards, detail previews, and transactions.
- fix: apply the configured spread symmetrically around the dynamic base price and round only the final buyback total.
- fix: rebuild offer cards and Wallet balances after trades and target-stock resets.

## [0.5.1] - 2026-08-09 | Hybrid trader target stock

- fix: keep hybrid NPC-trader stock unchanged when it already equals target stock

## [0.5.0] - 2026-08-08 | World-funded trader settlement

- feat: fund trader startup, replenishment, drain settlement, and modifier premiums through the Wallet world account.

## [0.4.5] - 2026-08-07 | Trader stock settlement

- fix: settle NPC trader stock drain, offer removal, and dissolution at the same stepped dynamic outbound price used for player purchases

## [0.4.4] - 2026-08-07 | Economy tick alignment

- fix: apply configured economy intervals consistently to offer drain and restock, including the next-tick display

## [0.4.3] - 2026-08-07 | In-game offer editor

- feat: add administrator in-game editing for custom zone and trader system-offer JSON files, including empty-file confirmation, catalog item selection, scoped removal, and configuration editing
- fix: retain the displayed system-offer unit sell price when the player does not currently hold the item

## [0.4.2] - 2026-08-07 | Trader access and appearance
- fix: keep NPC trader offers and transactions available when system-shop access is disabled
- feat: randomize generated dummy-NPC hairstyles within the supported male and female ID ranges
- change: broaden trader clothing choices and add a 25% compatible-hat chance

## [0.4.1] - 2026-08-06 | Trader generation and lifecycle

- feat: add configured stationary NPC trader generation through `/shop createtrader`, `/shop ct`, and the Shop radial menu
- feat: add first-run trader name/outfit configuration and DE/EN localized trader prefixes
- fix: reapply generated trader identity, outfit, gender, invulnerability, static flag, and supported skin appearance after NPC initialization
- fix: lock generated traders instead of making them static
- feat: add confirmed trader-shop dissolution with base-price stock settlement, world-account transfer, and Wallet archival
- fix: apply configured dummy-NPC clothing after native initialization, matching the Boss plugin's proven sequence
- change: defer generated trader hairstyles pending a Rising World dummy-NPC API/renderer issue report
- fix: automatically dissolve Shop-owned traders whose NPC was deleted or killed before Shop enables

## [0.4.0] - 2026-08-06 | NPC traders

- feat: add admin NPC trader registration, interaction shops, isolated offers and Wallet system accounts
- feat: settle trader purchases/sales against the trader account and expose trader settings and management UI
- change: align the hard OZ Tools dependency with the current 0.23.13 runtime

## [0.3.12] - 2026-08-05 | World-account settlement

- feat: route successful system and plugin-offer purchases into the Wallet world account with idempotent refunds

## [0.3.11] - 2026-07-31 | Plugin purchase feedback and zone access

- feat: add optional per-player confirmation dialogs and success message boxes for plugin offers
- fix: keep the administrator Zone tab reachable and styled as an administration tab when shop zones are required
- fix: shorten the shop-zone setting description to fit the settings interface

## [0.3.10] - 2026-07-26 | Concrete system-shop items

- fix: resolve concrete clothing definitions and icons in system-shop offers
- fix: add concrete clothing entries to the complete catalog and enable supported workbench recipes
- fix: resolve concrete construction definitions, textures, and icons in system-shop offers
- fix: add recipe-backed construction variants to the complete catalog and generated defaults

## [0.3.9] - 2026-07-24 | Shared runtime bridges

- refactor: use the central OZ Tools Wallet bridge
- refactor: keep the plugin entry point limited to lifecycle wiring and event delegation
- change: update the shared OZ Tools dependency to version 0.23.8

## [0.3.8] - 2026-07-24 | System-shop inventory and buyback improvements

- feat: add a system-shop search toggle that limits offers to items currently held in the player's inventory
- fix: localize successful system-shop purchase and sale chat notifications
- change: classify formerly unclassified valid system offers as enabled T0 Trash / Common loot
- feat: add the drain-only `LOOT` stock mode and assign it to all T0 offers
- feat: price system-shop buybacks by item durability and modifier, with a sale confirmation breakdown

## [0.3.6] - 2026-07-20 | Focused system-shop refresh

- fix: recognize hybrid Anvil inventory items when selling to the system shop
- fix: update only the selected offer and its detail area after a system-shop trade

## [0.3.5] - 2026-07-20 | Advanced button controls

- change: use the stable shared OZ button controls in Shop overlays

## [0.3.4] - 2026-07-20 | Settings translations

- fix: localize all registered Shop admin settings

## [0.3.3] - 2026-07-20 | Update metadata

- change: publish the canonical GitHub release source for OZ Tools update management

## [0.3.2] - 2026-07-17 | Durability-adjusted system buyback

- fix: calculate system-shop buyback payouts per removed item's durability and reject zero-durability items
- fix: restore durability, status and modifier when a failed Wallet deposit rolls back a shop buyback

## [0.3.1] - 2026-07-17 | Configurable stock reconciliation

- feat: make the automatic stock reconciliation interval configurable in hours, defaulting to one hour
- fix: retain fractional drain/restock time until a whole-item stock change occurs

## [0.3.0] - 2026-07-15 | Hourly stock replenishment

- fix: apply configured restock percentages per elapsed hourly reconciliation step
- fix: enforce `restockMax` as a per-hour cap while reconciling overdue stock

## [0.2.3] - 2026-07-14 | Icon set and export polish

- change: rename Shop icon keys to their final semantic names
- feat: add route-ready shop-zone export DTOs, service, and exposure setting for manager bridges

## [0.2.1] - 2026-06-13 | Sword offer classification

- fix: classify and enable the common `sword2` system offer

## [0.2.0] - 2026-06-08 | Dynamic economy and shop zones

- fix: close the radial menu before building and opening the Shop overlay
- fix: mark unresolved constructionitem and clothingitem offers invalid and disabled
- build: generate the runtime system-offers.default.json from the complete offer catalog without invalid or unclassified offers
- perf: preload active system-offer icons during server startup
- change: classify invalid system offers as disabled static goods and exclude them from tier splits
- change: classify volcanic rock and sandstone as T1 basic stone resources
- change: enable all tradeable classified default system offers and price unclassified offers at 500
- build: split default system offers into always-enabled per-tier JSON files for distribution
- change: classify safe default-offer food, animal-product, small-animal, seed, and sapling families and apply tier stock defaults
- change: standardize comparable fish and meat prices by raw, cooked, dried, and burned processing state
- fix: keep system-shop stock updates, stock rules, and ticks active when dynamic stock pricing is disabled
- fix: make system-offer JSON definitions authoritative on reload while preserving DB runtime stock and counters only
- change: deprecate `/shop economy` DB definition overrides; admins should edit JSON and run `/shop reload`
- change: replace default system-offer `sellEnabled`/`buyEnabled` output with `isEnabled` and derive buy/sell capability from `stockMode`
- fix: treat `STATIC` system-shop stock as unlimited and ignore sell limits for modes that do not accept player sales
- fix: apply an effective minimum restock for unconfigured `SYSTEM_SUPPLIED` offers
- docs: add the default system-offer conversion audit under `docs/active/`
- feat: add admin-only current Shop-Zone overlay tab for area marking, zone naming, offer-file selection, systemshop mode, zone removal, and scoped stock reset
- fix: price dynamic-economy bulk system-shop trades as stepped per-item stock changes instead of one bulk multiplier
- fix: disable selected system-shop buy and sell actions for zero quantity and unavailable trades
- change: show system-shop card item names without quantity prefixes and locale-aware dynamic card unit prices with three decimals
- change: color Shop action buttons by economy meaning and avoid disabled-state hover geometry issues
- fix: use German umlauts in Shop economy labels
- fix: keep selected-offer sell button position stable when toggling disabled state
- feat: show selected system-offer buy and payout previews for the entered amount
- fix: prevent partial item removal when a system-shop sell amount exceeds matching inventory
- fix: disable selected-offer sell action when the entered amount exceeds matching inventory
- change: remove background and border from compact Shop Wallet balance chips
- fix: move Shop Wallet balances above the full overlay panel and compact the selected-offer admin controls
- fix: preview selected system-offer sell payouts for the currently entered amount
- feat: show compact Wallet currency balance chips above the Shop overlay body
- feat: add admin-only selected system-offer economy diagnostics and target-stock reset action
- change: remove redundant system-offer card select text while preserving selected-card styling
- change: require OZTools 0.21.0 for shared shortcut visibility
- feat: add a Shop overlay Sell tab for system-shop buyback offers
- feat: read default stock, drain, and refill values from system-offer JSON
- feat: persist shop zones, per-zone offer-file selection, stock, drain/refill rates, and trade stats in world-scoped SQLite
- feat: add `/shop buy <offer-id> [quantity]`, `/shop sell <offer-id> [quantity]`, `/shop zoneoffers`, `/shop stock`, and `/shop economy`
- feat: add central `systemShopCurrency` and omit legacy per-offer currency/price fields from generated default offers
- feat: add stock-based dynamic system-offer prices with min/max multipliers and enforced buy/sell spread
- fix: reject player system-shop sales before payout when the scoped stock limit would be exceeded
- fix: check dynamic system-shop stock against the full requested quantity
- feat: add additive dynamic-economy offer fields for target tick placeholders and daily sell limits
- feat: persist and enforce per-player and global daily system-shop sell limits before inventory removal and Wallet payout
- feat: apply automatic economy ticks only for `SYSTEM_SUPPLIED` and `HYBRID` stock modes
- feat: add target-stock percent/max drain and restock tick behavior with legacy hourly rates as fallback
- feat: show stock mode and daily sell-limit status on system-shop cards and selected-offer details
- feat: add system-shop offer search and keep the offer list position stable when selecting an offer
- fix: localize stock-mode labels in the Shop overlay
- fix: resolve object-kit variants, including large object kits, to concrete object names in generated exports
- change: replace default system offers with the T7/T11 base-economy offer set and reprice remaining export-default `basePrice=100` placeholders
- docs: add Shop economy classification and raw material pricing reference docs
- feat: show selected-offer economy block reasons for dynamic stock and sell-limit rules
- feat: persist scoped economy overrides for stock mode, target/max stock, dynamic price settings, target ticks, and sell limits
- fix: backfill scoped target stock and stock limits from offer defaults for existing economy rows that have no explicit economy override
- fix: synchronize default system offers with all current dynamic-economy JSON fields
- change: remove deprecated `drainRate` and `refillRate` from default system offers and generated exports
- fix: preserve default daily sell limits when system offers are reloaded and backfill unconfigured economy rows
- feat: resolve generic construction, clothing, and best-effort plant item exports to concrete definition names
- feat: let admins open the Shop radial management menu from shared shortcuts while normal players open the direct shop overlay
- feat: add player setting to hide the Shop shortcut from `/ozt` and the inventory shortcut panel
- change: remove obsolete shared escape-close registration pending future API support
- docs: update Shop Plan 04 persistence and dynamic economy documentation

## [0.1.0] - 2026-05-26

- feat: seed first-release system offers from generated item definitions and recipe-based baseline prices
- feat: add system-offer `basePrice`, `buyPrice`, `sellPrice`, `sellEnabled`, and `buyEnabled` fields
- change: price system offers as single-item packages with rounded buy and sell prices
- change: show capitalized item names instead of ids in Shop table, card, and command-list views
- fix: use a Shop-specific shop-zone shared-indicator icon key
- change: use the dedicated shop-zone shared-indicator icon for shop-zone signals
- feat: add admin-controlled item and recipe definition exports for Shop planning
- feat: add a reserved dynamic-economy enable switch defaulting to disabled
- feat: add Shop radial menu Info/Status entry using the shared Tools info icon
- fix: display system-offer item icons from Rising World item definitions when available
- feat: add shared Tools Info/Status panel content for Shop and route info/status commands to it
- feat: group and localize Shop admin settings metadata
- refactor: route Shop settings logging through the main `OZ.Shop` logger
- feat: add default card layout for Shop offers with a per-player list/card preference
- feat: move the shop-zone HUD signal into the shared Tools indicator panel
- feat: require confirmation before removing shop-area status
- fix: hide the create-shop-area radial action while already inside a shop area
- feat: create `OZ - Shop` plugin from the Maven template
- feat: add plugin offer registration and synchronous purchase callback API
- feat: add Wallet-backed purchase execution with callback-failure refund attempt
- feat: add admin-editable JSON system-shop offer loading
- feat: add `/shop` list, buy, and admin reload command workflow
- feat: change system offers to `itemName` and `itemVariant` based built-in item offers
- feat: add system offer `amount` for multi-item packages
- feat: generate `system-offer-example.json` from Rising World item definitions
- feat: support per-player dynamic plugin offer prices through `ShopPriceResolver`
- feat: add public shop-offer category and source metadata for plugin registrations
- feat: expose runtime plugin-offer registry listing and bulk unregister API
- feat: report callback-failure refunds and failed compensation during purchases
- feat: add shop availability settings and area-based shop access control
- feat: add admin radial action to mark the current existing area as a shop area
- feat: add shop UI with Systemshop, Pluginshop, and admin shop-area tabs
- feat: add global system-shop enablement and per-shop-area `systemShop` overrides
- feat: add shop-zone HUD indicator below LandClaim area info
- docs: document Shop API, install/update scope, and example plugin registration
- fix: send configured welcome message to all players instead of admins only
## Unreleased
- OZ Map can show live trader locations, owners, available balances and goods countdowns. Faction balances require trader management rights.

- fix: keep NPC trader offers available when the global or zone system shop is disabled
- change: randomize generated trader hats at 25 percent and expand the default outfit combinations
- feat: randomize generated dummy hairstyles from the supported gendered ID ranges
