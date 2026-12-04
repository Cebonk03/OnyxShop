package com.onyxshop.providers;

import com.google.common.collect.ImmutableMap;
import java.sql.SQLException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.Database;
import com.onyxshop.database.SQLBatch;
import com.onyxshop.database.queries.ClearPlayerStockQuery;
import com.onyxshop.database.queries.ClearStockQuery;
import com.onyxshop.database.queries.GlobalRestockTimerQuery;
import com.onyxshop.database.queries.ItemStockQuery;
import com.onyxshop.database.queries.PlayerRestockTimerQuery;
import com.onyxshop.database.queries.PlayerStockQuery;
import com.onyxshop.database.queries.RemovePlayerStockQuery;
import com.onyxshop.database.queries.RemovePlayerStocksQuery;
import com.onyxshop.database.queries.RemoveStockQuery;
import com.onyxshop.database.queries.RestockScheduleQuery;
import com.onyxshop.database.queries.UpdatePlayerStockQuery;
import com.onyxshop.database.types.MySQL;
import com.onyxshop.database.types.PostgreSQL;
import com.onyxshop.database.types.SQLite;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.LoreFormatter;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.jobs.RestockItemStock;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.util.TimeUtils;
import com.onyxshop.util.scheduler.ScheduledTask;
import org.bukkit.entity.Player;
import org.quartz.CronScheduleBuilder;
import org.quartz.CronTrigger;
import org.quartz.JobBuilder;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.SchedulerException;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;

/**
 * Tracks global and per-player purchase stock limits with per-item restock schedules. The
 * in-memory maps are authoritative and mirrored to the database through the ordered async batch
 * writer; page renders can read a cached snapshot instead of issuing per-item queries.
 */
public class LimitedStockProvider {
   private final ConcurrentHashMap<String, Integer> itemStocks = new ConcurrentHashMap<>();
   private ConcurrentHashMap<String, Integer> CASHED_GLOBAL_STOCK = new ConcurrentHashMap<>();
   private ConcurrentHashMap<String, Map<UUID, Integer>> CASHED_PLAYER_STOCK = new ConcurrentHashMap<>();
   private ConcurrentHashMap<String, Long> GLOBAL_RESTOCK_TIMER = new ConcurrentHashMap<>();
   private ConcurrentHashMap<String, Map<UUID, Long>> PLAYER_RESTOCK_TIMER = new ConcurrentHashMap<>();
   private final Object STOCK_LOCK = new Object();
   private final ThreadLocal<LimitedStockProvider.Snapshot> PAGE_STOCK_SNAPSHOT = new ThreadLocal<>();
   private ConcurrentHashMap<ScheduleManager.Item, Long> restockSchedulers = new ConcurrentHashMap<>();
   private final OnyxShop plugin;
   private final Database database;
   private SQLBatch sqlBatch;
   private ScheduledTask saveTask;
   private final boolean cache;

   public LimitedStockProvider(OnyxShop plugin, Database database) {
      this.plugin = plugin;
      this.database = database;
      // SQLite is single-server, so the in-memory map can be authoritative and flushed through
      // the ordered batch writer. MySQL/PostgreSQL are shared between servers: reads must go to
      // the database and writes stay synchronous, or one server would overwrite another's sales.
      this.cache = database instanceof SQLite;
      this.sqlBatch = new SQLBatch(this.plugin, this.database, SQLBatch.Type.STOCK);
      SendMessage.infoMessage(Lang.LOADING_ITEM_STOCK.get());
      this.loadItemStockModes();
      this.loadRestockTimes();
      this.loadItemStock();
      this.startRestockTimers();
      if (this.cache) {
         this.saveTask = this.plugin.runTaskAsyncTimer(this.sqlBatch::saveLast, 600L, 600L);
      }

      this.reloadOriginals();
      this.plugin.itemStock = true;
   }

   public void reload() {
      SendMessage.infoMessage(Lang.RELOADING_ITEM_STOCK.get());
      if (!this.itemStocks.isEmpty()) {
         this.itemStocks.clear();
      }

      this.loadItemStockModes();
      this.reloadOriginals();
      this.reloadRestockTimers();
   }

   private void startRestockTimers() {
      Map cachedSchedulers = this.getCachedSchedulers();
      int restockTime = this.loadRestockTimers(cachedSchedulers);
      if (restockTime != 0) {
         SendMessage.infoMessage("Completed loading " + restockTime + " item restock cron schedulers");
      }
   }

   private void reloadRestockTimers() {
      // Rebuild from the current config. Reusing the old map kept Quartz jobs whose frequency
      // was removed (or whose mode changed) alive with stale job data, and re-persisted them.
      for (ScheduleManager.Item item : this.restockSchedulers.keySet()) {
         this.plugin.getScheduleManager().deleteJob(item.getItemPath() + "_JOB", "ONYX_RESTOCK_ITEM_STOCK");
      }

      this.restockSchedulers = new ConcurrentHashMap<>();
      int restockTime = this.loadRestockTimers(this.restockSchedulers);
      if (restockTime != 0) {
         SendMessage.infoMessage("Successfully reloaded " + restockTime + " item restock cron schedulers");
      }
   }

