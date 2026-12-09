package com.onyxshop.providers;

import java.sql.SQLException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.Database;
import com.onyxshop.database.SQLBatch;
import com.onyxshop.database.queries.DynamicStockQuery;
import com.onyxshop.database.types.MySQL;
import com.onyxshop.database.types.PostgreSQL;
import com.onyxshop.database.types.SQLite;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.DynamicPricingCache;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.files.config.Config;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.LoreFormatter;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.util.TimeUtils;
import com.onyxshop.util.scheduler.ScheduledTask;
import org.bukkit.entity.Player;

/**
 * Computes buy/sell prices from stock levels and keeps the stock values in memory (and mirrored
 * to the database by a periodic batch task). Reads are snapshot-based: page renders use a cached
 * snapshot via {@link #getStock(String, boolean, LoreFormatter.PageIndex)} rather than hitting
 * the database per item.
 */
public class DynamicPricingProvider {
   private final Database database;
   private final OnyxShop plugin;
   private DynamicPricingProvider.PriceRestoration priceRestorationTicker;
   private volatile ConcurrentHashMap<String, Integer> EXPIRED_STOCK = new ConcurrentHashMap<>();
   private volatile ConcurrentHashMap<String, Integer> CASHED_STOCK = new ConcurrentHashMap<>();
   private Map<String, Integer> maxStocks = new HashMap<>();
   private final DynamicPricingCache settingsCache;
   private Map<String, Integer> buyPriceScaling;
   private Map<String, Integer> sellPriceScaling;
   private final boolean cache;
   private final ThreadLocal<DynamicPricingProvider.Snapshot> PAGE_STOCK_SNAPSHOT = new ThreadLocal<>();
   private ScheduledTask task;
   private int maxStock;
   private final Object PRICE_LOCK = new Object();
   private SQLBatch sqlBatch;
   private int minStock;

   public DynamicPricingProvider(OnyxShop plugin, Database database) {
      this.plugin = plugin;
      SendMessage.infoMessage(Lang.LOADING_DYNAMIC_PRICING.get());
      this.database = database;
      this.settingsCache = new DynamicPricingCache(plugin);
      // Only SQLite keeps the in-memory stock authoritative; shared databases read the stock
      // per price calculation so one server's sales are visible to the others.
      this.cache = database instanceof SQLite;
      this.sqlBatch = new SQLBatch(this.plugin, this.database, SQLBatch.Type.STOCK);
      this.initStocks();
      if (this.cache) {
         this.startSaveTask();
      }

      if (ConfigManager.getModules().getBoolean("dynamic-pricing.price-restoration.enabled", true)) {
         this.priceRestorationTicker = new DynamicPricingProvider.PriceRestoration();
      }

      this.plugin.dynamicPricing = true;
   }

   private void initStocks() {
      this.maxStock = Math.max(20, ConfigManager.getModules().getInt("dynamic-pricing.max-stock", 250));
      this.minStock = ConfigManager.getModules().getInt("dynamic-pricing.min-stock", 10);
      this.buyPriceScaling = this.getBuyPriceScaling();
      this.sellPriceScaling = this.getSellPriceScaling();
      this.loadCashedStock();
      Map priceByItem = this.loadPrices();
      this.checkForMaxStockUpdates(priceByItem);
      this.loadReversibleMaxStocks(priceByItem);
   }

   private void checkForMaxStockUpdates(Map<String, Integer> stockByItem) {
      Set<String> changedShops = new HashSet<>();

      for (String shopId : ConfigManager.getShops()) {
         int staticMaxStock = this.getStaticMaxStock(shopId, null, 0);
         if (staticMaxStock > 0) {
            Integer cachedMaxStock = this.settingsCache.getCachedMaxStock(shopId);
            if (cachedMaxStock == null || cachedMaxStock != staticMaxStock) {
               this.settingsCache.saveCachedMaxStock(shopId, staticMaxStock);
               changedShops.add(shopId);
            }
         } else if (this.settingsCache.getCachedMaxStock(shopId) != null) {
            this.settingsCache.removeCachedMaxStock(shopId);
         }

         int maxPrice = this.getMaxPrice(stockByItem, shopId);
         if (maxPrice != -1) {
            Integer cachedMaxPrice = this.settingsCache.getCachedMaxPrice(shopId);
            if (cachedMaxPrice == null || cachedMaxPrice != maxPrice) {
               this.settingsCache.saveCachedMaxPrice(shopId, maxPrice);
               changedShops.add(shopId);
            }
         } else if (this.settingsCache.getCachedMaxPrice(shopId) != null) {
            this.settingsCache.removeCachedMaxPrice(shopId);
         }
      }

      Integer cachedMaxStock = this.settingsCache.getCachedMaxStock(null);
      if (cachedMaxStock == null || cachedMaxStock != this.maxStock) {
         this.settingsCache.saveCachedMaxStock(null, this.maxStock);
         changedShops = ConfigManager.getShops();
      }

      if (!changedShops.isEmpty()) {
         this.updateMaxStocks(stockByItem, (Set<String>)changedShops);
      }
   }

