package com.onyxshop.files;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Paths;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/**
 * Guards the packaged configuration shape: every key the code reads must exist in the file that
 * owns it, and the pre-split roots must be gone so a stale copy cannot silently shadow a default.
 */
class ConfigShapeTest {
   private static final File RESOURCE_DIR = Paths.get("src/main/resources").toFile();

   @Test
   void configHoldsCoreSections() {
      YamlConfiguration config = load("config.yml");

      assertKeys(
         config,
         "language.file",
         "language.per-player",
         "language.locale",
         "language.currency-format",
         "language.abbreviations.enabled",
         "language.abbreviations.formats",
         "economy.provider",
         "economy.currency-formats.vault.singular",
         "storage.type",
         "storage.table-prefix",
         "storage.display-cache",
         "storage.pool.maximum-lifetime-millis",
         "storage.pool.idle-timeout-millis",
         "storage.pool.maximum-pool-size",
         "storage.pool.minimum-idle",
         "storage.mysql.host",
         "storage.mysql.port",
         "storage.mysql.database",
         "storage.mysql.username",
         "storage.mysql.password",
         "storage.postgresql.host",
         "storage.postgresql.port",
         "storage.postgresql.database",
         "storage.postgresql.username",
         "storage.postgresql.password",
         "storage.cleanup.player-data-after",
         "storage.cleanup.transaction-data-after",
         "scheduler.timezone",
         "scheduler.job-pool.max-size",
         "scheduler.job-pool.execution-delay-ticks",
         "performance.use-nms",
         "performance.use-paper-meta",
         "debug.enabled",
         "debug.verbose",
         "items.allow-renamed",
         "items.allow-lore",
         "items.match-meta",
         "items.allow-unsafe-enchants",
         "items.allow-illegal-stacks",
         "items.show-bought-lore",
         "items.show-stock-lore",
         "items.show-permission-lore",
         "items.show-permission-group-name",
         "items.prioritize-item-lore",
         "items.enchanted-variants",
         "items.damaged.enabled",
         "items.damaged.price-multiplier",
         "items.ignored-nbt-tags",
         "items.max-shop-pages",
         "selling.sort-by",
         "selling.prioritize-rotating",
         "selling.shift-right-click-all",
         "selling.shulker-boxes",
         "transactions.log-file",
         "transactions.log-database",
         "transactions.log-console",
         "transactions.show-title",
         "transactions.use-item-name",
         "transactions.drop-remaining-items",
         "transactions.banned-gamemodes",
         "players.use-vault-prefix-suffix",
         "placeholders.transaction-cache-seconds",
         "placeholders.transaction-default",
         "placeholders.dynamic-price-cache-seconds",
         "commands.override-essentials-sell",
         "commands.shop.enabled",
         "commands.shop.aliases",
         "commands.shop.disabled-worlds",
         "commands.sellall.enabled",
         "commands.sellall.aliases",
         "commands.sellgui.enabled",
         "commands.sellgui.aliases",
         "commands.editshop.enabled",
         "commands.editshop.disabled-worlds",
         "commands.shopgive.enabled",
         "commands.sreload.enabled"
      );
      assertMissing(
         config,
         "storage-type",
         "mysql",
         "postgresql",
         "economy-provider",
         "language-file",
         "per-player-languages",
         "locale",
         "currency-format",
         "abbreviations",
         "use-nms",
         "use-paper-meta",
         "dynamic-pricing",
         "shop-stands",
         "seasonal-lore",
         "season-price-modifiers",
         "discounts",
         "sell-multipliers",
         "spawner-provider",
         "spawner-break-tools",
         "transaction-log",
         "advanced-transaction-log",
         "sort-items-by",
         "database-cleanup",
         "job-pools",
         "discordsrv-transactions",
         "currency-formats",
         "enable-levelevent",
         "enable-joinmessage",
         "enable-disabled-worlds",
         "sold-items-ignored-NBTtags",
         "cloud-features",
         "metrics"
      );
   }

   @Test
   void commandsAreAvailableInEveryWorldByDefault() {
      YamlConfiguration config = load("config.yml");

      for (String commandName : new String[] {"shop", "sellall", "sellgui", "editshop", "shopgive", "sreload"}) {
         String path = "commands." + commandName + ".disabled-worlds";
         assertTrue(config.isList(path), path + " must stay a list, an omitted key would enable every bogus world name");
         assertTrue(config.getStringList(path).isEmpty(), path + " must ship empty: a non-empty list disables the command in those worlds");
      }
   }