   private int loadRestockTimers(Map<ScheduleManager.Item, Long> restockTimes) {
      AtomicInteger counter = new AtomicInteger(0);
      this.itemStocks
         .forEach(
            (itemId, mode) -> {
               ScheduleManager.Item item = new ScheduleManager.Item(itemId, mode);

               try {
                  Date date = this.scheduleJob(item);
                  if (date == null) {
                     return;
                  }

                  if (restockTimes.containsKey(item)) {
                     if ((Long)restockTimes.get(item) <= 0L && !this.restockSchedulers.containsKey(item)) {
                        this.restockItem(itemId, mode, date.getTime());
                        SendMessage.infoMessage(
                           "Successfully restocked item '"
                              + itemId
                              + "' for "
                              + (mode == 1 ? "global" : "player")
                              + " stock while cron schedule ended at "
                              + TimeUtils.getReadableTime((Long)restockTimes.get(item))
                              + " when server was offline"
                        );
                     }

                     if ((Long)restockTimes.get(item) != date.getTime()) {
                        SendMessage.infoMessage("Detected cron schedule change for item " + itemId + ", updating schedule with next fire time at " + date);
                        restockTimes.put(item, date.getTime());
                     }
                  } else {
                     restockTimes.put(item, date.getTime());
                  }

                  SendMessage.logDebugMessage(
                     "Successfully loaded cron restock schedule for item '"
                        + itemId
                        + "' for "
                        + (mode == 1 ? "global" : "player")
                        + " stock with next schedule date at "
                        + date
                  );
                  counter.incrementAndGet();
               } catch (RuntimeException exception) {
                  Throwable cause = exception.getCause() != null ? exception.getCause() : exception;
                  SendMessage.warnMessage("Invalid cron expression format with reason: '" + cause.getMessage() + "'");
                  SendMessage.errorShops(item.section, item.path);
               } catch (SchedulerException exception) {
                  SendMessage.warnMessage("A unknown error occurred while creating a new cron schedule");
                  SendMessage.errorShops(item.section, item.path);
                  exception.printStackTrace();
               } catch (Exception exception) {
                  exception.printStackTrace();
               }
            }
         );
      this.restockSchedulers = new ConcurrentHashMap<>(restockTimes);
      return counter.get();
   }

   private Date scheduleJob(ScheduleManager.Item item) throws SchedulerException {
      String frequencySpec = null;
      if (item.mode == 2) {
         frequencySpec = ConfigManager.getShop(item.section).getString(this.getItemLoc(item.getItemPath()) + ".auto-restock-player-frequency");
         if (frequencySpec == null) {
            return null;
         }

         if (ConfigManager.getShop(item.section).getString(this.getItemLoc(item.getItemPath()) + ".auto-restock-player") != null) {
            SendMessage.warnMessage("A item cannot have a restock timeframe aswell as a restock frequency, using frequency as default...");
            SendMessage.errorShops(item.section, item.path);
         }
      } else if (item.mode == 1) {
         frequencySpec = ConfigManager.getShop(item.section).getString(this.getItemLoc(item.getItemPath()) + ".auto-restock-global-frequency");
         if (frequencySpec == null) {
            return null;
         }

         if (ConfigManager.getShop(item.section).getString(this.getItemLoc(item.getItemPath()) + ".auto-restock-global") != null) {
            SendMessage.warnMessage("A item cannot have a restock timeframe aswell as a restock frequency, using frequency as default...");
            SendMessage.errorShops(item.section, item.path);
         }
      }

      JobDetail jobDetail = JobBuilder.newJob(RestockItemStock.class)
         .setJobData(new JobDataMap(ImmutableMap.of("item", item.getItemPath(), "mode", item.mode)))
         .withIdentity(item.getItemPath() + "_JOB", "ONYX_RESTOCK_ITEM_STOCK")
         .build();
      Trigger trigger = TriggerBuilder.newTrigger()
         .withIdentity(item.getItemPath() + "_TRIGGER", "ONYX_RESTOCK_ITEM_STOCK")
         .withSchedule(CronScheduleBuilder.cronSchedule(frequencySpec).inTimeZone(ConfigManager.getSchedulerTimeZone()))
         .build();
      Date next;
      if (!this.restockSchedulers.containsKey(item)) {
         next = this.plugin.getScheduleManager().schedule(jobDetail, trigger);
      } else {
         // A /shop reload used to pass over the already-known key without touching Quartz, so
         // an edited cron expression kept firing on the old schedule until the next restart.
         Trigger existing = this.plugin.getScheduleManager().getJob(trigger.getKey());
         if (existing == null) {
            next = this.plugin.getScheduleManager().schedule(jobDetail, trigger);
         } else if (existing instanceof CronTrigger
            && !((CronTrigger)existing).getCronExpression().equals(((CronTrigger)trigger).getCronExpression())) {
            next = this.plugin.getScheduleManager().reschedule(trigger.getKey(), trigger);
            if (next == null) {
               next = this.plugin.getScheduleManager().schedule(jobDetail, trigger);
            }
         } else {
            // The newly built trigger was never scheduled, so its next-fire time is null.
            next = existing.getNextFireTime();
         }
      }

      if (next == null) {
         SendMessage.warnMessage("Failed to schedule cron expression as it will never fire again, for item " + item + " and schedule " + frequencySpec);
         SendMessage.errorShops(item.section, item.path);
         return null;
      }

      return next;
   }

   private Map<ScheduleManager.Item, Long> getCachedSchedulers() {
      Object schedulerData = new HashMap();

      try {
         schedulerData = this.database.getItemStockSchedulers();
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while getting item restock schedules from database");
         exception.printStackTrace();
      }

      return (Map<ScheduleManager.Item, Long>)schedulerData;
   }

   public int getItemStockMode(String itemId) {
      return this.itemStocks.get(itemId) != null ? this.itemStocks.get(itemId) : 0;
   }

   private void loadItemStockModes() {
      for (String shopId : ConfigManager.getShops()) {
         for (String itemId : this.plugin.getConfigManager().getItemsRaw(shopId)) {
            if (!ConfigManager.getShop(shopId)
               .contains((this.plugin.getConfigManager().getShopType(shopId) == ShopType.ROTATING ? "pages." : "") + itemId + ".action")) {
               String itemPath = shopId + "." + itemId;
               if (ConfigManager.getShop(shopId).contains(this.getItemLoc(itemPath) + ".stock-limit-player")) {
                  this.itemStocks.put(itemPath, 2);
               } else if (ConfigManager.getShop(shopId).contains(this.getItemLoc(itemPath) + ".stock-limit-global")) {
                  this.itemStocks.put(itemPath, 1);
               }
            }
         }
      }
   }

   private void loadItemStock() {
      this.refreshStockCache();
   }

