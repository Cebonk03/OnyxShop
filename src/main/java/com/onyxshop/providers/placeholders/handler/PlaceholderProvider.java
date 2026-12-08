package com.onyxshop.providers.placeholders.handler;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.TransactionLog;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.DisplayItem;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.objects.shops.types.RotatingShop;
import com.onyxshop.providers.placeholders.PAPIExpansion;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.PermissionsCache;
import com.onyxshop.util.Transaction;
import org.bukkit.entity.Player;

/**
 * Builds placeholder values for shop prices, discounts, multipliers, rotation, and
 * transaction statistics.
 *
 * Statistics are served from lazily populated caches; the item and per-player item
 * caches use {@link ConcurrentHashMap} while the ranking cache holds plain lists that
 * are only read after their guard flag is set.
 */
public class PlaceholderProvider {
   private final OnyxShop plugin;
   private final PAPIExpansion expansion;
   private final Cache<String, String> DYNAMIC_BUY_PRICES_CACHE;
   private final Cache<String, String> DYNAMIC_SELL_PRICES_CACHE;
   private final String defaultMessage;
   private PlaceholderProvider.PlaceholderPlayerItemCache playerItemCache;
   private PlaceholderProvider.PlaceholderItemCache itemCache;
   private PlaceholderProvider.PlaceholderCache cache;
   private boolean placeholderCache = false;

   public PlaceholderProvider(OnyxShop plugin) {
      this.plugin = plugin;
      this.defaultMessage = this.format(Lang.TRANSACTION_PLACEHOLDER_DEFAULT.get().getLegacy());
      int cacheSeconds = ConfigManager.getConfig().getInt("placeholders.dynamic-price-cache-seconds", 20);
      this.DYNAMIC_BUY_PRICES_CACHE = CacheBuilder.newBuilder().expireAfterWrite(cacheSeconds, TimeUnit.SECONDS).build();
      this.DYNAMIC_SELL_PRICES_CACHE = CacheBuilder.newBuilder().expireAfterWrite(cacheSeconds, TimeUnit.SECONDS).build();
      this.expansion = new PAPIExpansion(this);
      this.expansion.register();
   }

   /** Returns the formatted buy price for {@code section.item}, or an error message. */
   public String getItemBuyPrice(String[] itemIds) {
      ShopSection section = this.plugin.getSection(itemIds[0]);
      if (section == null) {
         return "§cNo shop found for '" + itemIds[0] + "'";
      } else {
         ShopItem shopItem = section.getShopItem(itemIds[0] + "." + itemIds[1]);
         if (shopItem == null) {
            return "§cNo item found in shop '" + itemIds[0] + "' at index '" + itemIds[1] + "'";
         } else if (shopItem.hasItemError()) {
            return "§cCannot get price of invalid item";
         } else if (!shopItem.isBuyAble()) {
            return Lang.CANNOT_PURCHASE_ITEM.get().getLegacy();
         } else if (!shopItem.isDynamicPricing()) {
            return shopItem.isABuyPricing()
               ? shopItem.getABuyPrice().formatBuyPrices(null, null, 1)
               : OnyxShop.getInstance().formatPrice(shopItem.getEcoType(), shopItem.getBuyPrice());
         } else {
            String cachedPrice = (String)this.DYNAMIC_BUY_PRICES_CACHE.getIfPresent(itemIds[0] + "." + itemIds[1]);
            if (cachedPrice != null) {
               return cachedPrice;
            } else {
               cachedPrice = shopItem.isABuyPricing()
                  ? shopItem.getABuyPrice().formatBuyPrices(null, null, 1)
                  : OnyxShop.getInstance().formatPrice(shopItem.getEcoType(), shopItem.getBuyPrice(1));
               this.DYNAMIC_BUY_PRICES_CACHE.put(itemIds[0] + "." + itemIds[1], cachedPrice);
               return cachedPrice;
            }
         }
      }
   }

