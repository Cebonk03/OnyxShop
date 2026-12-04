package com.onyxshop.methodes;

import java.nio.file.Paths;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.Database;
import com.onyxshop.database.types.MySQL;
import com.onyxshop.database.types.PostgreSQL;
import com.onyxshop.database.types.SQLite;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.providers.DisplayCacheProvider;
import com.onyxshop.providers.DynamicPricingProvider;
import com.onyxshop.providers.LimitedSellProvider;
import com.onyxshop.providers.LimitedStockProvider;
import com.onyxshop.util.ConfigUtil;
import org.bukkit.entity.Player;

/**
 * Owns the optional storage and feature providers (database plus limited-stock, limited-sell,
 * dynamic-pricing and display-cache providers) and reconfigures them on {@code /sreload}.
 * Mutable provider fields are swapped on the server thread; async providers manage their own
 * worker threads.
 */
public class ProviderManager {
   private final OnyxShop plugin;
   private Database db;
   private LimitedStockProvider limitedStockProvider;
   private LimitedSellProvider limitedSellProvider;
   private DynamicPricingProvider dynamicPricingProvider;
   private DisplayCacheProvider displayCacheProvider;

   public ProviderManager(OnyxShop plugin) {
      this.plugin = plugin;
   }

   public Database getDatabase() {
      return this.db;
   }

   public LimitedStockProvider getLimitedStockProvider() {
      return this.limitedStockProvider;
   }

   public LimitedSellProvider getLimitedSellProvider() {
      return this.limitedSellProvider;
   }

   public DynamicPricingProvider getDynamicPricingProvider() {
      return this.dynamicPricingProvider;
   }

   public DisplayCacheProvider getDisplayCacheProvider() {
      return this.displayCacheProvider;
   }

   public void reloadProviders() {
      boolean limitedStockEnabled = this.usesLimitedStock();
      boolean limitedSellEnabled = this.usesLimitedSell();
      boolean enabled = ConfigManager.getConfig().getBoolean("dynamic-pricing.enabled");
      if (this.db == null) {
         if (this.setupDatabase()) {
            SendMessage.infoMessage(Lang.DATABASE_CONNECTED.get().replace("%database-type%", this.db.getClass().getSimpleName()));
            if (limitedStockEnabled) {
               this.limitedStockProvider = new LimitedStockProvider(this.plugin, this.db);
            }

            if (limitedSellEnabled) {
               this.limitedSellProvider = new LimitedSellProvider(this.plugin, this.db);
            }

            if (enabled) {
               this.dynamicPricingProvider = new DynamicPricingProvider(this.plugin, this.db);
            }
         } else {
            if (limitedStockEnabled) {
               SendMessage.warnMessage(Lang.COULD_NOT_ENABLE_LIMITEDSTOCK.get());
            }

            if (limitedSellEnabled) {
               SendMessage.warnMessage(Lang.COULD_NOT_ENABLE_LIMITEDSELLSTOCK.get());
            }

            if (enabled) {
               SendMessage.warnMessage(Lang.COULD_NOT_ENABLE_DYNAMICPRICING.get());
            }
         }
      } else {
         if (limitedStockEnabled) {
            if (this.limitedStockProvider == null) {
               this.limitedStockProvider = new LimitedStockProvider(this.plugin, this.db);
            } else {
               this.limitedStockProvider.reload();
            }
         } else if (this.limitedStockProvider != null) {
            this.limitedStockProvider.stop();
            this.limitedStockProvider = null;
         }

         if (limitedSellEnabled) {
            if (this.limitedSellProvider == null) {
               this.limitedSellProvider = new LimitedSellProvider(this.plugin, this.db);
            } else {
               this.limitedSellProvider.reload();
            }
         } else if (this.limitedSellProvider != null) {
            this.limitedSellProvider.stop();
            this.limitedSellProvider = null;
         }

         if (enabled) {
            if (this.dynamicPricingProvider == null) {
               this.dynamicPricingProvider = new DynamicPricingProvider(this.plugin, this.db);
            } else {
               this.dynamicPricingProvider.reload();
            }
         } else {
            if (this.dynamicPricingProvider != null) {
               this.dynamicPricingProvider.stop();
               this.dynamicPricingProvider = null;
            }

            this.plugin.dynamicPricing = false;
         }
      }

      if (this.db instanceof MySQL || this.db instanceof PostgreSQL) {
         String displayCacheSetting = ConfigManager.getConfig().getString((this.db instanceof PostgreSQL ? "postgresql" : "mysql") + ".display-cache", "AUTO");
         if (displayCacheSetting.equals("-1") || displayCacheSetting.equals("DISABLED")) {
            this.plugin.displayCache = false;
            if (this.displayCacheProvider != null) {
               this.displayCacheProvider.stop();
               this.displayCacheProvider = null;
            }
         } else if (this.displayCacheProvider == null) {
            this.displayCacheProvider = new DisplayCacheProvider(this.plugin);
         } else {
            this.displayCacheProvider.reload();
         }
      }
   }