   public void reloadDisplayCache() {
      // On SQLite the in-memory maps are authoritative: every mutation updates them first and
      // queues the SQL write on the async batch writer. Reloading from the database here can
      // read rows that are still queued and resurrect sold stock or spent limits.
      if (this.cache) {
         return;
      }

      this.refreshStockCache();
   }

   private void refreshStockCache() {
      Map<String, Integer> stocks;
      Map<String, Map<UUID, Integer>> map;
      try {
         stocks = this.database.getAllItemStocks();
         map = this.database.getAllPlayerStocks();
      } catch (SQLException exception) {
         SendMessage.errorMessage("Exception occurred while loading the item stock display cache");
         SendMessage.errorMessage(exception.getClass().getName() + ": " + exception.getMessage());
         return;
      }

      this.itemStocks.forEach((itemPath, mode) -> {
         if (mode == 2) {
            Map<UUID, Integer> playerStockMap = new ConcurrentHashMap<>();

            for (Entry entry : map.getOrDefault(itemPath, Collections.emptyMap()).entrySet()) {
               playerStockMap.put((UUID)entry.getKey(), this.getPlayerStock((UUID)entry.getKey(), itemPath, (Integer)entry.getValue()));
            }

            this.CASHED_PLAYER_STOCK.put(itemPath, playerStockMap);
         } else if (mode == 1) {
            Integer globalStock = (Integer)stocks.get(itemPath);
            if (globalStock == null) {
               globalStock = this.getGlobalStock(itemPath);
               this.setItemStock(itemPath, globalStock);
            }

            this.CASHED_GLOBAL_STOCK.put(itemPath, this.getGlobalStock(itemPath, globalStock));
         }
      });
   }

   private void reloadOriginals() {
      try {
         Map originalStocks = this.database.getOriginalStocks();
         this.itemStocks.forEach((itemPath, mode) -> {
            Integer storedMaxStock = (Integer)originalStocks.get(itemPath);
            if (storedMaxStock != null && storedMaxStock != 0) {
               if (mode == 2) {
                  int playerStock = this.getPlayerStock(itemPath);
                  if (storedMaxStock != playerStock) {
                     SendMessage.logDebugMessage(Lang.PLAYER_ITEM_STOCK_CHANGE.get().replace("%path%", itemPath));
                     this.database.setOriginalStock(itemPath, playerStock);
                     this.database.setPlayerStockAmount(itemPath, playerStock);
                     Map<UUID, Integer> cached = this.CASHED_PLAYER_STOCK.get(itemPath);
                     if ((this.cache || this.plugin.displayCache) && cached != null) {
                        Map<UUID, Integer> updatedLimits = new ConcurrentHashMap<>();
                        cached.keySet().forEach(playerId -> updatedLimits.put(playerId, playerStock));
                        this.CASHED_PLAYER_STOCK.put(itemPath, updatedLimits);
                     }
                  }
               } else if (mode == 1) {
                  int globalStock = this.getGlobalStock(itemPath);
                  if (storedMaxStock != globalStock) {
                     SendMessage.logDebugMessage(Lang.GLOBAL_ITEM_STOCK_CHANGE.get().replace("%path%", itemPath));
                     this.database.setOriginalStock(itemPath, globalStock);
                     this.database.setItemStock(itemPath, globalStock);
                     this.CASHED_GLOBAL_STOCK.put(itemPath, globalStock);
                  }
               }
            } else {
               this.database.setOriginalStock(itemPath, mode == 2 ? this.getPlayerStock(itemPath) : this.getGlobalStock(itemPath));
            }
         });
      } catch (Exception exception) {
         SendMessage.warnMessage("Failed to check for stock updates:");
         exception.printStackTrace();
      }
   }

   private void loadRestockTimes() {
      try {
         this.PLAYER_RESTOCK_TIMER = copyRestockTimes(this.database.getPlayerRestockTimes());
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while loading the restock times for player stock");
         exception.printStackTrace();
      }

      try {
         this.GLOBAL_RESTOCK_TIMER = new ConcurrentHashMap<>(this.database.getItemRestockTime());
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while loading the restock times for global stock");
         exception.printStackTrace();
      }
   }

   private static ConcurrentHashMap<String, Map<UUID, Long>> copyRestockTimes(Map<String, Map<UUID, Long>> restockTimes) {
      ConcurrentHashMap<String, Map<UUID, Long>> copy = new ConcurrentHashMap<>();
      restockTimes.forEach((itemId, timers) -> copy.put(itemId, timers == null ? new ConcurrentHashMap<>() : new ConcurrentHashMap<>(timers)));
      return copy;
   }

   public void stop() {
      if (this.saveTask != null) {
         this.saveTask.cancel();
         this.saveTask = null;
      }

      if (this.cache) {
         this.sqlBatch.drain();
      } else {
         long startTime = System.currentTimeMillis();
         SendMessage.logDebugMessage("Saving item stock to database, please wait...");
         this.saveRestockTimes();
         this.saveSchedulers();
         SendMessage.logDebugMessage("Finished saving limit stock to database in " + (System.currentTimeMillis() - startTime) + "ms");
      }
   }

   private void saveSchedulers() {
      try {
         this.database.setItemStockSchedulers(this.restockSchedulers);
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while saving the item restock schedulers");
         exception.printStackTrace();
      }
   }

   private void saveRestockTimes() {
      try {
         this.database.setPlayerRestockTimes(this.PLAYER_RESTOCK_TIMER);
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while saving the player item restock times");
         exception.printStackTrace();
      }

      try {
         this.database.setItemRestockTimes(this.GLOBAL_RESTOCK_TIMER);
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while saving the global item restock times");
         exception.printStackTrace();
      }
   }

   public Translatable getStockLore(ShopItem shopItem, Player player, int stock) {
      int id = Math.min(stock, this.getItemStock(shopItem, player.getUniqueId(), true));
      if (id >= 0) {
         return Lang.ITEM_STOCK.get(player).replace("%stock%", String.valueOf(id));
      } else if (id == -1) {
         return Lang.RESTOCKING_ITEM_STOCK.get(player).replace("%time%", this.getTimeLeftToRestock(shopItem.getItemPath()));
      } else if (id == -2) {
         return Lang.RESTOCKING_ITEM_STOCK.get(player).replace("%time%", this.getTimeLeftToRestock(player.getUniqueId(), shopItem.getItemPath()));
      } else {
         return id != -3 && id != -4 ? SendMessage.fromConfig("∞") : Lang.OUT_OF_STOCK.get(player);
      }
   }