   /** Returns the formatted sell price for {@code section.item}, or an error message. */
   public String getItemSellPrice(String[] itemIds) {
      ShopSection section = this.plugin.getSection(itemIds[0]);
      if (section == null) {
         return "§cNo shop found for '" + itemIds[0] + "'";
      } else {
         ShopItem shopItem = section.getShopItem(itemIds[0] + "." + itemIds[1]);
         if (shopItem == null) {
            return "§cNo item found in shop '" + itemIds[0] + "' at index '" + itemIds[1] + "'";
         } else if (shopItem.hasItemError()) {
            return "§cCannot get price of invalid item";
         } else if (!shopItem.isSellAble()) {
            return Lang.CANNOT_SELL_ITEM.get().getLegacy();
         } else if (!shopItem.isDynamicPricing()) {
            return shopItem.isASellPricing()
               ? shopItem.getASellPrice().formatSellPrices(null, null, 1)
               : OnyxShop.getInstance().formatPrice(shopItem.getEcoType(), shopItem.getSellPrice());
         } else {
            String cachedPrice = (String)this.DYNAMIC_SELL_PRICES_CACHE.getIfPresent(itemIds[0] + "." + itemIds[1]);
            if (cachedPrice != null) {
               return cachedPrice;
            } else {
               cachedPrice = shopItem.isASellPricing()
                  ? shopItem.getASellPrice().formatSellPrices(null, null, 1)
                  : OnyxShop.getInstance().formatPrice(shopItem.getEcoType(), shopItem.getSellPrice(1));
               this.DYNAMIC_SELL_PRICES_CACHE.put(itemIds[0] + "." + itemIds[1], cachedPrice);
               return cachedPrice;
            }
         }
      }
   }

   /**
    * Returns total transactions for {@code section.item} or a whole section, or a
    * loading/error message while the cache is unavailable.
    */
   public String getTotalTransactions(Transaction.Mode mode, TransactionLog.TimeFrame timeFrame, String shopReference) {
      String sectionId = null;
      String itemIndex = null;
      if (!shopReference.isEmpty()) {
         if (!shopReference.contains(".")) {
            if (this.plugin.getSection(shopReference) == null) {
               return "§cNo shop found for '" + shopReference + "'";
            }

            sectionId = shopReference;
         } else {
            String[] pathParts = shopReference.split("\\.", 2);
            ShopSection section = this.plugin.getSection(pathParts[0]);
            if (section == null) {
               return "§cNo shop found for '" + pathParts[0] + "'";
            }

            ShopItem shopItem = section.getShopItem(pathParts[0] + "." + pathParts[1]);
            if (shopItem == null) {
               return "§cNo item found in shop '" + pathParts[0] + "' at index '" + pathParts[1] + "'";
            }

            sectionId = pathParts[0];
            itemIndex = pathParts[1];
         }
      }

      PlaceholderProvider.PlaceholderItemCache placeholderItemCache = this.getPlaceholderItemCache();
      return placeholderItemCache == null ? "§cLoading cache..." : String.valueOf(placeholderItemCache.getTotalTransactions(mode, timeFrame, sectionId, itemIndex));
   }

   /**
    * Returns a player's total transactions for {@code section.item}, or a
    * loading/error message while the per-player cache is unavailable.
    */
   public String getTotalTransactions(Transaction.Mode mode, TransactionLog.TimeFrame timeFrame, String shopReference, UUID uniqueId) {
      String sectionId = null;
      String itemIndex = null;
      if (!shopReference.isEmpty()) {
         if (!shopReference.contains(".")) {
            if (this.plugin.getSection(shopReference) == null) {
               return "§cNo shop found for '" + shopReference + "'";
            }

            sectionId = shopReference;
         } else {
            String[] pathParts = shopReference.split("\\.", 2);
            ShopSection section = this.plugin.getSection(pathParts[0]);
            if (section == null) {
               return "§cNo shop found for '" + pathParts[0] + "'";
            }

            ShopItem shopItem = section.getShopItem(pathParts[0] + "." + pathParts[1]);
            if (shopItem == null) {
               return "§cNo item found in shop '" + pathParts[0] + "' at index '" + pathParts[1] + "'";
            }

            sectionId = pathParts[0];
            itemIndex = pathParts[1];
         }
      }

      PlaceholderProvider.PlaceholderPlayerItemCache placeholderPlayerItemCache = this.getPlaceholderPlayerItemCache();
      return placeholderPlayerItemCache == null ? "§cLoading cache..." : String.valueOf(placeholderPlayerItemCache.getTotalTransactions(mode, timeFrame, uniqueId, sectionId, itemIndex));
   }

