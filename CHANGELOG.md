# Changelog

All notable changes to OnyxShop are documented here.

OnyxShop is currently **unreleased / pre-public**. The version remains `1.0.0`; this file tracks the
changes accumulated before the first public release.

## [Unreleased]

### Fixed

- Prevented item loss and money loss when a purchase is only partially delivered: undelivered items are
  refunded, reserved limited stock is released, menu stock is corrected, and dynamic pricing and
  `PostTransactionEvent` use the delivered amount.
- Applied the same partial-delivery accounting to menu purchases, shift purchases, and the public
  `OnyxShopHook` purchase API.
- Made sell-limit checks, payouts, and limit decrements atomic across menu, command, and API sell paths.
- Restored inventory snapshots when a sell transaction is aborted before payment, instead of leaving
  items removed.
- Rejected invalid `PreTransactionEvent` prices (negative or `NaN`) before paying the seller.
- Added zero-quantity guards for item matching, sellable-stack scans, priced stack construction, and
  enchant-cost calculation so an empty/zero stack cannot be treated as a full stack.
- Prevented negative stock/sell-limit API values from reversing the mutation direction.
- Fixed `PlayerItems.getFinalAmount` so `max-buy` is still enforced when `dropItemsOnGround` is enabled;
  the flag now bypasses only the inventory-capacity clamp.
- Fixed `/sellall <amount>` overselling: a finite request no longer sells an entire shulker box, and
  shulker shell sales now respect both `maxSell` and the sell limit, including contents sold in the same
  call.
- Fixed `/sellall` without an amount so later shulker slots are still treated as unlimited after loose
  items have reduced the running amount.
- Fixed sell-limit/stock reads for missing database rows: a missing row now uses the configured
  starting limit/stock, while a real database read failure still fails closed.
- Escaped section prefixes in reset stock SQL (`LIKE ... ESCAPE '!'`) so resetting `blocks` cannot also
  delete `blocks_nether`, `myblocks`, or similar section IDs.
- Fixed `ItemEconomy.withdrawBalance` leaving partially removed currency items when the total balance is
  insufficient; touched inventory slots are restored.
- Fixed stock/sell-limit reload paths so failed reads do not overwrite cached values with zero and
  unflushed batch writes are not replaced during reload.
- Fixed reset ordering on SQLite: `SQLBatch.saveLast` now enqueues the reset under the batch lock and
  drains the single FIFO writer, so an older queued stock/sell-limit update cannot land afterwards and
  resurrect the value that was just reset.
- Made `SQLBatchQueue.drain()` reuse `execute()` so the running flag and queue reconcile after the
  final poll, closing the shutdown lost-wakeup window where a batch could be stranded.
- Fixed `DisplayCacheProvider` and price-restoration shutdown/reload null handling.
- Fixed rotating-shop reloads: stale Quartz jobs for removed or retyped shops are deleted, changed cron
  expressions are rescheduled, and `SchedulerException` is reported as a load failure.
- Made `getNextFire` null-safe for missing triggers and snapshot `getNextFireTime()` once to avoid a
  null race during rotation.
- Fixed restock jobs whose last fire has no next trigger time; they now use the current time instead of
  throwing a `NullPointerException`.
- Serialized transaction-log cache and pending-batch list access and replaced the shared
  `SimpleDateFormat` with an immutable formatter, so concurrent Folia region-thread logging cannot
  corrupt or drop entries; batch SQL writes stay outside the list lock.
- Fixed update-check version comparison: dotted versions are compared part-by-part instead of being
  concatenated into a single number, so a larger patch/minor (for example `1.2.10` versus `1.2.9`)
  no longer produces false or missed update notices.
- Fixed `/editshop` `stack-size` validation in the item and section editors and at item load: the
  vanilla-cap check was inverted in the section editor and never rejected the value, while
  zero/negative sizes were accepted; `stack-size` must now be at least 1 and, when illegal stacks are
  disabled, at most the material's max stack size.
- Fixed provider-item serialization for `/editshop addhanditem`: ItemsAdder/MMOItems/Nexo and other
  provider materials now write `stack-size` for stacks, so the stored price covers the same amount the
  player saw instead of charging a stack price for a one-item shop item.
- Stopped the SQLite display-cache timer from reloading stock, sell limits and dynamic prices from the
  database: those in-memory caches are authoritative and their SQL writes are queued, so a refresh
  could resurrect sold stock/limits and roll prices back to the previous save.
- Fixed search GUI pagination to derive the content capacity from the actual inventory (and nav bar)
  instead of a hardcoded 45 slots, so no results are skipped between pages, the navbar is not
  overwritten on short result lists, and an empty result set reports one page instead of zero.
- Fixed `PageLayout` accepting a static item whose slot equals the page content capacity, which
  appended it past the page (into the navbar row) instead of reporting it as out of range.
- Fixed `PageLayout` sizing from item count alone: a sparse explicit slot such as 44 on a six-row page
  is now included instead of shrinking the page to one row and dropping the static item as out of range.
- Made removing a section/item price modifier that was never set a safe no-op: both the public API and
  the editor command used to dereference a missing per-player modifier map, and a missing shop
  section/item, and throw a `NullPointerException`.
- Fixed a `NoSuchElementException` when adding a shop item to an empty last page; a full page is still
  replaced in the shop config and becomes visible after reload.
- Rejected non-finite prices (`Infinity`/`NaN`) from `PreTransactionEvent` and the public buy/sell API
  paths, not just negative values, so a third-party listener cannot push an infinite payout into an
  economy provider.
- Made cron error reporting null-safe: a parser runtime exception without a cause now logs its own
  message instead of throwing a second `NullPointerException` from the error handler.