   private void restockGlobalItem(String itemId) throws ParseException {
      long restockTime = TimeUtils.getTime(ConfigManager.getShop(itemId.split("\\.")[0]).getString(this.getItemLoc(itemId) + ".auto-restock-global"))
         + System.currentTimeMillis();
      this.GLOBAL_RESTOCK_TIMER.put(itemId, restockTime);
      if (this.cache) {
         this.sqlBatch.addQuery(new GlobalRestockTimerQuery(itemId, restockTime));
      }
   }

   private void restockPlayerItem(UUID playerId, String itemId) throws ParseException {
      long restockTime = TimeUtils.getTime(ConfigManager.getShop(itemId.split("\\.")[0]).getString(this.getItemLoc(itemId) + ".auto-restock-player"))
         + System.currentTimeMillis();
      this.PLAYER_RESTOCK_TIMER.computeIfAbsent(itemId, key -> new ConcurrentHashMap<>()).put(playerId, restockTime);

      if (this.cache) {
         this.sqlBatch.addQuery(new PlayerRestockTimerQuery(itemId, playerId.toString(), restockTime));
      }
   }

   private long getLongLeftToRestock(String itemId) {
      return this.restockSchedulers.getOrDefault(new ScheduleManager.Item(itemId, 1), this.GLOBAL_RESTOCK_TIMER.get(itemId)) - System.currentTimeMillis();
   }

   public String getTimeLeftToRestock(String itemId) {
      return TimeUtils.getReadableTime(this.getLongLeftToRestock(itemId));
   }

   private long getLongLeftToRestock(UUID uniqueId, String itemId) {
      return this.restockSchedulers.containsKey(new ScheduleManager.Item(itemId, 2))
         ? this.restockSchedulers.get(new ScheduleManager.Item(itemId, 2)) - System.currentTimeMillis()
         : this.PLAYER_RESTOCK_TIMER.get(itemId).get(uniqueId) - System.currentTimeMillis();
   }

   public String getTimeLeftToRestock(UUID uniqueId, String itemId) {
      return TimeUtils.getReadableTime(this.getLongLeftToRestock(uniqueId, itemId));
   }

   public long getTimeLeftToRestock(ShopItem shopItem, UUID uniqueId) {
      if (shopItem.getLimitedStockMode() == 1) {
         return this.getLongLeftToRestock(shopItem.getItemPath());
      } else {
         return shopItem.getLimitedStockMode() == 2 ? this.getLongLeftToRestock(uniqueId, shopItem.getItemPath()) : -1L;
      }
   }

   private int getGlobalStock(String itemId) {
      return ConfigManager.getShop(itemId.split("\\.")[0]).getInt(this.getItemLoc(itemId) + ".stock-limit-global", 0);
   }

   public int getPlayerStock(String itemId) {
      return ConfigManager.getShop(itemId.split("\\.")[0]).getInt(this.getItemLoc(itemId) + ".stock-limit-player", 0);
   }

   public void emptyCache() {
      this.PLAYER_RESTOCK_TIMER.clear();
      this.GLOBAL_RESTOCK_TIMER.clear();
   }

   private LimitedStockProvider.Snapshot loadPageStock(LoreFormatter.PageIndex pageIndex, UUID uniqueId) {
      ArrayList globalItemIds = new ArrayList();
      ArrayList playerItemIds = new ArrayList();

      for (ShopItem shopItem : pageIndex.getItems()) {
         int limitedStockMode = shopItem.getLimitedStockMode();
         if (limitedStockMode == 1) {
            globalItemIds.add(shopItem.getItemPath());
         } else if (limitedStockMode == 2) {
            playerItemIds.add(shopItem.getItemPath());
         }
      }

      if (!globalItemIds.isEmpty() || !playerItemIds.isEmpty()) {
         try {
            HashMap stockByItem = new HashMap();
            if (!globalItemIds.isEmpty()) {
               stockByItem.putAll(this.database.getItemStocks(globalItemIds));
            }

            if (!playerItemIds.isEmpty()) {
               stockByItem.putAll(this.database.getPlayerStockAmounts(playerItemIds, uniqueId));
            }

            LimitedStockProvider.Snapshot snapshot = new LimitedStockProvider.Snapshot(pageIndex, stockByItem);
            this.PAGE_STOCK_SNAPSHOT.set(snapshot);
            return snapshot;
         } catch (SQLException exception) {
            SendMessage.errorMessage("Failed to batch load item stock for a shop page");
            exception.printStackTrace();
         }
      }

      return new LimitedStockProvider.Snapshot(pageIndex, Collections.EMPTY_MAP);
   }

   private void setItemStock(String itemId, int stock) {
      this.updateCachedGlobalStock(itemId, stock);
      this.persistItemStock(itemId, stock);
   }

   private void updateCachedGlobalStock(String itemId, int stock) {
      if (this.cache || this.plugin.displayCache) {
         this.CASHED_GLOBAL_STOCK.put(itemId, stock);
      }
   }

   private void updateCachedPlayerStock(UUID playerId, String itemId, int stock) {
      if (this.cache || this.plugin.displayCache) {
         this.updateCachedPlayerStock(itemId, playerId, stock);
      }
   }

   private void persistItemStock(String itemId, int stock) {
      if (this.cache) {
         this.sqlBatch.addQuery(new ItemStockQuery(itemId, stock));
      } else {
         this.database.setItemStock(itemId, stock);
      }
   }

   public int getItemStock(String itemId) {
      return this.getItemStock(itemId, false, null, null);
   }

   public int getItemStock(String itemId, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex, UUID uniqueId) {
      return this.getGlobalStock(itemId, this.getCashedGlobalStock(itemId, useDisplayCache, pageIndex, uniqueId));
   }