   /**
    * Returns the highest discount the player qualifies for in the section, formatted
    * as a string ({@code 0} when the section has no discounts).
    */
   public String getDiscount(Player player, String sectionId) {
      if (this.plugin.getSection(sectionId) == null) {
         return "§cNo shop found for '" + sectionId + "'";
      } else if (!this.plugin.hasDiscount(sectionId)) {
         return "0";
      } else {
         double amount = 0.0;

         for (String key : this.plugin.getDiscounts(sectionId).keySet()) {
            if (PermissionsCache.hasPermission(player, "OnyxShop.discounts." + key)) {
               double candidateDiscount = this.plugin.getDiscounts(sectionId).get(key);
               if (amount == 0.0 || amount < candidateDiscount) {
                  amount = candidateDiscount;
               }
            }
         }

         return String.valueOf(amount);
      }
   }

   /**
    * Returns the highest sell multiplier the player qualifies for in the section,
    * formatted as a string ({@code 0} when the section has no multipliers).
    */
   public String getMultiplier(Player player, String sectionId) {
      if (this.plugin.getSection(sectionId) == null) {
         return "§cNo shop found for '" + sectionId + "'";
      } else if (!this.plugin.hasMultiplier(sectionId)) {
         return "0";
      } else {
         double amount = 0.0;

         for (String key : this.plugin.getMultipliers(sectionId).keySet()) {
            if (PermissionsCache.hasPermission(player, "OnyxShop.sell-multipliers." + key)) {
               double candidateMultiplier = this.plugin.getMultipliers(sectionId).get(key);
               if (amount == 0.0 || amount < candidateMultiplier) {
                  amount = candidateMultiplier;
               }
            }
         }

         return String.valueOf(amount);
      }
   }

   /** Returns the next rotation timestamp of a rotating shop, or an error message. */
   public String getShopRotation(String shopId) {
      ShopSection section = this.plugin.getSection(shopId);
      return section != null && section.getType() == ShopType.ROTATING ? ((RotatingShop)section).getNextRotation() : "§cNo rotating shop found for '" + shopId + "'";
   }

   private String format(String message) {
      if (message.contains("%translations-")) {
         try {
            Lang lang = Lang.valueOf(message.split("%translations-")[1].split("%")[0].toUpperCase(Locale.ENGLISH).replace("-", "_"));
            message = message.replace("%translations-" + lang.getKey() + "%", lang.get().getLegacy());
         } catch (IllegalArgumentException exception) {
         }
      }

      return ChatUtil.formatColors(message);
   }

   private void enablePlaceholderStore() {
      int intervalTicks = ConfigManager.getConfig().getInt("placeholders.transaction-cache-seconds") * 20;
      if (intervalTicks < 200) {
         intervalTicks = 200;
      }

      this.plugin.runTaskAsyncTimer(() -> {
         if (this.cache == null || this.itemCache == null || this.playerItemCache == null) {
            this.plugin.getTransactionLog().loadCache();
         }

         if (this.cache == null) {
            this.cache = new PlaceholderProvider.PlaceholderCache();
         } else {
            this.getPlaceholderCache().reloadActivePlaceholders();
         }

         if (this.itemCache == null) {
            this.itemCache = new PlaceholderProvider.PlaceholderItemCache();
         } else {
            this.getPlaceholderItemCache().reloadActive();
         }

         if (this.playerItemCache == null) {
            this.playerItemCache = new PlaceholderProvider.PlaceholderPlayerItemCache();
         } else {
            this.getPlaceholderPlayerItemCache().reloadActive();
         }
      }, 0L, intervalTicks);
      this.placeholderCache = true;
   }

   public PlaceholderProvider.PlaceholderCache getPlaceholderCache() {
      if (!this.placeholderCache && this.plugin.placeholders) {
         SendMessage.infoMessage("Received placeholder request, loading transactions...");
         this.enablePlaceholderStore();
         return null;
      } else {
         return this.cache;
      }
   }

   public PlaceholderProvider.PlaceholderItemCache getPlaceholderItemCache() {
      if (!this.placeholderCache && this.plugin.placeholders) {
         SendMessage.infoMessage("Received placeholder request, loading transactions...");
         this.enablePlaceholderStore();
         return null;
      } else {
         return this.itemCache;
      }
   }

   public PlaceholderProvider.PlaceholderPlayerItemCache getPlaceholderPlayerItemCache() {
      if (!this.placeholderCache) {
         SendMessage.infoMessage("Received placeholder request, loading transactions...");
         this.enablePlaceholderStore();
         return null;
      } else {
         return this.playerItemCache;
      }
   }

