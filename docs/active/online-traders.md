# Online trader management

OZ Shop owns trader definitions, stock, Wallet-backed cycles and NPC clothing. Manager authorizes each operation for the selected server and uses the existing Tools GameConnector feature `traderManagementV1`. The plugin checks the world setting again before accepting a request. Use a matching Tools build with document requests and feature readiness events.

- [x] Add an opt-in setting, lifecycle events, protected file handling and server-thread operations.
- [x] Validate documents, read prices from Shop and preserve compatible stock by trader and normalized offer ID.
- [x] Record mutation claims and outcomes in SQLite. Test reopen, stale or destructive changes, malformed settings and protected paths.
- [ ] Verify file edits, name, clothing, stock and cycle results in Development through Manager. Reopen after reload and compare the stored state.
- [ ] Check that other administrator sessions receive changes and that disabling the setting revokes open sessions. Verify in-game management offline.

## Activation and recovery

Set `onlineTraderManagement` to `true` in the active world settings or use the Shop admin settings. The default is `false`. A successful settings reload publishes availability immediately. Missing, unreadable or malformed settings fail closed. Use the same setting to turn off online access before rolling back. Keep the database, custom files and recorded request IDs.

The Shop loader can redirect a dedicated server to a sibling development checkout. Remote trader operations reject that layout. Run each server with its own plugin directory. The feature reads only flat offer documents in this directory. The packaged system, tier, complete and default trader files, central and zone assignments and faction files are read-only. Faction trader management stays in-game because it includes separate authorization, stock reservations and file renaming.

Every mutation claims a UUID in `shop_online_requests` before applying an effect. The row stores the administrator, target, operation, timestamp and outcome. A pending or uncertain result requires inspection of the affected file, stock or Wallet entries before another operation. Never retry a mutation automatically. An older plugin can ignore the additional table.

## Files and stock

Read the document revision before saving. The server validates syntax, flat fields, duplicate identifiers and items, variants, stock constraints and currencies. Unknown flat metadata survives unchanged. Disabled invalid placeholders from the complete catalog are accepted only when they match the packaged row. The historical loader cannot preserve Unicode escape sequences or exponent notation. Use literal UTF-8 strings and ordinary decimal notation.

A custom file is published atomically in the offer directory. Existing files use a revision check immediately before replacement. The Shop reads assignments on demand and refreshes affected open overlays. Existing stock follows its trader and offer ID. New rows use the normal lazy stock initialization. Removing a stocked offer, changing its item identity, lowering a limit below current stock or reusing an orphaned stock ID is rejected. Use the in-game settlement workflow for stocked removals. A failed validation leaves the file and existing stock intact.

File names use ASCII letters, digits, spaces, dots, underscores and hyphens with a `.json` suffix. The remote interface accepts up to 3 MiB and 5,000 offers per document. A file listing covers up to 256 JSON files within a 24 MiB aggregate budget. File metadata is cached by size and modification time. Reads and updates use the actual document content for revision checks.

## Operations

Manual cycles use the scheduled Shop reconciliation path and report per-trader completion, failed offers and the next cycle. Each global request covers up to 64 traders and 5,000 offers. A trader exceeding the remaining budget receives a limit error. A wallet or persistence failure can produce a partial result. Inspect the result before taking further action.

The Plugin API exposes clothing slots and a color getter. The second parameter of Clothes.add(short, int) selects the variant. There is no public color setter. Keep existing garments intact and apply the native default for replacements. The editor supports partial and complete sets through the NPC clothing API and saved clothing bytes. Verify colors, overlapping slots and restored appearance in a live world.

The visual editor calls `previewTraderOffer` for a draft. Each assigned trader uses its own live stock and effective currency. An unassigned draft uses its initial stock. This operation never initializes or updates stock. The in-game editor can also select a Wallet currency or inherit the default.

## Validation

The Manager requests all item pages without a recipe filter. The plugin uses explicit item and object variant IDs with base ID 0, falling back to the inclusive maximum when IDs are missing. Construction textures retain their own selection rules. Overview counts are cached per file during each request. An unreadable file or exhausted count budget leaves the count unknown. Details and writes still validate the selected file.

Run `mvn -B test`, `mvn -B -DskipTests package` and `scripts/verify-plugin-api.sh --summary` with Java 25. Check the clothing methods against the packaged Plugin API. For integration, use an authorized test administrator and a second session. Edit a custom file shared by two traders, verify independent stock and reject a stale revision. Run a cycle with a unique request ID and verify replay rejection after reload. Confirm that a non-admin and an administrator from another server cannot read the data.