   private void updateMaxStocks(Map<String, Integer> stockByItem, Set<String> shopIds) {
      SendMessage.infoMessage("Detected maxStock change, automatically updating dynamic pricing from database with new maxStock data...");

      try {
         Map cachedStock = !this.cache && !this.plugin.displayCache ? this.database.loadDynamicPricingStock() : this.CASHED_STOCK;
         Map storedMaxStocks = this.database.loadDynamicMaxStocks();

         for (String shopId : shopIds) {
            int staticMaxStock = this.getStaticMaxStock(shopId, null, 0);
            if (staticMaxStock <= 0) {
               Map<String, Integer> invertedStocks = this.getInvertedStocks(stockByItem, shopId);

               for (String key : invertedStocks.keySet()) {
                  int itemStaticMaxStock = this.getStaticMaxStock(shopId, key.split("\\.", 2)[1], 0);
                  if (itemStaticMaxStock <= 0) {
                     int stockValue = (Integer)invertedStocks.get(key);
                     if (cachedStock.containsKey(key) && storedMaxStocks.containsKey(key) && !((Integer)storedMaxStocks.get(key)).equals(stockValue)) {
                        this.database.setDynamicMaxStock(key, stockValue);
                        double percentage = ((Integer)cachedStock.get(key)).intValue() * 200.0 / ((Integer)storedMaxStocks.get(key)).intValue();
                        if (percentage > 200.0 || percentage < 0.0) {
                           percentage = 100.0;
                        }

                        int adjustedStock = (int)Math.round(stockValue / 200.0 * percentage);
                        this.setDynamicStock(key, Math.max(0, Math.min(stockValue, adjustedStock)));
                     }
                  }
               }
            }
         }
      } catch (SQLException exception) {
         SendMessage.warnMessage("Failed to automatically update dynamic pricing with new maxStock data, resetting dynamic pricing instead...");
         exception.printStackTrace();
      }
   }

   private int getMaxPrice(Map<String, Integer> prices, String shopId) {
      return prices.entrySet()
         .stream()
         .filter(entry -> ((String)entry.getKey()).split("\\.")[0].equals(shopId))
         .map(Entry::getValue)
         .mapToInt(Integer::intValue)
         .max()
         .orElse(-1);
   }

   private void setDynamicStockSafe(String itemId, int stock) {
      int clamped = Math.max(0, Math.min(this.maxStockFor(itemId) / 2, stock));
      if (this.cache || this.plugin.displayCache) {
         this.CASHED_STOCK.put(itemId, clamped);
      }

      if (this.cache) {
         this.sqlBatch.addQuery(new DynamicStockQuery(itemId, clamped));
      } else {
         this.database.setDynamicStock(itemId, clamped);
      }
   }

   private void setDynamicStock(String itemId, int stock) {
      if (this.cache || this.plugin.displayCache) {
         this.CASHED_STOCK.put(itemId, stock);
      }

      if (this.cache) {
         this.sqlBatch.addQuery(new DynamicStockQuery(itemId, stock));
      } else {
         this.database.setDynamicStock(itemId, stock);
      }
   }

   private Map<String, Integer> loadPrices() {
      HashMap priceByItem = new HashMap();

      for (String shopId : ConfigManager.getShops()) {
         for (String itemId : this.plugin.getConfigManager().getItemsRaw(shopId)) {
            if (!ConfigManager.getShop(shopId)
               .contains((this.plugin.getConfigManager().getShopType(shopId) == ShopType.ROTATING ? "pages." : "") + itemId + ".action")) {
               double itemPrice = this.getItemPrice(shopId, itemId);
               if (!(itemPrice <= 0.0)) {
                  priceByItem.put(shopId + "." + itemId, (int)(Math.log(itemPrice + 1.0) * 100.0));
               }
            }
         }
      }

      return priceByItem;
   }

