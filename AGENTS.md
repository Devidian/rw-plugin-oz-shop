# AGENTS.md

## Repository Purpose

This repository owns the `OZ - Shop` Rising World plugin.

## Ownership

Owns:
- shared plugin offer registration API
- system-shop item offer file loading
- Wallet-backed purchase orchestration
- synchronous purchase callback execution
- lightweight `/shop` command workflow

Does not own:
- wallet balances, currencies, or transaction history
- feature-specific reward, teleport, claim, or marketplace business logic
- generic UI, settings, persistence, logging, or transport helpers

## Dependencies

- Hard runtime dependency: `rw-plugin-oz-tools`
- Functional runtime dependency: `rw-plugin-oz-wallet`

If `OZ - Wallet` is missing or not loaded, this plugin may load but purchases must not function and admins should be warned.

## Mandatory Workflow Rules

- Preserve the Java 25 baseline.
- Keep purchase orchestration in Shop and economy state in Wallet.
- Keep plugin-specific purchase fulfillment in the registering feature plugin callback.
- Use `rw-plugin-oz-tools` helpers for shared runtime concerns.
- Keep the complete system item catalog in `src/system-offers.complete.json`; generate the packaged `system-offers.default.json` with enabled classified T0-T11 offers only.
- Keep system item offers in JSON with `id`, `itemName`, `itemVariant`, `amount`, `basePrice`, `stockMode`, economy fields, and `isEnabled`; legacy `sellEnabled` and `buyEnabled` are deprecated compatibility input only.
- Copy `system-offers.default.json` on first run/update and generate `system-offer-example.json` from `Definitions.getAllItemDefinitions()` when missing.
- Treat public result objects, `ShopPurchaseCallback`, and main-class public API methods as sibling-plugin compatibility surface.
- Keep `README.md`, `HISTORY.md`, and `PLANS.md` aligned with behavior changes.
- Keep the `plugin.yml` entry class as the sole Rising World `Listener` and sole
  `registerEventListener(...)` target. It may only wire lifecycle, delegate
  events/settings, and expose thin compatibility facades; feature workflows,
  persistence, UI, integrations, and timers belong in thematic classes.

## Validation

- Run `mvn -B -DskipTests package` for build-impacting changes.
- Run `scripts/verify-plugin-api.sh --summary` plus targeted checks when adding or changing Rising World API calls.
- Run `mvn -B test` when tests exist.

## CodeMap

For unfamiliar modules and cross-repository impact, start at [the local CodeMap](.codemap/README.md) and use the [CodeMap skill](.agents/skills/codemap/SKILL.md). Verify relevant source and update and validate affected entries when indexed information changes.

## Temporary resources — definition of done

- Every agent owns its scratch files, processes and delegated work. Pass these
  rules to every delegate. Use a private `mktemp -d` run under an absolute
  `RW_TEMP_ROOT` (default `${XDG_CACHE_HOME:-$HOME/.cache}/risingworld/runs`)
  outside Git or explicitly ignored. Record task, owner and state in RUN,
  assign unique subdirectories and track shared users until the last exits.
- Reuse safe persistent Maven, Yarn and npm caches. Serialize conflicting
  installs or isolate divergent artifacts, SNAPSHOTs and clean verification.
  Never routinely copy whole caches. Remove temporary stores after use.
- At last use, including failure or cancellation, stop owned services and
  remove disposable outputs. Use teardown where safe. Automate deletion only
  inside verified owned scratch areas. Never sweep TMPDIR, shared caches,
  active or foreign runs, or delete by age. Before removing clones or worktrees
  verify delivery, dirty files, local-only history and other users. Preserve
  needed work and branches. Use `git worktree remove`, never recursive deletion
  of registered trees. Review stale registrations before pruning.
- Verify delegates finished, cleanup and Git registrations before closing.
  Report cleanup even if empty. List each required recovery item or blocker
  with absolute path, task, owner, reason, approximate size and cleanup date
  or trigger. Recheck at that point. Unresolved cleanup stays open.
