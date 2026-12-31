# PLANS.md

## Trader positioning and offer visibility

Shop stores Show all per player and the last confirmed transform per trader in the world database. OZ Tools owns positioning sessions and locks. Install the matching Tools build first. The additive table preserves existing traders. Roll back by restoring both plugin builds together after cancelling active edits. The previous Shop build ignores the new table.

- [x] Restore Show all across merchants and expose it in Saved Data.
- [x] Recheck trader management rights, persist only successful saves and restore on startup and NPC spawn.
- [x] Test SQLite migration, failed writes, deletion and player isolation. Check the Shop build and API calls.
- [x] User accepted Show all persistence and the positioning interface.
- [x] User accepted the wider German label and cursor release after positioning.

- [x] Index ingredient prices by source and apply native default garment variants.
- [ ] Verify a multi-slot replacement and a recipe price comparison on Development.

- [x] Share game variant IDs between online validation and selection. Isolate trader overview counts from offer validation.
- [ ] Verify Johanna in Manager after reload. Select egg.3, validate the unchanged file and check that egg.4 is rejected without saving.

- [x] Add mode-based item browsing and shared offer sockets to the Systemshop and NPC trader overlays.
- [ ] Verify Buy, Sell, Show all, search, tooltips and live stock updates with two open trader overlays on Development.

- [x] Persist market assignments and bind purchase callbacks, sale quotes and refunds to the resolved currency.
- [ ] Verify on Development with a trader inside a shop zone. Check inherited and explicit currencies, a stale quote, unavailable codes, inventory rollback and non-admin access.

- [x] [Provide optional trader markers to OZ Map](docs/archive/2026-12-21-map-m6.md). Accepted on Development including clustering.
- [x] Apply optional OZ Tools UI theme colors to shop UI.

Planning is stored in repository-local docs.

- Online trader management: [docs/active/online-traders.md](docs/active/online-traders.md)
- Active implementation tasks: [docs/active/](docs/active/)
- Faction traders: [docs/active/faction-traders.md](docs/active/faction-traders.md)
- Ingame offer editor: [docs/active/ingame-offer-editor.md](docs/active/ingame-offer-editor.md)
- Trader generator: [docs/active/trader-generator.md](docs/active/trader-generator.md)
- System-offer default conversion audit: [docs/active/system-offers-default-conversion-audit.md](docs/active/system-offers-default-conversion-audit.md)
- Complete-catalog base-price API: [docs/active/property-clearance-base-price-api.md](docs/active/property-clearance-base-price-api.md)
- Roadmaps and larger plans: [docs/roadmaps/](docs/roadmaps/)
- Completed phase summaries: [docs/phase-archive.md](docs/phase-archive.md)
- Planning and documentation standards: [docs/policies/repository-policy.md](docs/policies/repository-policy.md)

Every implementation plan must include objective, ownership, dependencies, risks, validation strategy, affected repositories/plugins, rollback considerations, and a markdown checkbox checklist.

## Player erasure

- [x] Remove per-player daily sell counters without changing global totals.
- [ ] Connect to the shared erasure coordinator and validate with an active faction trader operation on Development.

The SQLite deletion is repeatable; a pre-erasure database backup is the rollback point. The coordinator must retry after any active faction payout has completed.

## Clothing Item Resolution

- [x] Replace generic clothing placeholders with concrete definition offers in the complete catalog
- [x] Resolve concrete clothing icons for enabled system offers
- [x] Validate generated default and tier offer files

## Construction Item Resolution

- [x] Merge construction-definition textures with recipe-backed texture variants
- [x] Add concrete construction offers and icons to the complete catalog
- [x] Validate generated default and tier offer files

## Backlog validation (2026-10-15)

- [x] Implement: Trader settings now offer random catalog clothing and a copy of the player's worn clothing. Selected clothing is stored in an additive SQLite table and restored on plugin reload.
- [ ] Verify behavior on Development after upload, including persistence and permissions where relevant.