- Fixed the public `buyItemStock`/`sellItemLimit` return values: safe finite mutations now return the
  quantity actually bought/sold instead of the pre-mutation remaining limit, and unlimited mode returns
  the requested quantity instead of `-5`.
- Made setting a section/item price modifier for a section/item that is no longer loaded record the
  modifier without dereferencing a missing `ShopSection`/`ShopItem`.
- Fixed editor add-item page allocation with non-contiguous page ids (`page1`, `page3`) in both the
  command and in-GUI create-item paths: the first free `pageN` is now used instead of overwriting an
  existing page.
- Fixed editor add-item position resolution when `pages` or the last page's `items` section is absent:
  it now targets `pages.<page>.items.1` instead of creating malformed `pages.pagepage...` keys or
  throwing a `NullPointerException`.
- Fixed rotating-shop history sizing: the rotation window now uses ceiling division and terminates on
  the final partial rotation instead of retrying forever for unseen items that do not exist.
- Clamped `sellgui-screen.gui-rows` to 1-6 rows so an oversized value cannot create an invalid
  inventory that fails to open.
- Kept at least one content row on the main menu, `/sellgui`, search, category, and rotating-shop
  pages when their navbar is enabled: a configured or auto-sized one-row page now expands to two rows
  instead of letting the navbar overwrite every goods slot.
- Removed leftover `System.out.println` NBT debug output from the editor import path.

### Changed

- Reduced supported languages to the four primary locales: English (`lang-en.yml`), Indonesian
  (`lang-id.yml`), Hindi (`lang-hi.yml`) and Simplified Chinese (`lang-zh_cn.yml`). Only these bundled
  files are copied and loaded per player; other files left in `lang/` by earlier installs are ignored.
- Split the configuration into four purpose-scoped files: `config.yml` (language, economy, storage,
  scheduler, performance, debug, items, selling, transactions, players, placeholders, commands),
  `modules.yml` (dynamic pricing, seasonal pricing, discounts, sell multipliers, shop stands, spawners,
  events), `integrations.yml` (DiscordSRV, update checker, bStats, marketplace) and `gui.yml` (menus,
  navigation bars, transaction screens, lore, sounds, bedrock). Keys are kebab-case with explicit units
  (`-millis`, `-ticks`, `-seconds`, `-percent`) and the switchable feature sections each own an `enabled` key. The
  shipped GUI was restyled: black menu fills, cyan/light-blue/lime navigation bars, a player-head
  profile card showing balance and level, and centred confirm buttons behind red/lime amount controls.
- Debug logging now defaults to off; verbose developer output moved to `debug.verbose`.
- Blocked worlds moved from `disabled-worlds-per-command` plus the global `enable-disabled-worlds`
  switch to `commands.<name>.disabled-worlds`, where a non-empty list is the switch.
- Level rewards are the `events.level-rewards.rewards.<level>` map; levels 20/25/30 now pay the
  configured high-tier amount instead of the standard one.
- Layout uploads treat `config.yml` plus `modules.yml` as the single opt-in toggle, always include
  `gui.yml`, and never upload the server-specific `integrations.yml`.
- Replaced the shaded Quartz scheduler and its vendored jar with an in-process cron evaluator
  (`util.cron.CronExpression`); expression syntax, configured scheduler timezone, next-fire timestamps,
  and the change/warn logging around restock and rotation schedules are unchanged. On MySQL/PostgreSQL
  networks exactly one server runs the cron side effects, elected through a short `cron_leader` database
  lease renewed every two seconds.
- Admin stock commands use the same locked stock-update path as transactions; `addstock` adds to global
  stock and `playerstock add all` applies to all players with existing stock records.
- Reused a single immutable `Gson` instance in `TransactionLog` instead of allocating several per
  transaction.
- Documentation now records the pre-release migration policy: behavior-only fixes require no database or
  config migration, and the schema is created only through idempotent `CREATE TABLE IF NOT EXISTS`
  statements.

### Tests

- Added cron-expression tests for bare `L`, `L-n`, `L-nW`, and for rejecting duplicate day specials in
  one field.
- Updated SQL query and player-stock tests for escaped section patterns and nullable stock/limit reads.
- Added regression tests for SQLite display-cache refresh not resurrecting queued stock/limit changes or
  stale dynamic prices, and for removing never-set price modifiers without throwing.
- Added tests for the first-free page-number allocator, rotating-shop history windows (including the
  final partial rotation and empty/short shops), sparse `PageLayout` slots, and provider-item
  `stack-size` serialization.
- Added a reset-order regression test proving a queued stock write cannot land after the reset batch.
- Added safe-buy/safe-sell return-value tests for finite and unlimited stock/limit modes.
- Added navbar-aware screen-size tests for configured rows and auto-sized single-result searches.
- Added configuration-shape and read-coverage tests: the four packaged files must contain the new
  roots, and every literal key read through `getConfig`/`getModules`/`getIntegrations`/`getGui` must
  resolve in the file that owns it.
- Full suite: 94 tests, 0 failures, 0 errors.

### Compatibility

- No database schema migration is required for these changes.
- There is no configuration migration for the previous `config.yml`/`gui.yml` layout. Delete (or start
  with a fresh) `plugins/OnyxShop/` folder so `config.yml`, `modules.yml`, `integrations.yml` and
  `gui.yml` regenerate from the packaged defaults; keys carried over from the old layout are ignored.
  Shop files (`shops/`, `example.yml`), `lang/` and `enchant-costs.yml` keep their current shape.
- Existing pre-release SQLite/MySQL/PostgreSQL databases remain loadable; verify upgrades on a copy, not
  against live data.