   private int getGlobalStock(String itemId, int remainingStock) {
      if (remainingStock <= 0) {
         try {
            if (this.getLongLeftToRestock(itemId) <= 0L) {
               this.GLOBAL_RESTOCK_TIMER.remove(itemId);
               int globalStock = this.getGlobalStock(itemId);
               this.setItemStock(itemId, globalStock);
               SendMessage.logDebugMessage(Lang.RESTOCKED_GLOBAL_ITEM_STOCK.get().replace("%path%", itemId));
               return globalStock;
            } else {
               return -1;
            }
         } catch (NullPointerException exception) {
            try {
               this.restockGlobalItem(itemId);
               SendMessage.logDebugMessage(Lang.RESTOCKING_GLOBAL_ITEM_STOCK.get().replace("%path%", itemId));
               return -1;
            } catch (ParseException restockTimeException) {
               SendMessage.errorMessage("Could not get the global restock time of item '" + itemId + "', you need to specify a format like '00:05:00'(HH:mm:ss)");
               return -3;
            } catch (NullPointerException restockLookupException) {
               return -4;
            }
         }
      } else {
         return remainingStock;
      }
   }

   public void sellItems(ShopItem shopItem, UUID uniqueId, int quantity) {
      if (shopItem.getLimitedStockMode() == 2) {
         int newPlayerStock;
         synchronized (this.STOCK_LOCK) {
            newPlayerStock = Math.max(this.getCashedPlayerStock(shopItem.getItemPath(), uniqueId, false), 0) + Math.max(0, quantity);
            int playerCap = this.getPlayerStock(shopItem.getItemPath());
            if (playerCap > 0 && newPlayerStock > playerCap) {
               newPlayerStock = playerCap;
            }

            this.updateCachedPlayerStock(uniqueId, shopItem.getItemPath(), newPlayerStock);
            this.persistPlayerStock(uniqueId, shopItem.getItemPath(), newPlayerStock);
         }
      } else if (shopItem.getLimitedStockMode() == 1) {
         int newGlobalStock;
         synchronized (this.STOCK_LOCK) {
            newGlobalStock = Math.max(this.getCashedGlobalStock(shopItem.getItemPath(), false), 0) + Math.max(0, quantity);
            int globalCap = this.getGlobalStock(shopItem.getItemPath());
            if (globalCap > 0 && newGlobalStock > globalCap) {
               newGlobalStock = globalCap;
            }

            this.updateCachedGlobalStock(shopItem.getItemPath(), newGlobalStock);
            this.persistItemStock(shopItem.getItemPath(), newGlobalStock);
         }
      }
   }

   public void buyItems(ShopItem shopItem, UUID uniqueId, int quantity) {
      if (shopItem.getLimitedStockMode() == 2) {
         int updatedPlayerStock;
         synchronized (this.STOCK_LOCK) {
            updatedPlayerStock = this.getCashedPlayerStock(shopItem.getItemPath(), uniqueId, false) - quantity;
            this.updateCachedPlayerStock(uniqueId, shopItem.getItemPath(), updatedPlayerStock);
            this.persistPlayerStock(uniqueId, shopItem.getItemPath(), updatedPlayerStock);
         }
      } else if (shopItem.getLimitedStockMode() == 1) {
         int updatedGlobalStock;
         synchronized (this.STOCK_LOCK) {
            updatedGlobalStock = this.getCashedGlobalStock(shopItem.getItemPath(), false) - quantity;
            this.updateCachedGlobalStock(shopItem.getItemPath(), updatedGlobalStock);
            this.persistItemStock(shopItem.getItemPath(), updatedGlobalStock);
         }
      }
   }

   /**
    * Atomically checks and reserves up to {@code quantity} units. Returns the number actually
    * reserved (possibly 0), so a caller that lost a concurrent race can refund instead of
    * delivering goods the shop no longer has.
    */
   public int reserveStock(ShopItem shopItem, UUID uniqueId, int quantity) {
      if (quantity <= 0 || shopItem.getLimitedStockMode() == 0) {
         return Math.max(0, quantity);
      }

      int reserved = 0;
      if (shopItem.getLimitedStockMode() == 2) {
         synchronized (this.STOCK_LOCK) {
            int remaining = Math.max(this.getCashedPlayerStock(shopItem.getItemPath(), uniqueId, false), 0);
            reserved = Math.min(remaining, quantity);
            this.updateCachedPlayerStock(uniqueId, shopItem.getItemPath(), remaining - reserved);
            this.persistPlayerStock(uniqueId, shopItem.getItemPath(), remaining - reserved);
         }
      } else if (shopItem.getLimitedStockMode() == 1) {
         synchronized (this.STOCK_LOCK) {
            int remaining = Math.max(this.getCashedGlobalStock(shopItem.getItemPath(), false), 0);
            reserved = Math.min(remaining, quantity);
            this.updateCachedGlobalStock(shopItem.getItemPath(), remaining - reserved);
            this.persistItemStock(shopItem.getItemPath(), remaining - reserved);
         }
      }

      return reserved;
   }

   public int buyItemsSafe(ShopItem shopItem, UUID uniqueId, int quantity) {
      if (quantity < 0) {
         return 0;
      }

      if (shopItem.getLimitedStockMode() == 2) {
         synchronized (this.STOCK_LOCK) {
            int remaining = this.getCashedPlayerStock(shopItem.getItemPath(), uniqueId, false);
            quantity = Math.min(quantity, remaining);
            this.updateCachedPlayerStock(uniqueId, shopItem.getItemPath(), remaining - quantity);
            this.persistPlayerStock(uniqueId, shopItem.getItemPath(), remaining - quantity);
         }
      } else if (shopItem.getLimitedStockMode() == 1) {
         synchronized (this.STOCK_LOCK) {
            int remaining = this.getCashedGlobalStock(shopItem.getItemPath(), false);
            quantity = Math.min(quantity, remaining);
            this.updateCachedGlobalStock(shopItem.getItemPath(), remaining - quantity);
            this.persistItemStock(shopItem.getItemPath(), remaining - quantity);
         }
      }

      // Return the amount actually removed from stock. Unlimited mode (0) returns the request.
      return quantity;
   }