   private Map<String, Integer> getBuyPriceScaling() {
      int price = ConfigManager.getModules().getInt("dynamic-pricing.buy-price-range-percent");
      if (price > 100 || price < 0) {
         Translatable invalidScalingMessage = Lang.INVALID_BUY_PRICE_SCALING.get().replace("%scale%", String.valueOf(price));
         price = 30;
         SendMessage.warnMessage(invalidScalingMessage.replace("%default%", String.valueOf(30)));
      }

      HashMap scalingByShop = new HashMap();

      for (String shopId : ConfigManager.getShops()) {
         int scaling = ConfigManager.getShop(shopId).getInt("dynamic-pricing.buyPriceScaling", price);
         if (scaling > 100 || scaling < 0) {
            Translatable errorMessage = Lang.INVALID_BUY_PRICE_SCALING.get().replace("%scale%", String.valueOf(scaling));
            scaling = price;
            SendMessage.warnMessage(errorMessage.replace("%default%", String.valueOf(price)));
         }

         scalingByShop.put(shopId, scaling);
      }

      return scalingByShop;
   }

   private Map<String, Integer> getSellPriceScaling() {
      int price = ConfigManager.getModules().getInt("dynamic-pricing.sell-price-range-percent");
      if (price > 100 || price < 0) {
         Translatable invalidScalingMessage = Lang.INVALID_SELL_PRICE_SCALING.get().replace("%scale%", String.valueOf(price));
         price = 20;
         SendMessage.warnMessage(invalidScalingMessage.replace("%default%", String.valueOf(20)));
      }

      HashMap scalingByShop = new HashMap();

      for (String shopId : ConfigManager.getShops()) {
         int scaling = ConfigManager.getShop(shopId).getInt("dynamic-pricing.sellPriceScaling", price);
         if (scaling > 100 || scaling < 0) {
            Translatable errorMessage = Lang.INVALID_SELL_PRICE_SCALING.get().replace("%scale%", String.valueOf(scaling));
            scaling = price;
            SendMessage.warnMessage(errorMessage.replace("%default%", String.valueOf(price)));
         }

         scalingByShop.put(shopId, scaling);
      }

      return scalingByShop;
   }

   private void startSaveTask() {
      long intervalTicks;
      try {
         intervalTicks = TimeUtils.getTime(ConfigManager.getModules().getString("dynamic-pricing.save-interval", "1h")) / 1000L * 20L;
      } catch (ParseException exception) {
         intervalTicks = 72000L;
      }

      this.task = this.plugin.runTaskAsyncTimer(this::saveDynamicStock, intervalTicks, intervalTicks);
   }

   public void saveDynamicStock() {
      SendMessage.infoMessage(Lang.SAVING_DYNAMIC_PRICING.get());
      long startTime = System.currentTimeMillis();
      Map<String, Integer> stockSnapshot = new HashMap<>(this.CASHED_STOCK);
      this.database
         .saveDynamicStock(
            stockSnapshot.entrySet()
               .stream()
               .filter(entry -> !Objects.equals(this.EXPIRED_STOCK.get(entry.getKey()), entry.getValue()))
               .collect(Collectors.toMap(Entry::getKey, Entry::getValue))
         );
      this.EXPIRED_STOCK = new ConcurrentHashMap<>(stockSnapshot);
      SendMessage.logDebugMessage(Lang.SAVED_DYNAMIC_PRICING.get().replace("%millis%", String.valueOf(System.currentTimeMillis() - startTime)));
   }

   private void loadCashedStock() {
      try {
         this.CASHED_STOCK = new ConcurrentHashMap<>(this.database.loadDynamicPricingStock());
         if (this.cache) {
            this.EXPIRED_STOCK = new ConcurrentHashMap<>(this.CASHED_STOCK);
         }
      } catch (SQLException exception) {
         SendMessage.errorMessage("Exception while loading the DynamicPricing from database");
         exception.printStackTrace();
      }
   }

   public void reloadDisplayCache() {
      // On SQLite the in-memory prices are authoritative; the database only receives the
      // periodic save snapshot. Reading it here would roll prices back to the previous save.
      if (this.cache) {
         return;
      }

      try {
         this.CASHED_STOCK = new ConcurrentHashMap<>(this.database.loadDynamicPricingStock());
      } catch (SQLException exception) {
         SendMessage.errorMessage("Exception while reloading the DynamicPricing display cache from database");
         exception.printStackTrace();
      }
   }

   public double getBuyPrice(String itemId, double basePrice, boolean useDisplayCache) {
      return this.getBuyPrice(itemId, basePrice, 1, useDisplayCache);
   }

   public double getBuyPrice(String itemId, double basePrice, int quantity, boolean useDisplayCache) {
      return this.getBuyPrice(itemId, basePrice, quantity, useDisplayCache, null);
   }

   public double getBuyPrice(String itemId, double basePrice, int quantity, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex) {
      double buyPriceDifference = this.getBuyPriceDifference(itemId, basePrice);
      double total = 0.0;
      int stock = this.getStock(itemId, useDisplayCache, pageIndex);

      for (int bought = 0; bought < quantity; bought++) {
         total += basePrice + buyPriceDifference / 100.0 * (100.0 - this.getStockScaleMin(itemId, stock--));
      }

      return total;
   }