   private String getTopPlayer(TransactionLog.TimeFrame timeFrame, Transaction.Mode mode) {
      HashMap<UUID, Integer> totalsByPlayer = new HashMap<>();

      for (TransactionLog.SimpleTransaction simpleTransaction : this.plugin.getTransactionLog().getTransactions(timeFrame, mode)) {
         UUID playerId = simpleTransaction.uuid;
         int amount = simpleTransaction.amount;
         totalsByPlayer.put(playerId, totalsByPlayer.getOrDefault(playerId, 0) + amount);
      }

      if (totalsByPlayer.isEmpty()) {
         return this.defaultMessage;
      } else {
         UUID topPlayerId = null;
         int bestAmount = 0;

         for (Entry playerEntry : totalsByPlayer.entrySet()) {
            UUID playerId = (UUID)playerEntry.getKey();
            int transactionCount = (Integer)playerEntry.getValue();
            if (transactionCount > bestAmount) {
               bestAmount = transactionCount;
               topPlayerId = playerId;
            }
         }

         return this.getPlayerName(topPlayerId);
      }
   }

   private String getTopItem(TransactionLog.TimeFrame timeFrame, Transaction.Mode mode) {
      HashMap<String, Integer> totalsByItem = new HashMap<>();

      for (TransactionLog.SimpleTransaction simpleTransaction : this.plugin.getTransactionLog().getTransactions(timeFrame, mode)) {
         String itemId = simpleTransaction.itemPath;
         int amount = simpleTransaction.amount;
         totalsByItem.put(itemId, totalsByItem.getOrDefault(itemId, 0) + amount);
      }

      if (totalsByItem.isEmpty()) {
         return this.defaultMessage;
      } else {
         String topItemPath = null;
         int bestAmount = 0;

         for (Entry itemEntry : totalsByItem.entrySet()) {
            String itemPath = (String)itemEntry.getKey();
            int transactionCount = (Integer)itemEntry.getValue();
            if (transactionCount > bestAmount) {
               bestAmount = transactionCount;
               topItemPath = itemPath;
            }
         }

         return this.getItemName(topItemPath);
      }
   }

   private String getPlayerName(UUID playerId) {
      return this.plugin.getServer().getOfflinePlayer(playerId).getName();
   }

   private String getItemName(String itemId) {
      ShopSection section = this.plugin.getSections().get(itemId.split("\\.")[0]);
      if (section == null) {
         return "Unknown";
      } else {
         DisplayItem displayItem = section.getDisplayItem(itemId);
         return displayItem != null ? displayItem.getDisplayname() : "Unknown";
      }
   }

   /** Tracks which expensive placeholder caches have been populated. */
   private final class ActivePlaceholders {
      boolean top_player_bought_items_current_month = false;
      boolean top_player_bought_items_current_week = false;
      boolean top_player_bought_items_current_day = false;
      boolean top_player_sold_items_current_month = false;
      boolean top_player_sold_items_current_week = false;
      boolean top_player_sold_items_current_day = false;
      boolean top_bought_items_current_month = false;
      boolean top_bought_items_current_week = false;
      boolean top_bought_items_current_day = false;
      boolean top_sold_items_current_month = false;
      boolean top_sold_items_current_week = false;
      boolean top_sold_items_current_day = false;

      private ActivePlaceholders() {
      }
   }

   /** Cache key for a section/item statistics query. */
   private static final class Item {
      final Transaction.Mode mode;
      final TransactionLog.TimeFrame timeFrame;
      final String section;
      final String index;

      public Item(Transaction.Mode mode, TransactionLog.TimeFrame timeFrame, String sectionId, String itemIndex) {
         this.mode = mode;
         this.timeFrame = timeFrame;
         this.section = sectionId;
         this.index = itemIndex;
      }