   public void resetItemStock(String section, String itemLoc, UUID playerId, int mode) {
      if (section != null && itemLoc != null) {
         if (mode == 2) {
            this.setPlayerStock(playerId, section + "." + itemLoc, this.getPlayerStock(section + "." + itemLoc));
            if (this.PLAYER_RESTOCK_TIMER.containsKey(section + "." + itemLoc)) {
               if (playerId == null) {
                  this.PLAYER_RESTOCK_TIMER.remove(section + "." + itemLoc);
               } else {
                  this.PLAYER_RESTOCK_TIMER.get(section + "." + itemLoc).remove(playerId);
               }
            }
         } else if (mode == 1) {
            this.setItemStock(section + "." + itemLoc, this.getGlobalStock(section + "." + itemLoc));
            this.GLOBAL_RESTOCK_TIMER.remove(section + "." + itemLoc);
         }
      } else {
         if (section == null) {
            if (mode == 2) {
               if (playerId != null) {
                  RemovePlayerStockQuery removePlayerStockQuery = new RemovePlayerStockQuery(playerId.toString(), null);
                  if (this.cache) {
                     this.sqlBatch.addQuery(removePlayerStockQuery);
                  } else {
                     this.database.executeQuery(SQLBatch.Type.STOCK, removePlayerStockQuery);
                  }

                  if (this.cache || this.plugin.displayCache) {
                     for (String key : this.CASHED_PLAYER_STOCK.keySet()) {
                        this.CASHED_PLAYER_STOCK.get(key).remove(playerId);
                     }
                  }

                  for (String restockKey : this.PLAYER_RESTOCK_TIMER.keySet()) {
                     this.PLAYER_RESTOCK_TIMER.get(restockKey).remove(playerId);
                  }
               } else {
                  ClearPlayerStockQuery clearPlayerStockQuery = new ClearPlayerStockQuery();
                  if (this.cache) {
                     this.sqlBatch.addQuery(clearPlayerStockQuery);
                  } else {
                     this.database.executeQuery(SQLBatch.Type.STOCK, clearPlayerStockQuery);
                  }

                  if (this.cache || this.plugin.displayCache) {
                     this.CASHED_PLAYER_STOCK.clear();
                  }

                  this.PLAYER_RESTOCK_TIMER.clear();
               }
            } else if (mode == 1) {
               ClearStockQuery clearStockQuery = new ClearStockQuery();
               if (this.cache) {
                  this.sqlBatch.addQuery(clearStockQuery);
               } else {
                  this.database.executeQuery(SQLBatch.Type.STOCK, clearStockQuery);
               }

               if (this.cache || this.plugin.displayCache) {
                  this.CASHED_GLOBAL_STOCK.clear();
               }

               this.GLOBAL_RESTOCK_TIMER.clear();
            }
         } else if (itemLoc == null) {
            if (mode == 2) {
               if (playerId != null) {
                  RemovePlayerStockQuery removePlayerStockQuery = new RemovePlayerStockQuery(playerId.toString(), section);
                  if (this.cache) {
                     this.sqlBatch.addQuery(removePlayerStockQuery);
                  } else {
                     this.database.executeQuery(SQLBatch.Type.STOCK, removePlayerStockQuery);
                  }

                  if (this.cache || this.plugin.displayCache) {
                     for (String storedItemPath : this.CASHED_PLAYER_STOCK.keySet()) {
                        if (storedItemPath.split("\\.")[0].equals(section)) {
                           this.CASHED_PLAYER_STOCK.get(storedItemPath).remove(playerId);
                        }
                     }
                  }

                  for (String restockKey : this.PLAYER_RESTOCK_TIMER.keySet()) {
                     if (restockKey.split("\\.")[0].equals(section)) {
                        this.PLAYER_RESTOCK_TIMER.get(restockKey).remove(playerId);
                     }
                  }
               } else {
                  RemovePlayerStocksQuery removePlayerStocksQuery = new RemovePlayerStocksQuery(section);
                  if (this.cache) {
                     this.sqlBatch.addQuery(removePlayerStocksQuery);
                  } else {
                     this.database.executeQuery(SQLBatch.Type.STOCK, removePlayerStocksQuery);
                  }

                  if (this.cache || this.plugin.displayCache) {
                     for (String storedItemPath : this.CASHED_PLAYER_STOCK.keySet()) {
                        if (storedItemPath.split("\\.")[0].equals(section)) {
                           this.CASHED_PLAYER_STOCK.get(storedItemPath).clear();
                        }
                     }
                  }

                  for (String restockKey : this.PLAYER_RESTOCK_TIMER.keySet()) {
                     if (restockKey.split("\\.")[0].equals(section)) {
                        this.PLAYER_RESTOCK_TIMER.get(restockKey).clear();
                     }
                  }
               }
            } else if (mode == 1) {
               RemoveStockQuery removeStockQuery = new RemoveStockQuery(section);
               if (this.cache) {
                  this.sqlBatch.addQuery(removeStockQuery);
               } else {
                  this.database.executeQuery(SQLBatch.Type.STOCK, removeStockQuery);
               }

               if (this.cache || this.plugin.displayCache) {
                  for (String storedItemPath : new ArrayList<>(this.CASHED_GLOBAL_STOCK.keySet())) {
                     if (storedItemPath.split("\\.")[0].equals(section)) {
                        this.CASHED_GLOBAL_STOCK.remove(storedItemPath);
                     }
                  }
               }

               for (String restockKey : new ArrayList<>(this.GLOBAL_RESTOCK_TIMER.keySet())) {
                  if (restockKey.split("\\.")[0].equals(section)) {
                     this.GLOBAL_RESTOCK_TIMER.remove(restockKey);
                  }
               }
            }
         }

         if (this.cache) {
            this.sqlBatch.saveLast();
         }
      }
   }