   public void buyItem(String itemId, int quantity) {
      synchronized (this.PRICE_LOCK) {
         this.setDynamicStock(itemId, Math.max(this.getStock(itemId, false) - quantity, 0));
      }
   }

   public double getSellPrice(String itemId, double basePrice, boolean useDisplayCache) {
      return this.getSellPrice(itemId, basePrice, 0, 1, useDisplayCache);
   }

   public double getSellPrice(String itemId, double basePrice, int quantity, int stockOffset, boolean useDisplayCache) {
      return this.getSellPrice(itemId, basePrice, quantity, stockOffset, useDisplayCache, null);
   }

   public double getSellPrice(String itemId, double basePrice, int quantity, int stockOffset, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex) {
      double sellPriceDifference = this.getSellPriceDifference(itemId, basePrice);
      double total = 0.0;
      int stock = this.getStock(itemId, useDisplayCache, pageIndex);

      for (int sold = 0; sold < quantity; sold++) {
         total += basePrice + sellPriceDifference / 100.0 * (100.0 - this.getStockScaleAdd(itemId, stockOffset + stock++));
      }

      return total;
   }

   public void sellItem(String itemId, int quantity) {
      synchronized (this.PRICE_LOCK) {
         this.setDynamicStock(itemId, Math.min(this.getStock(itemId, false) + quantity, this.maxStockFor(itemId)));
      }
   }

   private double getBuyPriceDifference(String itemId, double basePrice) {
      return basePrice / 100.0 * this.buyPriceScaling.get(itemId.split("\\.", 2)[0]).intValue();
   }

   private double getSellPriceDifference(String itemId, double basePrice) {
      return basePrice / 100.0 * this.sellPriceScaling.get(itemId.split("\\.", 2)[0]).intValue();
   }

   /** Configured max stock for the item, falling back to the global cap for items added at
    * runtime (the editor reloads the shop item without rebuilding the pricing provider). */
   private int maxStockFor(String itemId) {
      Integer configured = this.maxStocks.get(itemId);
      return configured == null ? this.maxStock : configured;
   }

   private double getStockScaleAdd(String itemId, int stockLevel) {
      return Math.min(stockLevel * 200.0 / this.maxStockFor(itemId), 200.0);
   }

   private double getStockScaleMin(String itemId, int stockLevel) {
      return Math.max(stockLevel * 200.0 / this.maxStockFor(itemId), 0.0);
   }

   private int getStock(String itemId, boolean useDisplayCache) {
      return this.getStock(itemId, useDisplayCache, null);
   }

   private int getStock(String itemId, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex) {
      if (!this.cache && (!useDisplayCache || !this.plugin.displayCache)) {
         if (useDisplayCache && pageIndex != null) {
            DynamicPricingProvider.Snapshot snapshot = this.PAGE_STOCK_SNAPSHOT.get();
            if (snapshot == null || snapshot.pageIndex != pageIndex) {
               snapshot = this.loadPageStock(pageIndex);
            }

            if (snapshot.snapshot.containsKey(itemId)) {
               return snapshot.snapshot.get(itemId);
            }
         }

         Integer dynamicStock = this.database.getDynamicStock(itemId);
         return dynamicStock == null ? this.loadStockForItem(itemId) : dynamicStock;
      } else {
         Integer cachedStock = this.CASHED_STOCK.get(itemId);
         return cachedStock == null ? this.loadStockForItem(itemId) : cachedStock;
      }
   }

   private DynamicPricingProvider.Snapshot loadPageStock(LoreFormatter.PageIndex pageIndex) {
      ArrayList itemIds = new ArrayList();

      for (ShopItem shopItem : pageIndex.getItems()) {
         if (shopItem.isDynamicPricing()) {
            itemIds.add(shopItem.getItemPath());
         }
      }

      if (!itemIds.isEmpty()) {
         try {
            DynamicPricingProvider.Snapshot snapshot = new DynamicPricingProvider.Snapshot(pageIndex, this.database.getDynamicStocks(itemIds));
            this.PAGE_STOCK_SNAPSHOT.set(snapshot);
            return snapshot;
         } catch (SQLException exception) {
            SendMessage.errorMessage("Failed to batch load dynamic pricing stock for a shop page");
            exception.printStackTrace();
         }
      }

      DynamicPricingProvider.Snapshot snapshot = new DynamicPricingProvider.Snapshot(pageIndex, Collections.EMPTY_MAP);
      this.PAGE_STOCK_SNAPSHOT.set(snapshot);
      return snapshot;
   }