      @Override
      public boolean equals(Object other) {
         if (this == other) {
            return true;
         } else if (!(other instanceof PlaceholderProvider.Item)) {
            return false;
         } else {
            PlaceholderProvider.Item item = (PlaceholderProvider.Item)other;
            return this.mode == item.mode && this.timeFrame == item.timeFrame && this.section == null
               ? item.section == null
               : this.section.equals(item.section) && Objects.equals(this.index, item.index);
         }
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.mode, this.timeFrame, this.section, this.index);
      }
   }

   /** Caches top-player and top-item statistics per timeframe and mode. */
   public final class PlaceholderCache {
      private final PlaceholderProvider.ActivePlaceholders activePlaceholders = PlaceholderProvider.this.new ActivePlaceholders();
      private ArrayList<TransactionLog.TopPlayer> top_player_bought_items_current_month;
      private ArrayList<TransactionLog.TopPlayer> top_player_bought_items_current_week;
      private ArrayList<TransactionLog.TopPlayer> top_player_bought_items_current_day;
      private ArrayList<TransactionLog.TopPlayer> top_player_sold_items_current_month;
      private ArrayList<TransactionLog.TopPlayer> top_player_sold_items_current_week;
      private ArrayList<TransactionLog.TopPlayer> top_player_sold_items_current_day;
      private ArrayList<TransactionLog.TopItem> top_bought_items_current_month;
      private ArrayList<TransactionLog.TopItem> top_bought_items_current_week;
      private ArrayList<TransactionLog.TopItem> top_bought_items_current_day;
      private ArrayList<TransactionLog.TopItem> top_sold_items_current_month;
      private ArrayList<TransactionLog.TopItem> top_sold_items_current_week;
      private ArrayList<TransactionLog.TopItem> top_sold_items_current_day;

      public PlaceholderCache() {
         this.reloadActivePlaceholders();
      }

      public void reloadActivePlaceholders() {
         if (this.activePlaceholders.top_player_bought_items_current_month) {
            this.loadTopPlayerBoughtItemsCurrentMonth();
         }

         if (this.activePlaceholders.top_player_bought_items_current_week) {
            this.loadTopPlayerBoughtItemsCurrentWeek();
         }

         if (this.activePlaceholders.top_player_bought_items_current_day) {
            this.loadTopPlayerBoughtItemsCurrentDay();
         }

         if (this.activePlaceholders.top_player_sold_items_current_month) {
            this.loadTopPlayerSoldItemsCurrentMonth();
         }

         if (this.activePlaceholders.top_player_sold_items_current_week) {
            this.loadTopPlayerSoldItemsCurrentWeek();
         }

         if (this.activePlaceholders.top_player_sold_items_current_day) {
            this.loadTopPlayerSoldItemsCurrentDay();
         }

         if (this.activePlaceholders.top_bought_items_current_month) {
            this.loadTopBoughtItemsCurrentMonth();
         }

         if (this.activePlaceholders.top_bought_items_current_week) {
            this.loadTopBoughtItemsCurrentWeek();
         }

         if (this.activePlaceholders.top_bought_items_current_day) {
            this.loadTopBoughtItemsCurrentDay();
         }

         if (this.activePlaceholders.top_sold_items_current_month) {
            this.loadTopSoldItemsCurrentMonth();
         }

         if (this.activePlaceholders.top_sold_items_current_week) {
            this.loadTopSoldItemsCurrentWeek();
         }

         if (this.activePlaceholders.top_sold_items_current_day) {
            this.loadTopSoldItemsCurrentDay();
         }
      }

      public ArrayList<TransactionLog.TopPlayer> getTopPlayerBoughtItemsCurrentMonth() {
         if (!this.activePlaceholders.top_player_bought_items_current_month) {
            this.loadTopPlayerBoughtItemsCurrentMonth();
            this.activePlaceholders.top_player_bought_items_current_month = true;
         }

         return this.top_player_bought_items_current_month;
      }

      private void loadTopPlayerBoughtItemsCurrentMonth() {
         this.top_player_bought_items_current_month = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreePlayers(TransactionLog.TimeFrame.MONTH, Transaction.Mode.BUY);
      }

      public ArrayList<TransactionLog.TopPlayer> getTopPlayerBoughtItemsCurrentWeek() {
         if (!this.activePlaceholders.top_player_bought_items_current_week) {
            this.loadTopPlayerBoughtItemsCurrentWeek();
            this.activePlaceholders.top_player_bought_items_current_week = true;
         }

         return this.top_player_bought_items_current_week;
      }

      private void loadTopPlayerBoughtItemsCurrentWeek() {
         this.top_player_bought_items_current_week = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreePlayers(TransactionLog.TimeFrame.WEEK, Transaction.Mode.BUY);
      }

      public ArrayList<TransactionLog.TopPlayer> getTopPlayerBoughtItemsCurrentDay() {
         if (!this.activePlaceholders.top_player_bought_items_current_day) {
            this.loadTopPlayerBoughtItemsCurrentDay();
            this.activePlaceholders.top_player_bought_items_current_day = true;
         }

         return this.top_player_bought_items_current_day;
      }

      private void loadTopPlayerBoughtItemsCurrentDay() {
         this.top_player_bought_items_current_day = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreePlayers(TransactionLog.TimeFrame.DAY, Transaction.Mode.BUY);
      }

      public ArrayList<TransactionLog.TopPlayer> getTopPlayerSoldItemsCurrentMonth() {
         if (!this.activePlaceholders.top_player_sold_items_current_month) {
            this.loadTopPlayerSoldItemsCurrentMonth();
            this.activePlaceholders.top_player_sold_items_current_month = true;
         }

         return this.top_player_sold_items_current_month;
      }

      private void loadTopPlayerSoldItemsCurrentMonth() {
         this.top_player_sold_items_current_month = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreePlayers(TransactionLog.TimeFrame.MONTH, Transaction.Mode.SELL);
      }

      public ArrayList<TransactionLog.TopPlayer> getTopPlayerSoldItemsCurrentWeek() {
         if (!this.activePlaceholders.top_player_sold_items_current_week) {
            this.loadTopPlayerSoldItemsCurrentWeek();
            this.activePlaceholders.top_player_sold_items_current_week = true;
         }

         return this.top_player_sold_items_current_week;
      }

      private void loadTopPlayerSoldItemsCurrentWeek() {
         this.top_player_sold_items_current_week = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreePlayers(TransactionLog.TimeFrame.WEEK, Transaction.Mode.SELL);
      }

      public ArrayList<TransactionLog.TopPlayer> getTopPlayerSoldItemsCurrentDay() {
         if (!this.activePlaceholders.top_player_sold_items_current_day) {
            this.loadTopPlayerSoldItemsCurrentDay();
            this.activePlaceholders.top_player_sold_items_current_day = true;
         }

         return this.top_player_sold_items_current_day;
      }

      private void loadTopPlayerSoldItemsCurrentDay() {
         this.top_player_sold_items_current_day = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreePlayers(TransactionLog.TimeFrame.DAY, Transaction.Mode.SELL);
      }

      public ArrayList<TransactionLog.TopItem> getTopBoughtItemsCurrentMonth() {
         if (!this.activePlaceholders.top_bought_items_current_month) {
            this.loadTopBoughtItemsCurrentMonth();
            this.activePlaceholders.top_bought_items_current_month = true;
         }

         return this.top_bought_items_current_month;
      }

      private void loadTopBoughtItemsCurrentMonth() {
         this.top_bought_items_current_month = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreeItems(TransactionLog.TimeFrame.MONTH, Transaction.Mode.BUY);
      }

      public ArrayList<TransactionLog.TopItem> getTopBoughtItemsCurrentWeek() {
         if (!this.activePlaceholders.top_bought_items_current_week) {
            this.loadTopBoughtItemsCurrentWeek();
            this.activePlaceholders.top_bought_items_current_week = true;
         }

         return this.top_bought_items_current_week;
      }

      private void loadTopBoughtItemsCurrentWeek() {
         this.top_bought_items_current_week = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreeItems(TransactionLog.TimeFrame.WEEK, Transaction.Mode.BUY);
      }

      public ArrayList<TransactionLog.TopItem> getTopBoughtItemsCurrentDay() {
         if (!this.activePlaceholders.top_bought_items_current_day) {
            this.loadTopBoughtItemsCurrentDay();
            this.activePlaceholders.top_bought_items_current_day = true;
         }

         return this.top_bought_items_current_day;
      }

      private void loadTopBoughtItemsCurrentDay() {
         this.top_bought_items_current_day = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreeItems(TransactionLog.TimeFrame.DAY, Transaction.Mode.BUY);
      }

      public ArrayList<TransactionLog.TopItem> getTopSoldItemsCurrentMonth() {
         if (!this.activePlaceholders.top_sold_items_current_month) {
            this.loadTopSoldItemsCurrentMonth();
            this.activePlaceholders.top_sold_items_current_month = true;
         }

         return this.top_sold_items_current_month;
      }

      private void loadTopSoldItemsCurrentMonth() {
         this.top_sold_items_current_month = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreeItems(TransactionLog.TimeFrame.MONTH, Transaction.Mode.SELL);
      }

      public ArrayList<TransactionLog.TopItem> getTopSoldItemsCurrentWeek() {
         if (!this.activePlaceholders.top_sold_items_current_week) {
            this.loadTopSoldItemsCurrentWeek();
            this.activePlaceholders.top_sold_items_current_week = true;
         }

         return this.top_sold_items_current_week;
      }

      private void loadTopSoldItemsCurrentWeek() {
         this.top_sold_items_current_week = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreeItems(TransactionLog.TimeFrame.WEEK, Transaction.Mode.SELL);
      }

      public ArrayList<TransactionLog.TopItem> getTopSoldItemsCurrentDay() {
         if (!this.activePlaceholders.top_sold_items_current_day) {
            this.loadTopSoldItemsCurrentDay();
            this.activePlaceholders.top_sold_items_current_day = true;
         }

         return this.top_sold_items_current_day;
      }

      private void loadTopSoldItemsCurrentDay() {
         this.top_sold_items_current_day = PlaceholderProvider.this.plugin
            .getTransactionLog()
            .getTopThreeItems(TransactionLog.TimeFrame.DAY, Transaction.Mode.SELL);
      }
   }

   /** Thread-safe cache of transaction totals keyed by section/item. */
   public final class PlaceholderItemCache {
      private final Map<PlaceholderProvider.Item, Integer> CACHE = new ConcurrentHashMap<>();

      public PlaceholderItemCache() {
      }

      private void reloadActive() {
         this.CACHE
            .replaceAll(
               (key, ignoredValue) -> PlaceholderProvider.this.plugin
                  .getTransactionLog()
                  .getItemTransactions(key.mode, key.timeFrame, key.section, key.index, null)
            );
      }

      public int getTotalTransactions(Transaction.Mode mode, TransactionLog.TimeFrame timeFrame, String sectionId, String itemIndex) {
         return this.CACHE
            .computeIfAbsent(
               new PlaceholderProvider.Item(mode, timeFrame, sectionId, itemIndex),
               key -> PlaceholderProvider.this.plugin.getTransactionLog().getItemTransactions(key.mode, key.timeFrame, key.section, key.index, null)
            );
      }
   }

   /** Thread-safe cache of transaction totals scoped to a player and section/item. */
   public final class PlaceholderPlayerItemCache {
      private final Map<PlaceholderProvider.PlayerItem, Integer> CACHE = new ConcurrentHashMap<>();

      public PlaceholderPlayerItemCache() {
      }

      private void reloadActive() {
         this.CACHE
            .replaceAll(
               (key, ignoredValue) -> PlaceholderProvider.this.plugin
                  .getTransactionLog()
                  .getItemTransactions(key.mode, key.timeFrame, key.section, key.index, key.playerUUID)
            );
      }

      public int getTotalTransactions(Transaction.Mode mode, TransactionLog.TimeFrame timeFrame, UUID uniqueId, String sectionId, String itemIndex) {
         return this.CACHE
            .computeIfAbsent(
               new PlaceholderProvider.PlayerItem(mode, timeFrame, uniqueId, sectionId, itemIndex),
               key -> PlaceholderProvider.this.plugin
                  .getTransactionLog()
                  .getItemTransactions(key.mode, key.timeFrame, key.section, key.index, key.playerUUID)
            );
      }
   }

   /** Cache key for a per-player section/item statistics query. */
   private static final class PlayerItem {
      final Transaction.Mode mode;
      final TransactionLog.TimeFrame timeFrame;
      final UUID playerUUID;
      final String section;
      final String index;

      public PlayerItem(Transaction.Mode mode, TransactionLog.TimeFrame timeFrame, UUID playerId, String sectionId, String itemIndex) {
         this.mode = mode;
         this.timeFrame = timeFrame;
         this.playerUUID = playerId;
         this.section = sectionId;
         this.index = itemIndex;
      }

      @Override
      public boolean equals(Object other) {
         if (this == other) {
            return true;
         } else if (!(other instanceof PlaceholderProvider.PlayerItem)) {
            return false;
         } else {
            PlaceholderProvider.PlayerItem playerItem = (PlaceholderProvider.PlayerItem)other;
            return this.mode == playerItem.mode && this.timeFrame == playerItem.timeFrame && this.playerUUID == playerItem.playerUUID && this.section == null
               ? playerItem.section == null
               : this.section.equals(playerItem.section) && Objects.equals(this.index, playerItem.index);
         }
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.mode, this.timeFrame, this.playerUUID, this.section, this.index);
      }
   }
}