   @Test
   void modulesHoldsFeatureSwitches() {
      YamlConfiguration modules = load("modules.yml");

      assertKeys(
         modules,
         "dynamic-pricing.enabled",
         "dynamic-pricing.sell-price-range-percent",
         "dynamic-pricing.buy-price-range-percent",
         "dynamic-pricing.max-stock",
         "dynamic-pricing.min-stock",
         "dynamic-pricing.save-interval",
         "dynamic-pricing.price-restoration.enabled",
         "dynamic-pricing.price-restoration.interval",
         "dynamic-pricing.price-restoration.percent-per-interval",
         "dynamic-pricing.price-restoration.log",
         "seasonal-pricing.enabled",
         "seasonal-pricing.modifiers.Spring.Dyes.all",
         "seasonal-pricing.lore-icons.enabled",
         "seasonal-pricing.lore-icons.Spring.icon",
         "discounts.enabled",
         "discounts.by-section.Blocks.vip",
         "discounts.by-section.all.coal",
         "sell-multipliers.enabled",
         "sell-multipliers.by-section.all.vip",
         "sell-multipliers.by-section.Spawners.gold",
         "shop-stands.enabled",
         "shop-stands.holograms",
         "spawners.provider",
         "spawners.allow-break",
         "spawners.allow-place",
         "spawners.allow-type-change",
         "spawners.drop-experience",
         "spawners.only-plugin-spawners",
         "spawners.break-tools",
         "events.join-message",
         "events.level-rewards.enabled",
         "events.level-rewards.rewards.20"
      );
      assertMissing(
         modules,
         "enable-discounts",
         "enable-sell-multipliers",
         "enable-seasonal-pricing",
         "enable-spawnerbreak",
         "spawner-provider",
         "spawner-break-tools",
         "seasonal-lore",
         "season-price-modifiers",
         "leveleventmoney5/10/15",
         "leveleventmoney20/25/30"
      );
   }

   @Test
   void integrationsHoldsThirdPartyHooks() {
      YamlConfiguration integrations = load("integrations.yml");

      assertKeys(
         integrations,
         "discord-srv.enabled",
         "discord-srv.transactions.channel",
         "discord-srv.transactions.embed.author.image-url",
         "discord-srv.transactions.embed.footer.image-url",
         "update-checker.enabled",
         "update-checker.endpoint",
         "update-checker.download-token",
         "bstats-id",
         "marketplace.enabled",
         "marketplace.endpoint",
         "marketplace.user-id",
         "marketplace.nonce"
      );
      assertMissing(integrations, "cloud-features", "metrics", "enable-discordsrv-hook", "discordsrv-transactions");
   }

   @Test
   void guiHoldsPresentationSections() {
      YamlConfiguration gui = load("gui.yml");

      assertKeys(
         gui,
         "general.click-cooldown-millis",
         "general.escape-back",
         "click-mappings.BUY",
         "menus.main.rows",
         "menus.main.fill-item.enabled",
         "menus.sellgui.rows",
         "menus.search.enabled",
         "menus.search.rows",
         "menus.search.default-mode",
         "menus.search.include-hidden-shops",
         "menus.search.excluded-shops",
         "navigation-bars.main.enabled",
         "navigation-bars.shops.enabled",
         "navigation-bars.transactions.enabled",
         "navigation-bars.shopstand-transactions.enabled",
         "navigation-bars.sellgui.enabled",
         "navigation-bars.search.enabled",
         "back-button.direct-command",
         "back-button.console-command",
         "back-button.search",
         "lore.order",
         "lore.layout.item-requirements.level-requirement-not-met",
         "transaction-screens.visual-limits.action",
         "transaction-screens.visual-limits.initial-amount",
         "transaction-screens.buy.rows",
         "transaction-screens.sell.rows",
         "transaction-screens.buy-stacks.rows",
         "transaction-screens.shopstand-buy.rows",
         "transaction-screens.shopstand-sell.rows",
         "sounds.volume",
         "sounds.pitch",
         "sounds.purchase-item",
         "bedrock.forms.enabled",
         "bedrock.forms.grid",
         "bedrock.forms.touch-only",
         "bedrock.forms.double-click-touch",
         "bedrock.forms.item-ids.cache-hours",
         "bedrock.forms.item-ids.palette-version",
         "bedrock.forms.item-ids.force-update",
         "bedrock.resize-menus",
         "bedrock.pre-register-skulls",
         "bedrock.player-profile.enabled",
         "bedrock.player-profile.item"
      );
      assertMissing(
         gui,
         "display-lore-layout",
         "lore-arrangement",
         "main-menu-nav-bar",
         "shops-nav-bar",
         "shop-search-nav-bar",
         "transaction-screens-nav-bar",
         "shopstands-transaction-screens-nav-bar",
         "sellgui-nav-bar",
         "sound-effects",
         "bedrock-forms",
         "custom-bedrock-player-profile",
         "main-menu",
         "shop-search",
         "sellgui-screen",
         "shop-search-screen",
         "buy-screen",
         "sell-screen",
         "buy-stacks-screen",
         "shopstand-buy-screen",
         "shopstand-sell-screen",
         "escape-back",
         "click-cooldown",
         "visual-transaction-limits",
         "disable-back",
         "resize-gui-for-bedrock",
         "pre-register-skulls"
      );
   }

   private static YamlConfiguration load(String fileName) {
      File file = new File(RESOURCE_DIR, fileName);
      assertTrue(file.isFile(), "expected packaged default " + file.getAbsolutePath());
      return YamlConfiguration.loadConfiguration(file);
   }

   private static void assertKeys(YamlConfiguration config, String... paths) {
      for (String path : paths) {
         assertTrue(config.contains(path), config.getName() + " is missing '" + path + "'");
      }
   }

   private static void assertMissing(YamlConfiguration config, String... paths) {
      for (String path : paths) {
         assertFalse(config.contains(path), config.getName() + " still contains the removed key '" + path + "'");
      }
   }
}