   private double getItemPrice(String itemId, String price) {
      if (this.plugin.getConfigManager().getShopType(itemId) == ShopType.CATEGORY) {
         price = "pages." + price;
      }

      try {
         if (ConfigManager.getShop(itemId).getDouble(price + ".buy", -1.0) > 0.0) {
            return ConfigManager.getShop(itemId).getDouble(price + ".buy", -1.0);
         } else if (!ConfigManager.getShop(itemId).getStringList(price + ".buy-prices.prices").isEmpty()) {
            return ConfigManager.getShop(itemId).getBoolean(price + ".buy-prices.require-all")
               ? ConfigManager.getShop(itemId)
                  .getStringList(price + ".buy-prices.prices")
                  .stream()
                  .mapToDouble(value -> Double.parseDouble(value.split("::")[1]))
                  .sum()
               : Double.parseDouble(((String)ConfigManager.getShop(itemId).getStringList(price + ".buy-prices.prices").get(0)).split("::")[1]);
         } else if (ConfigManager.getShop(itemId).getDouble(price + ".sell", -1.0) > 0.0) {
            return ConfigManager.getShop(itemId).getDouble(price + ".sell");
         } else if (!ConfigManager.getShop(itemId).getStringList(price + ".sell-prices.prices").isEmpty()) {
            return ConfigManager.getShop(itemId).getBoolean(price + ".sell-prices.give-all")
               ? ConfigManager.getShop(itemId)
                  .getStringList(price + ".sell-prices.prices")
                  .stream()
                  .mapToDouble(value -> Double.parseDouble(value.split("::")[1]))
                  .sum()
               : Double.parseDouble(((String)ConfigManager.getShop(itemId).getStringList(price + ".sell-prices.prices").get(0)).split("::")[1]);
         } else {
            return 0.0;
         }
      } catch (NumberFormatException exception) {
         SendMessage.warnMessage("Failed to load dynamic pricing for item '" + price + "' for section '" + itemId + "' while loading prices, skipping...");
         exception.printStackTrace();
         return 0.0;
      }
   }

   private double getItemPriceOld(String itemId, String price) {
      if (this.plugin.getConfigManager().getShopType(itemId) == ShopType.CATEGORY) {
         price = "pages." + price;
      }

      double basePrice = ConfigManager.getShop(itemId).getDouble(price + ".buy", -1.0);
      if (basePrice <= 0.0) {
         try {
            if (!ConfigManager.getShop(itemId).getStringList(price + ".buy-prices.prices").isEmpty()) {
               if (ConfigManager.getShop(itemId).getBoolean(price + ".buy-prices.require-all")) {
                  basePrice = ConfigManager.getShop(itemId)
                     .getStringList(price + ".buy-prices.prices")
                     .stream()
                     .map(element -> Double.parseDouble(element.split("::")[1]))
                     .count();
               } else {
                  basePrice = Double.parseDouble(((String)ConfigManager.getShop(itemId).getStringList(price + ".buy-prices.prices").get(0)).split("::")[1]);
               }
            } else if (ConfigManager.getShop(itemId).getDouble(price + ".sell", -1.0) >= 0.0) {
               basePrice = ConfigManager.getShop(itemId).getDouble(price + ".sell");
            } else if (!ConfigManager.getShop(itemId).getStringList(price + ".sell-prices.prices").isEmpty()) {
               if (ConfigManager.getShop(itemId).getBoolean(price + ".sell-prices.give-all")) {
                  basePrice = ConfigManager.getShop(itemId)
                     .getStringList(price + ".sell-prices.prices")
                     .stream()
                     .map(element -> Double.parseDouble(element.split("::")[1]))
                     .count();
               } else {
                  basePrice = Double.parseDouble(((String)ConfigManager.getShop(itemId).getStringList(price + ".sell-prices.prices").get(0)).split("::")[1]);
               }
            }
         } catch (NumberFormatException exception) {
            SendMessage.warnMessage("Failed to load dynamic pricing for item '" + price + "' for section '" + itemId + "' while loading prices, skipping...");
            exception.printStackTrace();
            return 0.0;
         }
      }

      return basePrice;
   }

   private Integer getCachedStock(String itemId) {
      Integer cachedStock = this.CASHED_STOCK.get(itemId);
      if (cachedStock == null) {
         cachedStock = this.database.getDynamicStock(itemId);
         if (cachedStock != null) {
            this.CASHED_STOCK.put(itemId, cachedStock);
         }
      }

      return cachedStock;
   }