   /**
    * Adds {@code delta} to a player's remaining stock. A null player means every player that
    * already has a stock record for the item (existing rows/cache entries); players without a
    * record keep starting from the configured stock the next time they buy.
    */
   public int addPlayerStock(UUID playerId, String itemId, int delta) {
      synchronized (this.STOCK_LOCK) {
         if (playerId != null) {
            return this.addPlayerStockLocked(playerId, itemId, delta);
         }

         Set<UUID> players = new HashSet<>();
         Map<UUID, Integer> cached = this.CASHED_PLAYER_STOCK.get(itemId);
         if (cached != null) {
            players.addAll(cached.keySet());
         }

         try {
            Map<UUID, Integer> stored = this.database.getAllPlayerStocks().get(itemId);
            if (stored != null) {
               players.addAll(stored.keySet());
            }
         } catch (SQLException exception) {
            SendMessage.errorMessage("Failed to load player stock while adding stock for " + itemId);
         }

         int result = 0;
         for (UUID uniqueId : players) {
            result = this.addPlayerStockLocked(uniqueId, itemId, delta);
         }

         return result;
      }
   }

   private int addPlayerStockLocked(UUID playerId, String itemId, int delta) {
      int updated = this.getCashedPlayerStock(itemId, playerId, false) + delta;
      this.updateCachedPlayerStock(playerId, itemId, updated);
      this.persistPlayerStock(playerId, itemId, updated);
      return updated;
   }

   public int addItemStock(String itemId, int delta) {
      synchronized (this.STOCK_LOCK) {
         int updated = this.getCashedGlobalStock(itemId, false) + delta;
         this.updateCachedGlobalStock(itemId, updated);
         this.persistItemStock(itemId, updated);
         return updated;
      }
   }

   public void setItemStock(String itemId, UUID uniqueId, int mode, int resultingStock) {
      if (mode == 2) {
         this.setPlayerStock(uniqueId, itemId, resultingStock);
      } else if (mode == 1) {
         this.setItemStock(itemId, resultingStock);
      }

      if (resultingStock == 0) {
         this.restockItems(itemId, uniqueId, mode);
      }
   }

   public void restockItem(String itemId, int restockTime, long nextRunTime) {
      if (ConfigManager.getShop(itemId.split("\\.")[0]) == null) {
         return;
      }

      synchronized (this.STOCK_LOCK) {
         ScheduleManager.Item item = new ScheduleManager.Item(itemId, restockTime);
         this.restockSchedulers.put(item, nextRunTime);
         if (this.cache) {
            this.sqlBatch.addQuery(new RestockScheduleQuery(item, nextRunTime));
         }

         if (restockTime == 2) {
            int playerStock = this.getPlayerStock(itemId);
            this.setPlayerStock(null, itemId, playerStock);
         } else if (restockTime == 1) {
            int globalStock = this.getGlobalStock(itemId);
            this.setItemStock(itemId, globalStock);
         }
      }
   }

   private void restockItems(String itemPath, UUID uniqueId, int restockTime) {
      try {
         if (restockTime == 2) {
            if (uniqueId == null) {
               for (UUID playerId : this.CASHED_PLAYER_STOCK.get(itemPath).keySet()) {
                  this.restockPlayerItem(playerId, itemPath);
               }
            } else {
               this.restockPlayerItem(uniqueId, itemPath);
            }
         } else if (restockTime == 1) {
            this.restockGlobalItem(itemPath);
         }
      } catch (ParseException exception) {
         SendMessage.errorMessage("Could not get the restock time of item '" + itemPath + "', you need to specify a format like '00:05:00'(HH:mm:ss)");
      } catch (NullPointerException exception) {
      }
   }

   private void updateCachedPlayerStock(String itemId, UUID playerId, int stock) {
      if (playerId == null) {
         try {
            if (this.cache) {
               this.sqlBatch.addQuery(new UpdatePlayerStockQuery(itemId, stock));
            }

            this.CASHED_PLAYER_STOCK.get(itemId).replaceAll((key, ignoredValue) -> stock);
         } catch (NullPointerException exception) {
         }
      } else {
         if (this.cache) {
            this.sqlBatch.addQuery(new PlayerStockQuery(itemId, playerId.toString(), stock));
         }

         try {
            this.CASHED_PLAYER_STOCK.get(itemId).put(playerId, stock);
         } catch (NullPointerException exception) {
            Map<UUID, Integer> map = new ConcurrentHashMap<>();
            map.put(playerId, stock);
            this.CASHED_PLAYER_STOCK.put(itemId, map);
         }
      }
   }

   private int getCashedPlayerStock(String itemId, UUID uniqueId, boolean useDisplayCache) {
      return this.getCashedPlayerStock(itemId, uniqueId, useDisplayCache, null);
   }

   private int getCashedPlayerStock(String itemId, UUID uniqueId, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex) {
      if (this.cache || useDisplayCache && this.plugin.displayCache) {
         try {
            if (this.CASHED_PLAYER_STOCK.get(itemId).containsKey(uniqueId)) {
               return this.CASHED_PLAYER_STOCK.get(itemId).get(uniqueId);
            }
         } catch (NullPointerException exception) {
         }
      }

      if (useDisplayCache && pageIndex != null) {
         LimitedStockProvider.Snapshot snapshot = this.PAGE_STOCK_SNAPSHOT.get();
         if (snapshot == null || snapshot.pageIndex != pageIndex) {
            snapshot = this.loadPageStock(pageIndex, uniqueId);
         }

         if (snapshot.snapshot.containsKey(itemId)) {
            return snapshot.snapshot.get(itemId);
         }
      }

      try {
         // A player without a stored row has not bought anything yet, so their remaining
         // stock is the configured per-player limit rather than an exhausted 0.
         Integer stored = this.database.getPlayerStockAmount(uniqueId, itemId);
         return stored != null ? stored : this.getPlayerStock(itemId);
      } catch (SQLException exception) {
         if (exception.getMessage() != null) {
            SendMessage.errorMessage("Failed to read stored player stock for " + itemId + ": " + exception.getMessage());
         }

         // A real read failure must fail closed: never hand out a fresh stock from an error path.
         Map<UUID, Integer> stocks = this.CASHED_PLAYER_STOCK.get(itemId);
         return stocks != null && stocks.containsKey(uniqueId) ? stocks.get(uniqueId) : 0;
      }
   }