   public void stopProviders() {
      if (this.limitedStockProvider != null) {
         this.limitedStockProvider.stop();
      }

      if (this.limitedSellProvider != null) {
         this.limitedSellProvider.stop();
      }

      if (this.dynamicPricingProvider != null) {
         this.dynamicPricingProvider.stop();
      }

      if (this.displayCacheProvider != null) {
         this.displayCacheProvider.stop();
      }

      if (this.db != null) {
         this.db.closeConnection();
         this.db = null;
      }
   }

   /**
    * Resets stored dynamic prices and rebuilds the provider.
    *
    * @param sender console or player to send progress/errors to
    */
   public void resetDynamicPricing(Object sender) {
      if (this.db instanceof SQLite) {
         ConfigUtil.createBackup(Paths.get(OnyxShop.getInstance().getDataFolder() + "/database.db"));
      }

      SendMessage.sendMessage(sender, Lang.RESETTING_DYNAMICPRICING.get());
      if (this.db.resetDynamicPricing()) {
         if (this.dynamicPricingProvider != null) {
            this.dynamicPricingProvider.stop();
         }

         this.dynamicPricingProvider = new DynamicPricingProvider(this.plugin, this.db);
         SendMessage.sendMessage(sender, Lang.DYNAMICPRICING_RESET.get());
      } else if (sender instanceof Player) {
         SendMessage.errorMessage(sender, "A error occurred while trying to reset the DynamicPricing from the database, see console for error logs");
      }
   }

   private boolean setupDatabase() {
      String storageType = ConfigManager.getConfig().getString("storage-type", "");
      Object database;
      switch (storageType) {
         case "MySQL":
            database = new MySQL();
            break;
         case "PostgreSQL":
            database = new PostgreSQL();
            break;
         case "SQLite":
            database = new SQLite();
            break;
         default:
            SendMessage.warnMessage(Lang.INVALID_STORAGE_TYPE.get().replace("%type%", storageType));
            database = new SQLite();
      }

      this.db = (Database)database;
      return ((Database)database).connect();
   }

   private boolean usesLimitedStock() {
      for (String itemId : ConfigManager.getShops()) {
         for (String itemLoc : this.plugin.getConfigManager().getItemsRaw(itemId)) {
            String itemPath = (this.plugin.getShopType(itemId) == ShopType.CATEGORY ? "pages." : "") + itemLoc;
            if (ConfigManager.getShop(itemId).contains(itemPath + ".stock-limit-player") || ConfigManager.getShop(itemId).contains(itemPath + ".stock-limit-global")) {
               return true;
            }
         }
      }

      return false;
   }

   private boolean usesLimitedSell() {
      for (String shopSection : ConfigManager.getShops()) {
         for (String itemLoc : this.plugin.getConfigManager().getItemsRaw(shopSection)) {
            String itemPath = (this.plugin.getShopType(shopSection) == ShopType.CATEGORY ? "pages." : "") + itemLoc;
            if (ConfigManager.getShop(shopSection).contains(itemPath + ".sell-limit-player") || ConfigManager.getShop(shopSection).contains(itemPath + ".sell-limit-global")) {
               return true;
            }
         }
      }

      return false;
   }
}