   private int loadStockForItem(String itemId) {
      int stock = this.maxStockFor(itemId) / 2;
      if (this.cache || this.plugin.displayCache) {
         this.CASHED_STOCK.put(itemId, stock);
      }

      if (this.cache) {
         this.sqlBatch.addQuery(new DynamicStockQuery(itemId, stock));
      } else {
         this.database.setDynamicStock(itemId, stock);
      }

      return stock;
   }

   private Map<String, Integer> reverse(Map<String, Integer> valuesByItem) {
      HashMap reversed = new HashMap();
      ArrayList valueList = new ArrayList(valuesByItem.values());
      Collections.reverse(valueList);
      int index = 0;

      for (String key : valuesByItem.keySet()) {
         reversed.put(key, (Integer)valueList.get(index));
         index++;
      }

      return reversed;
   }

   private Map<String, Integer> sortValues(Map<String, Integer> valuesByItem) {
      LinkedList<Entry<String, Integer>> sortedEntries = new LinkedList<>(valuesByItem.entrySet());
      sortedEntries.sort((element, other) -> ((Comparable)((Entry)element).getValue()).compareTo(((Entry)other).getValue()));
      LinkedHashMap sorted = new LinkedHashMap();

      for (Entry entry : sortedEntries) {
         sorted.put((String)entry.getKey(), (Integer)entry.getValue());
      }

      return sorted;
   }

   public void loadReversibleMaxStocks(Map<String, Integer> priceByItem) {
      try {
         Map cachedStock = !this.cache && !this.plugin.displayCache ? this.database.loadDynamicPricingStock() : this.CASHED_STOCK;
         Map storedMaxStocks = this.database.loadDynamicMaxStocks();

         for (String shopId : ConfigManager.getShops()) {
            int staticMaxStock = this.getStaticMaxStock(shopId, null, 0);
            Map<String, Integer> invertedStocks = this.getInvertedStocks(priceByItem, shopId);

            for (String key : invertedStocks.keySet()) {
               int itemStaticMaxStock = this.getStaticMaxStock(shopId, key.split("\\.", 2)[1], staticMaxStock);
               if (itemStaticMaxStock > 0) {
                  if (storedMaxStocks.containsKey(key)) {
                     if (!((Integer)storedMaxStocks.get(key)).equals(itemStaticMaxStock)) {
                        SendMessage.warnMessage(Lang.DYNAMIC_PRICING_MAX_STOCK_CHANGE.get().replace("%path%", key).replace("%shop%", shopId));
                        this.database.setDynamicMaxStock(key, itemStaticMaxStock);
                        this.setDynamicStock(key, itemStaticMaxStock / 2);
                     }
                  } else if (cachedStock.containsKey(key)) {
                     this.database.setDynamicMaxStock(key, itemStaticMaxStock);
                  }

                  this.maxStocks.put(key, itemStaticMaxStock);
               } else {
                  int stockValue = (Integer)invertedStocks.get(key);
                  if (storedMaxStocks.containsKey(key)) {
                     if (!((Integer)storedMaxStocks.get(key)).equals(stockValue)) {
                        SendMessage.warnMessage(Lang.DYNAMIC_PRICING_PRICE_CHANGE.get().replace("%path%", key).replace("%shop%", shopId));
                        this.database.setDynamicMaxStock(key, stockValue);
                        this.setDynamicStock(key, stockValue / 2);
                     }
                  } else if (cachedStock.containsKey(key)) {
                     this.database.setDynamicMaxStock(key, stockValue);
                  }

                  this.maxStocks.put(key, stockValue);
               }
            }
         }

         this.validateStock(cachedStock);
      } catch (SQLException exception) {
         SendMessage.errorMessage("Exception while loading the Dynamic Stock from database");
         exception.printStackTrace();
      }
   }

   private void validateStock(Map<String, Integer> stockByItem) {
      this.maxStocks.forEach((key, maxStock) -> {
         if (stockByItem.containsKey(key) && ((Integer)stockByItem.get(key) > maxStock || (Integer)stockByItem.get(key) < 0)) {
            this.CASHED_STOCK.remove(key);
            this.setDynamicStock(key, maxStock / 2);
         }
      });
   }