   private int getCashedGlobalStock(String itemId, boolean useDisplayCache) {
      return this.getCashedGlobalStock(itemId, useDisplayCache, null, null);
   }

   private int getCashedGlobalStock(String itemId, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex, UUID uniqueId) {
      if (this.cache || useDisplayCache && this.plugin.displayCache) {
         Integer cachedStock = this.CASHED_GLOBAL_STOCK.get(itemId);
         if (cachedStock != null) {
            return cachedStock;
         }
      }

      if (useDisplayCache && pageIndex != null) {
         LimitedStockProvider.Snapshot snapshot = this.PAGE_STOCK_SNAPSHOT.get();
         if (snapshot == null || snapshot.pageIndex != pageIndex) {
            snapshot = this.loadPageStock(pageIndex, uniqueId);
         }

         if (snapshot.snapshot.containsKey(itemId)) {
            return snapshot.snapshot.get(itemId);
         }
      }

      try {
         // A missing row means the global stock was never written (a newly added item or a
         // freshly cleared table), so the configured stock is the correct starting value.
         // A real read failure still fails closed below.
         Integer stored = this.database.getItemStock(itemId);
         return stored != null ? stored : this.getGlobalStock(itemId);
      } catch (SQLException exception) {
         if (exception.getMessage() != null) {
            SendMessage.errorMessage("Failed to read stored item stock for " + itemId + ": " + exception.getMessage());
         }

         Integer cachedStock = this.CASHED_GLOBAL_STOCK.get(itemId);
         return cachedStock != null ? cachedStock : 0;
      }
   }

   public int getItemStock(String itemId, UUID uniqueId) {
      int stock = this.itemStocks.get(itemId);
      if (stock == 2) {
         return this.getPlayerStock(uniqueId, itemId);
      } else {
         return stock == 1 ? this.getItemStock(itemId) : 123456789;
      }
   }

   public int getItemStock(ShopItem shopItem, UUID uniqueId, boolean checkRestock) {
      return this.getItemStock(shopItem, uniqueId, checkRestock, false, null);
   }

   public int getItemStock(ShopItem shopItem, UUID uniqueId, boolean checkRestock, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex) {
      if (shopItem.getLimitedStockMode() == 2) {
         return checkRestock
            ? this.getPlayerStock(uniqueId, shopItem.getItemPath(), useDisplayCache, pageIndex)
            : this.getCashedPlayerStock(shopItem.getItemPath(), uniqueId, useDisplayCache);
      } else if (shopItem.getLimitedStockMode() == 1) {
         return checkRestock
            ? this.getItemStock(shopItem.getItemPath(), useDisplayCache, pageIndex, uniqueId)
            : this.getCashedGlobalStock(shopItem.getItemPath(), useDisplayCache);
      } else {
         return 123456789;
      }
   }

   private void setPlayerStock(UUID playerId, String itemId, int stock) {
      if (this.cache || this.plugin.displayCache) {
         this.updateCachedPlayerStock(itemId, playerId, stock);
      }

      this.persistPlayerStock(playerId, itemId, stock);
   }

   private void persistPlayerStock(UUID playerId, String itemId, int stock) {
      // In cache mode updateCachedPlayerStock already enqueued the playerstock query and handles
      // the null-player default row; shared databases must be written synchronously instead.
      if (!this.cache) {
         if (playerId == null) {
            this.database.setPlayerStockAmount(itemId, stock);
         } else {
            this.database.setPlayerStockAmount(playerId, itemId, stock);
         }
      }
   }

   public int getPlayerStock(UUID playerId, String itemId) {
      return this.getPlayerStock(playerId, itemId, false, null);
   }

   public int getPlayerStock(UUID playerId, String itemId, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex) {
      return this.getPlayerStock(playerId, itemId, this.getCashedPlayerStock(itemId, playerId, useDisplayCache, pageIndex));
   }

   private int getPlayerStock(UUID playerId, String itemId, int stock) {
      if (stock <= 0) {
         try {
            if (this.getLongLeftToRestock(playerId, itemId) <= 0L) {
               this.PLAYER_RESTOCK_TIMER.get(itemId).remove(playerId);
               int playerStock = this.getPlayerStock(itemId);
               this.setPlayerStock(playerId, itemId, playerStock);
               SendMessage.logDebugMessage(Lang.RESTOCKED_PLAYER_ITEM_STOCK.get().replace("%path%", itemId).replace("%playerUUID%", String.valueOf(playerId)));
               return playerStock;
            } else {
               return -2;
            }
         } catch (NullPointerException exception) {
            try {
               this.restockPlayerItem(playerId, itemId);
               SendMessage.logDebugMessage(Lang.RESTOCKING_PLAYER_ITEM_STOCK.get().replace("%path%", itemId).replace("%playerUUID%", String.valueOf(playerId)));
               return -2;
            } catch (ParseException restockTimeException) {
               SendMessage.errorMessage("Could not get the player restock time of item '" + itemId + "', you need to specify a format like '00:05:00'(HH:mm:ss)");
               return -3;
            } catch (NullPointerException restockLookupException) {
               return -4;
            }
         }
      } else {
         return stock;
      }
   }

   private String getItemLoc(String itemId) {
      String[] pathParts = itemId.split("\\.", 2);
      return (this.plugin.getShopType(pathParts[0]) == ShopType.CATEGORY ? "pages." : "") + pathParts[1];
   }

   private static final class Snapshot {
      public final LoreFormatter.PageIndex pageIndex;
      public final Map<String, Integer> snapshot;

      private Snapshot(LoreFormatter.PageIndex pageIndex, Map<String, Integer> pages) {
         this.pageIndex = pageIndex;
         this.snapshot = pages;
      }
   }
}