   private Map<String, Integer> getInvertedStocks(Map<String, Integer> priceByItem, String shopId) {
      HashMap inverted = new HashMap();
      boolean stocksChanged = false;
      int stock = Math.min(this.minStock, this.maxStock - 10);
      double minValue = Math.max(
            1,
            priceByItem.entrySet()
               .stream()
               .filter(entry -> ((String)entry.getKey()).split("\\.")[0].equals(shopId))
               .map(Entry::getValue)
               .mapToInt(Integer::intValue)
               .min()
               .orElse(10)
         )
         - 1;
      double maxValue = priceByItem.entrySet()
         .stream()
         .filter(entry -> ((String)entry.getKey()).split("\\.")[0].equals(shopId))
         .map(Entry::getValue)
         .mapToInt(Integer::intValue)
         .max()
         .orElse(this.maxStock);

      for (Entry entry : priceByItem.entrySet().stream().filter(pricedEntry -> ((String)pricedEntry.getKey()).split("\\.")[0].equals(shopId)).collect(Collectors.toList())) {
         int scaledValue = (int)((((Integer)entry.getValue()).intValue() - minValue) / (maxValue - minValue) * (this.maxStock - stock - 0) + 0.0);
         int normalized = this.maxStock - scaledValue;
         inverted.put((String)entry.getKey(), normalized % 2 == 0 ? normalized : normalized + 1);
      }

      return inverted;
   }

   public String getStatus(ShopItem shopItem, Player player, boolean buying) {
      double currentPrice = buying
         ? (
            shopItem.isABuyPricing()
               ? shopItem.getABuyPrice().getFirstPrice(player, shopItem.getStackSize(), shopItem.getBuyModifiers(), true)
               : shopItem.getBuyPrice(player, shopItem.getStackSize(), true)
         )
         : (
            shopItem.isASellPricing()
               ? shopItem.getASellPrice().getFirstPrice(player, shopItem.getStackSize(), shopItem.getSellModifiers(), true)
               : shopItem.getSellPrice(player, shopItem.getStackSize(), true)
         );
      double basePrice = buying
         ? (shopItem.isABuyPricing() ? shopItem.getABuyPrice().getFirstPrice() : shopItem.getBuyPrice())
         : (shopItem.isASellPricing() ? shopItem.getASellPrice().getFirstPrice() : shopItem.getSellPrice());
      double percentChange = (currentPrice - basePrice) / basePrice * 100.0;
      return percentChange >= 0.0
         ? Lang.RISING_DYNAMIC_PRICE_PREFIX.get(player).getLegacy().replace("%percent%", String.format("%.2f", percentChange))
         : Lang.DROPPING_DYNAMIC_PRICE_PREFIX.get(player).getLegacy().replace("%percent%", String.format("%.2f", Math.abs(percentChange)));
   }

   public int getMaxStock(String itemId) {
      return this.maxStockFor(itemId);
   }

   public void reload() {
      SendMessage.infoMessage(Lang.RELOADING_DYNAMIC_PRICING.get());
      if (this.cache) {
         this.saveDynamicStock();
      }

      this.initStocks();
      if (this.priceRestorationTicker != null) {
         this.priceRestorationTicker.stop();
      }

      if (ConfigManager.getModules().getBoolean("dynamic-pricing.price-restoration.enabled", true)) {
         this.priceRestorationTicker = new DynamicPricingProvider.PriceRestoration();
      }
   }

   public void resetDynamicPricing(String itemId) {
      this.setDynamicStock(itemId, this.maxStockFor(itemId) / 2);
   }

   private int getMaxStockForPrice(double stock) {
      int stockValue = (int)(stock * 100.0);
      if (stockValue <= 0) {
         return 0;
      } else if (stockValue > this.maxStock) {
         return this.maxStock;
      } else {
         return stockValue % 2 == 0 ? stockValue : stockValue + 1;
      }
   }

   private int getStaticMaxStock(String shopId, String itemPath, int defaultValue) {
      if (itemPath != null && this.plugin.getConfigManager().getShopType(shopId) == ShopType.CATEGORY) {
         itemPath = "pages." + itemPath;
      }

      return itemPath != null
         ? ConfigManager.getShop(shopId).getInt(itemPath + ".dynamic-pricing.max-stock", defaultValue)
         : ConfigManager.getShop(shopId).getInt("dynamic-pricing.max-stock", defaultValue);
   }

   public void stop() {
      if (this.cache) {
         this.task.cancel();
         this.sqlBatch.drain();
         this.saveDynamicStock();
      }

      if (this.priceRestorationTicker != null) {
         this.priceRestorationTicker.stop();
      }

      this.settingsCache.saveCachedMaxStock(null, this.maxStock);
      this.settingsCache.write();
   }

   /**
    * Periodically nudges stock back toward each item's configured restoration target.
    */
   private class PriceRestoration {
      private long frequency;
      private double percent;
      private boolean logging;
      private ScheduledTask task;
      private final Map<String, Integer> itemRestoration = new HashMap<>();

      public PriceRestoration() {
         try {
            String frequencySpec = ConfigManager.getModules().getString("dynamic-pricing.price-restoration.interval");
            if (frequencySpec == null) {
               SendMessage.errorMessage("Cannot enable dynamic price restoration because no frequency defined in config.yml");
               return;
            }

            this.frequency = TimeUtils.getTime(frequencySpec) / 1000L * 20L;
            this.percent = ConfigManager.getModules().getDouble("dynamic-pricing.price-restoration.percent-per-interval");
            this.logging = ConfigManager.getModules().getBoolean("dynamic-pricing.price-restoration.log", false);
            this.loadItemRestorations();
            this.task = DynamicPricingProvider.this.plugin
               .runKillableTaskTimer(
                  () -> this.restorePrices(
                        DynamicPricingProvider.this.plugin
                           .getSections()
                           .values()
                           .stream()
                           .map(ShopSection::getShopItems)
                           .flatMap(Collection::stream)
                           .filter(ShopItem::isDynamicPricing)
                           .map(ShopItem::getItemPath)
                           .collect(Collectors.toSet())
                     )
                     .run(),
                  this.frequency,
                  this.frequency
               );
            SendMessage.infoMessage("Enabled dynamic pricing restoration timer with a frequency of " + frequencySpec + "...");
         } catch (ParseException exception) {
            SendMessage.errorMessage("Failed to parse dynamic price restoration frequency with reason: " + exception.getMessage());
         } catch (Exception exception) {
            SendMessage.errorMessage("Failed to enable dynamic price restoration timer");
            exception.printStackTrace();
         }
      }

      private Runnable restorePrices(Set<String> dynamicItemIds) {
         return () -> {
            for (String itemId : dynamicItemIds) {
               int stock = DynamicPricingProvider.this.getStock(itemId, false);
               int defaultStock = DynamicPricingProvider.this.getMaxStock(itemId) / 2;
               int targetStock = this.itemRestoration.getOrDefault(itemId, defaultStock);
               if (stock != targetStock) {
                  int step = (int)Math.max(1.0, Math.ceil(defaultStock / 100.0 * this.percent));
                  int difference = stock - targetStock;
                  if (difference >= 0) {
                     stock -= Math.min(step, difference);
                  } else {
                     stock += Math.min(step, Math.abs(difference));
                  }

                  if (this.logging && stock == targetStock) {
                     SendMessage.infoMessage("Completed DynamicPricing restoration for item " + itemId);
                  }

                  DynamicPricingProvider.this.setDynamicStock(itemId, stock);
               }
            }
         };
      }

      private void loadItemRestorations() {
         for (String sectionId : ConfigManager.getShops()) {
            Config config = ConfigManager.getShop(sectionId);

            for (String itemId : OnyxShop.getInstance().getConfigManager().getItemsRaw(sectionId)) {
               if (config.contains("pages." + itemId + ".dynamic-pricing.price-restoration.target-value")) {
                  String targetValueText = config.getString("pages." + itemId + ".dynamic-pricing.price-restoration.target-value");

                  try {
                     int targetPercent = Integer.parseInt(targetValueText.replace("%", ""));
                     if (targetPercent < -100 || targetPercent > 100) {
                        SendMessage.errorMessage("Dynamic pricing restoration target should be lower as 100% and higher as -100%");
                        SendMessage.errorItemShops(sectionId + "." + itemId);
                     }

                     if (targetPercent > 0) {
                        targetPercent = -1 * targetPercent;
                     } else if (targetPercent < 0) {
                        targetPercent = Math.abs(targetPercent);
                     }

                     int defaultStock = DynamicPricingProvider.this.getMaxStock(sectionId + "." + itemId) / 2;
                     int targetStock = (int)Math.round(defaultStock + defaultStock / 100.0 * targetPercent);
                     this.itemRestoration.put(sectionId + "." + itemId, targetStock);
                     SendMessage.logDebugMessage(
                        "Successfully loaded dynamic pricing restoration target for item "
                           + sectionId
                           + "."
                           + itemId
                           + " with default value of '"
                           + defaultStock
                           + "' and a overridden target value of '"
                           + targetStock
                           + "'"
                     );
                  } catch (NumberFormatException exception) {
                     SendMessage.errorMessage("Invalid dynamic pricing price restoration value found for " + targetValueText);
                     SendMessage.errorItemShops(sectionId + "." + itemId);
                  }
               }
            }
         }
      }

      private void stop() {
         if (this.task != null) {
            this.task.cancel();
            this.task = null;
         }
      }
   }

   /**
    * Per-page stock snapshot, cached in a {@link ThreadLocal} for the duration of one render.
    */
   private static final class Snapshot {
      public final LoreFormatter.PageIndex pageIndex;
      public final Map<String, Integer> snapshot;

      private Snapshot(LoreFormatter.PageIndex pageIndex, Map<String, Integer> pages) {
         this.pageIndex = pageIndex;
         this.snapshot = pages;
      }
   }
}
