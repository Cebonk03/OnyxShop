package com.onyxshop.providers;

import com.google.common.collect.ImmutableMap;
import java.sql.SQLException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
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
import com.onyxshop.objects.jobs.RestockItemLimit;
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
 * Tracks per-player and global sell limits, including per-item restock schedules. The in-memory
 * limit maps are authoritative and persisted through the async {@link SQLBatch}; reads for menu
 * rendering can use a page snapshot instead of hitting the database per item.
 */
public class LimitedSellProvider {
   private final Map<String, Integer> itemModes = new HashMap<>();
   private volatile ConcurrentHashMap<String, Integer> CASHED_GLOBAL_LIMITS = new ConcurrentHashMap<>();
   private volatile ConcurrentHashMap<String, Map<UUID, Integer>> CASHED_PLAYER_LIMITS = new ConcurrentHashMap<>();
   private volatile ConcurrentHashMap<String, Long> GLOBAL_RESTOCK_TIMER = new ConcurrentHashMap<>();
   private volatile ConcurrentHashMap<String, Map<UUID, Long>> PLAYER_RESTOCK_TIMER = new ConcurrentHashMap<>();
   private final ThreadLocal<LimitedSellProvider.Snapshot> PAGE_LIMIT_SNAPSHOT = new ThreadLocal<>();
   private volatile ConcurrentHashMap<ScheduleManager.Item, Long> restockSchedulers = new ConcurrentHashMap<>();
   private final Object LIMIT_LOCK = new Object();
   private final Database database;
   private final OnyxShop plugin;
   private SQLBatch sqlBatch;
   private ScheduledTask saveTask;
   private final boolean cache;

   public LimitedSellProvider(OnyxShop plugin, Database database) {
      this.plugin = plugin;
      this.database = database;
      // See LimitedStockProvider: only SQLite keeps authoritative in-memory limits; shared
      // databases must read from and write to the database so servers observe each other.
      this.cache = database instanceof SQLite;
      this.sqlBatch = new SQLBatch(this.plugin, this.database, SQLBatch.Type.SELL_LIMIT);
      SendMessage.infoMessage(Lang.LOADING_LIMITED_SELL.get());
      this.loadLimitedSellModes();
      this.loadRestockTimes();
      this.loadItemLimits();
      this.startRestockTimers();
      if (this.cache) {
         this.saveTask = this.plugin.runTaskAsyncTimer(this.sqlBatch::saveLast, 600L, 600L);
      }

      this.reloadOriginals();
      this.plugin.sellLimits = true;
   }

   public void reload() {
      SendMessage.infoMessage(Lang.RELOADING_LIMITED_SELL.get());
      if (!this.itemModes.isEmpty()) {
         this.itemModes.clear();
      }

      this.loadLimitedSellModes();
      this.reloadOriginals();
      this.reloadRestockTimers();
   }

   private void startRestockTimers() {
      Map cachedSchedulers = this.getCachedSchedulers();
      int restockTime = this.loadRestockTimers(cachedSchedulers);
      if (restockTime != 0) {
         SendMessage.infoMessage("Completed loading " + restockTime + " sell limit restock cron schedulers");
      }
   }

   private void reloadRestockTimers() {
      // Rebuild from the current config. Reusing the old map kept Quartz jobs whose frequency
      // was removed (or whose mode changed) alive with stale job data, and re-persisted them.
      for (ScheduleManager.Item item : this.restockSchedulers.keySet()) {
         this.plugin.getScheduleManager().deleteJob(item.getItemPath() + "_JOB", "ONYX_RESTOCK_ITEM_LIMIT");
      }

      this.restockSchedulers = new ConcurrentHashMap<>();
      int restockTime = this.loadRestockTimers(this.restockSchedulers);
      if (restockTime != 0) {
         SendMessage.infoMessage("Successfully reloaded " + restockTime + " sell limit restock cron schedulers");
      }
   }

   private int loadRestockTimers(Map<ScheduleManager.Item, Long> restockTimes) {
      AtomicInteger counter = new AtomicInteger(0);
      this.itemModes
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
                              + " sell limit while cron schedule ended at "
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
                        + " sell limit with next schedule date at "
                        + date
                  );
                  counter.incrementAndGet();
               } catch (RuntimeException exception) {
                  Throwable cause = exception.getCause() != null ? exception.getCause() : exception;
                  SendMessage.warnMessage("Invalid cron expression format with reason: '" + cause.getMessage() + "'");
                  SendMessage.errorItemShops(itemId);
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
         frequencySpec = ConfigManager.getShop(item.section).getString(this.getItemLoc(item.getItemPath()) + ".auto-restock-player-sell-frequency");
         if (frequencySpec == null) {
            return null;
         }

         if (ConfigManager.getShop(item.section).getString(this.getItemLoc(item.getItemPath()) + ".auto-restock-player-sell") != null) {
            SendMessage.warnMessage("A item cannot have a restock timeframe aswell as a restock frequency, using frequency as default...");
            SendMessage.errorShops(item.section, item.path);
         }
      } else if (item.mode == 1) {
         frequencySpec = ConfigManager.getShop(item.section).getString(this.getItemLoc(item.getItemPath()) + ".auto-restock-global-sell-frequency");
         if (frequencySpec == null) {
            return null;
         }

         if (ConfigManager.getShop(item.section).getString(this.getItemLoc(item.getItemPath()) + ".auto-restock-global-sell") != null) {
            SendMessage.warnMessage("A item cannot have a restock timeframe aswell as a restock frequency, using frequency as default...");
            SendMessage.errorShops(item.section, item.path);
         }
      }

      JobDetail jobDetail = JobBuilder.newJob(RestockItemLimit.class)
         .setJobData(new JobDataMap(ImmutableMap.of("item", item.getItemPath(), "mode", item.mode)))
         .withIdentity(item.getItemPath() + "_JOB", "ONYX_RESTOCK_ITEM_LIMIT")
         .build();
      Trigger trigger = TriggerBuilder.newTrigger()
         .withIdentity(item.getItemPath() + "_TRIGGER", "ONYX_RESTOCK_ITEM_LIMIT")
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
         schedulerData = this.database.getSellLimitSchedulers();
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while getting item sell limit schedules from database");
         exception.printStackTrace();
      }

      return (Map<ScheduleManager.Item, Long>)schedulerData;
   }

   public int getSellLimitMode(String itemId) {
      return this.itemModes.get(itemId) != null ? this.itemModes.get(itemId) : 0;
   }

   private void loadLimitedSellModes() {
      for (String shopId : ConfigManager.getShops()) {
         for (String itemId : this.plugin.getConfigManager().getItemsRaw(shopId)) {
            if (!ConfigManager.getShop(shopId)
               .contains((this.plugin.getConfigManager().getShopType(shopId) == ShopType.ROTATING ? "pages." : "") + itemId + ".action")) {
               String itemPath = shopId + "." + itemId;
               if (ConfigManager.getShop(shopId).contains(this.getItemLoc(itemPath) + ".sell-limit-player")) {
                  this.itemModes.put(itemPath, 2);
               } else if (ConfigManager.getShop(shopId).contains(this.getItemLoc(itemPath) + ".sell-limit-global")) {
                  this.itemModes.put(itemPath, 1);
               }
            }
         }
      }
   }

   private void loadItemLimits() {
      this.refreshLimitCache();
   }

   public void reloadDisplayCache() {
      // On SQLite the in-memory maps are authoritative and are written through the async
      // batch writer; a database read can still miss queued decrements and restore spent limits.
      if (this.cache) {
         return;
      }

      this.refreshLimitCache();
   }

   private void refreshLimitCache() {
      Map<String, Integer> limits;
      Map<String, Map<UUID, Integer>> map;
      try {
         limits = this.database.getAllSellLimits();
         map = this.database.getAllPlayerSellLimits();
      } catch (SQLException exception) {
         SendMessage.errorMessage("Exception occurred while loading the sell limit display cache");
         SendMessage.errorMessage(exception.getClass().getName() + ": " + exception.getMessage());
         return;
      }

      this.itemModes.forEach((itemPath, mode) -> {
         if (mode == 2) {
            Map<UUID, Integer> playerLimitMap = new ConcurrentHashMap<>();

            for (Entry entry : map.getOrDefault(itemPath, Collections.emptyMap()).entrySet()) {
               playerLimitMap.put((UUID)entry.getKey(), this.getPlayerLimit((UUID)entry.getKey(), itemPath, (Integer)entry.getValue()));
            }

            this.CASHED_PLAYER_LIMITS.put(itemPath, playerLimitMap);
         } else if (mode == 1) {
            Integer globalLimit = (Integer)limits.get(itemPath);
            if (globalLimit == null) {
               globalLimit = this.getGlobalSellLimit(itemPath);
               this.setItemLimit(itemPath, globalLimit);
            }

            this.CASHED_GLOBAL_LIMITS.put(itemPath, this.getGlobalSellLimit(itemPath, globalLimit));
         }
      });
   }

   private void reloadOriginals() {
      try {
         Map originalLimits = this.database.getOriginalLimits();
         this.itemModes.forEach((itemPath, mode) -> {
            Integer storedSellLimit = (Integer)originalLimits.get(itemPath);
            if (storedSellLimit != null && storedSellLimit != 0) {
               if (mode == 2) {
                  int playerSellLimit = this.getPlayerSellLimit(itemPath);
                  if (storedSellLimit != playerSellLimit) {
                     SendMessage.logDebugMessage(Lang.PLAYER_SELL_LIMIT_CHANGE.get().replace("%path%", itemPath));
                     this.database.setOriginalLimit(itemPath, playerSellLimit);
                     this.database.setPlayerSellLimit(itemPath, playerSellLimit);
                     Map<UUID, Integer> cached = this.CASHED_PLAYER_LIMITS.get(itemPath);
                     if ((this.cache || this.plugin.displayCache) && cached != null) {
                        Map<UUID, Integer> updatedLimits = new ConcurrentHashMap<>();
                        cached.keySet().forEach(playerId -> updatedLimits.put(playerId, playerSellLimit));
                        this.CASHED_PLAYER_LIMITS.put(itemPath, updatedLimits);
                     }
                  }
               } else if (mode == 1) {
                  int globalSellLimit = this.getGlobalSellLimit(itemPath);
                  if (storedSellLimit != globalSellLimit) {
                     SendMessage.logDebugMessage(Lang.GLOBAL_SELL_LIMIT_CHANGE.get().replace("%path%", itemPath));
                     this.database.setOriginalLimit(itemPath, globalSellLimit);
                     this.database.setSellLimit(itemPath, globalSellLimit);
                     this.CASHED_GLOBAL_LIMITS.put(itemPath, globalSellLimit);
                  }
               }
            } else {
               this.database.setOriginalLimit(itemPath, mode == 2 ? this.getPlayerSellLimit(itemPath) : this.getGlobalSellLimit(itemPath));
            }
         });
      } catch (Exception exception) {
         SendMessage.warnMessage("Failed to check for sell limit updates:");
         exception.printStackTrace();
      }
   }

   private static ConcurrentHashMap<String, Map<UUID, Long>> copyRestockTimes(Map<String, Map<UUID, Long>> restockTimes) {
      ConcurrentHashMap<String, Map<UUID, Long>> copy = new ConcurrentHashMap<>();
      restockTimes.forEach((itemId, timers) -> copy.put(itemId, timers == null ? new ConcurrentHashMap<>() : new ConcurrentHashMap<>(timers)));
      return copy;
   }

   private void loadRestockTimes() {
      try {
         this.PLAYER_RESTOCK_TIMER = copyRestockTimes(this.database.getPlayerSellLimitRestockTimes());
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while loading the restock times for player sell limits");
         exception.printStackTrace();
      }

      try {
         this.GLOBAL_RESTOCK_TIMER = new ConcurrentHashMap<>(this.database.getSellLimitRestockTimes());
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while loading the restock times for global sell limits");
         exception.printStackTrace();
      }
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
         SendMessage.logDebugMessage("Saving item sell limits to database, please wait...");
         this.saveRestockTimes();
         this.saveSchedulers();
         SendMessage.logDebugMessage("Finished saving sell limits to database in " + (System.currentTimeMillis() - startTime) + "ms");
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
         this.database.setPlayerSellLimitRestockTimes(this.PLAYER_RESTOCK_TIMER);
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while saving the player item sell restock times");
         exception.printStackTrace();
      }

      try {
         this.database.setSellLimitRestockTimes(this.GLOBAL_RESTOCK_TIMER);
      } catch (SQLException exception) {
         SendMessage.errorMessage("Error occurred while saving the global item sell restock times");
         exception.printStackTrace();
      }
   }

   private void restockGlobalItem(String itemId) throws ParseException {
      long restockTime = TimeUtils.getTime(ConfigManager.getShop(itemId.split("\\.")[0]).getString(this.getItemLoc(itemId) + ".auto-restock-global-sell"))
         + System.currentTimeMillis();
      this.GLOBAL_RESTOCK_TIMER.put(itemId, restockTime);
      if (this.cache) {
         this.sqlBatch.addQuery(new GlobalRestockTimerQuery(itemId, restockTime));
      }
   }

   private void restockPlayerItem(UUID playerId, String itemId) throws ParseException {
      long restockTime = TimeUtils.getTime(ConfigManager.getShop(itemId.split("\\.")[0]).getString(this.getItemLoc(itemId) + ".auto-restock-player-sell"))
         + System.currentTimeMillis();
      if (this.PLAYER_RESTOCK_TIMER.containsKey(itemId)) {
         this.PLAYER_RESTOCK_TIMER.get(itemId).put(playerId, restockTime);
      } else {
         Map<UUID, Long> map = new ConcurrentHashMap<>();
         map.put(playerId, restockTime);
         this.PLAYER_RESTOCK_TIMER.put(itemId, map);
      }

      if (this.cache) {
         this.sqlBatch.addQuery(new PlayerRestockTimerQuery(itemId, playerId.toString(), restockTime));
      }
   }

   public void emptyCache() {
      this.PLAYER_RESTOCK_TIMER.clear();
      this.GLOBAL_RESTOCK_TIMER.clear();
   }

   private LimitedSellProvider.Snapshot loadPageLimit(LoreFormatter.PageIndex pageIndex, UUID uniqueId) {
      ArrayList globalItemIds = new ArrayList();
      ArrayList playerItemIds = new ArrayList();

      for (ShopItem shopItem : pageIndex.getItems()) {
         int limitedSellMode = shopItem.getLimitedSellMode();
         if (limitedSellMode == 1) {
            globalItemIds.add(shopItem.getItemPath());
         } else if (limitedSellMode == 2) {
            playerItemIds.add(shopItem.getItemPath());
         }
      }

      if (!globalItemIds.isEmpty() || !playerItemIds.isEmpty()) {
         try {
            HashMap limitsByItem = new HashMap();
            if (!globalItemIds.isEmpty()) {
               limitsByItem.putAll(this.database.getSellLimits(globalItemIds));
            }

            if (!playerItemIds.isEmpty()) {
               limitsByItem.putAll(this.database.getPlayerSellLimitAmounts(playerItemIds, uniqueId));
            }

            LimitedSellProvider.Snapshot snapshot = new LimitedSellProvider.Snapshot(pageIndex, limitsByItem);
            this.PAGE_LIMIT_SNAPSHOT.set(snapshot);
            return snapshot;
         } catch (SQLException exception) {
            SendMessage.errorMessage("Failed to batch load sell limits for a shop page");
            exception.printStackTrace();
         }
      }

      return new LimitedSellProvider.Snapshot(pageIndex, Collections.EMPTY_MAP);
   }

   private long getLongLeftToRestock(String itemId) {
      return this.restockSchedulers.getOrDefault(new ScheduleManager.Item(itemId, 1), this.GLOBAL_RESTOCK_TIMER.get(itemId)) - System.currentTimeMillis();
   }

   public String getTimeLeftToRestock(String itemId) {
      return TimeUtils.getReadableTime(this.getLongLeftToRestock(itemId));
   }

   private long getLongLeftToRestock(UUID uniqueId, String itemId) {
      return this.PLAYER_RESTOCK_TIMER.containsKey(itemId)
         ? this.PLAYER_RESTOCK_TIMER.get(itemId).get(uniqueId) - System.currentTimeMillis()
         : this.restockSchedulers.get(new ScheduleManager.Item(itemId, 2)) - System.currentTimeMillis();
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

   private int getGlobalSellLimit(String itemId) {
      return ConfigManager.getShop(itemId.split("\\.")[0]).getInt(this.getItemLoc(itemId) + ".sell-limit-global", 0);
   }

   public int getPlayerSellLimit(String itemId) {
      return ConfigManager.getShop(itemId.split("\\.")[0]).getInt(this.getItemLoc(itemId) + ".sell-limit-player", 0);
   }

   private void setItemLimit(String itemId, int limit) {
      if (this.cache || this.plugin.displayCache) {
         this.CASHED_GLOBAL_LIMITS.put(itemId, limit);
      }

      if (this.cache) {
         this.sqlBatch.addQuery(new ItemStockQuery(itemId, limit));
      } else {
         this.database.setSellLimit(itemId, limit);
      }
   }

   public int getSellLimit(String itemId) {
      return this.getSellLimit(itemId, false, null, null);
   }

   public int getSellLimit(String itemId, boolean useDisplayCache) {
      return this.getSellLimit(itemId, useDisplayCache, null, null);
   }

   public int getSellLimit(String itemId, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex, UUID uniqueId) {
      return this.getGlobalSellLimit(itemId, this.getCashedGlobalLimit(itemId, useDisplayCache, pageIndex, uniqueId));
   }

   private int getGlobalSellLimit(String itemId, int limit) {
      if (limit <= 0) {
         try {
            if (this.getLongLeftToRestock(itemId) <= 0L) {
               this.GLOBAL_RESTOCK_TIMER.remove(itemId);
               int globalSellLimit = this.getGlobalSellLimit(itemId);
               this.setItemLimit(itemId, globalSellLimit);
               SendMessage.logDebugMessage(Lang.RESTOCKED_GLOBAL_SELL_LIMIT.get().replace("%path%", itemId));
               return globalSellLimit;
            } else {
               return -1;
            }
         } catch (NullPointerException exception) {
            try {
               this.restockGlobalItem(itemId);
               SendMessage.logDebugMessage(Lang.RESTOCKING_GLOBAL_SELL_LIMIT.get().replace("%path%", itemId));
               return -1;
            } catch (ParseException restockTimeException) {
               SendMessage.errorMessage(
                  "Invalid time format for global sell restock time of item '" + itemId + "', you need to specify a format like '00:05:00'(HH:mm:ss)"
               );
               return -3;
            } catch (NullPointerException restockLookupException) {
               return -4;
            }
         }
      } else {
         return limit;
      }
   }

   public void setLimit(ShopItem shopItem, UUID uniqueId, int limit) {
      if (shopItem.getLimitedSellMode() == 2) {
         this.setPlayerLimit(uniqueId, shopItem.getItemPath(), limit);
      } else if (shopItem.getLimitedSellMode() == 1) {
         this.setItemLimit(shopItem.getItemPath(), limit);
      }

      if (limit == 0) {
         this.restockItems(shopItem, uniqueId);
      }
   }

   public void restockItem(String itemId, int restockTime, long nextRunTime) {
      if (ConfigManager.getShop(itemId.split("\\.")[0]) == null) {
         return;
      }

      ScheduleManager.Item item = new ScheduleManager.Item(itemId, restockTime);
      this.restockSchedulers.put(item, nextRunTime);
      if (this.cache) {
         this.sqlBatch.addQuery(new RestockScheduleQuery(item, nextRunTime));
      }

      if (restockTime == 2) {
         int playerSellLimit = this.getPlayerSellLimit(itemId);
         this.setPlayerLimit(null, itemId, playerSellLimit);
      } else if (restockTime == 1) {
         int globalSellLimit = this.getGlobalSellLimit(itemId);
         this.setItemLimit(itemId, globalSellLimit);
      }
   }

   private void restockItems(ShopItem shopItem, UUID uniqueId) {
      try {
         if (shopItem.getLimitedSellMode() == 2) {
            if (uniqueId == null) {
               for (UUID playerId : this.CASHED_PLAYER_LIMITS.get(shopItem.getItemPath()).keySet()) {
                  this.restockPlayerItem(playerId, shopItem.getItemPath());
               }
            } else {
               this.restockPlayerItem(uniqueId, shopItem.getItemPath());
            }
         } else if (shopItem.getLimitedSellMode() == 1) {
            this.restockGlobalItem(shopItem.getItemPath());
         }
      } catch (ParseException exception) {
         SendMessage.errorMessage("Could not get the restock time of item '" + shopItem.getItemPath() + "', you need to specify a format like '00:05:00'(HH:mm:ss)");
      } catch (NullPointerException exception) {
      }
   }

   public Object getSellLock() {
      return this.LIMIT_LOCK;
   }

   /**
    * Deducts {@code value} from the player's (or global) sell limit.
    *
    * @param refreshLimit re-read the limit after deducting so an expired restock is applied
    */
   public void sellItems(ShopItem shopItem, UUID uniqueId, int quantity, boolean refreshLimit) {
      if (quantity < 0) {
         return;
      }

      synchronized (this.LIMIT_LOCK) {
         if (shopItem.getLimitedSellMode() == 2) {
            this.setPlayerLimit(uniqueId, shopItem.getItemPath(), Math.max(0, this.getCashedPlayerLimit(shopItem.getItemPath(), uniqueId, false) - quantity));
            if (refreshLimit) {
               this.getPlayerLimit(uniqueId, shopItem.getItemPath());
            }
         } else if (shopItem.getLimitedSellMode() == 1) {
            this.setItemLimit(shopItem.getItemPath(), Math.max(0, this.getCashedGlobalLimit(shopItem.getItemPath(), false) - quantity));
            if (refreshLimit) {
               this.getSellLimit(shopItem.getItemPath());
            }
         }
      }
   }

   public int sellItemsSafe(ShopItem shopItem, UUID uniqueId, int quantity, boolean refreshLimit) {
      if (quantity < 0) {
         return 0;
      }

      synchronized (this.LIMIT_LOCK) {
         if (shopItem.getLimitedSellMode() == 2) {
            int remaining = this.getCashedPlayerLimit(shopItem.getItemPath(), uniqueId, false);
            quantity = Math.min(quantity, remaining);
            this.setPlayerLimit(uniqueId, shopItem.getItemPath(), remaining - quantity);
            if (refreshLimit) {
               this.getPlayerLimit(uniqueId, shopItem.getItemPath());
            }
         } else if (shopItem.getLimitedSellMode() == 1) {
            int remaining = this.getCashedGlobalLimit(shopItem.getItemPath(), false);
            quantity = Math.min(quantity, remaining);
            this.setItemLimit(shopItem.getItemPath(), remaining - quantity);
            if (refreshLimit) {
               this.getSellLimit(shopItem.getItemPath());
            }
         }
      }

      // Return the amount actually charged to the limit. Unlimited mode (0) returns the request.
      return quantity;
   }

   public void resetItemLinit(String sectionId, String itemPath, UUID uniqueId, int mode) {
      if (sectionId != null && itemPath != null) {
         if (mode == 2) {
            this.setPlayerLimit(uniqueId, sectionId + "." + itemPath, this.getPlayerSellLimit(sectionId + "." + itemPath));
            if (this.PLAYER_RESTOCK_TIMER.containsKey(sectionId + "." + itemPath)) {
               if (uniqueId == null) {
                  this.PLAYER_RESTOCK_TIMER.remove(sectionId + "." + itemPath);
               } else {
                  this.PLAYER_RESTOCK_TIMER.get(sectionId + "." + itemPath).remove(uniqueId);
               }
            }
         } else if (mode == 1) {
            this.setItemLimit(sectionId + "." + itemPath, this.getGlobalSellLimit(sectionId + "." + itemPath));
            this.GLOBAL_RESTOCK_TIMER.remove(sectionId + "." + itemPath);
         }
      } else {
         if (sectionId == null) {
            if (mode == 2) {
               if (uniqueId != null) {
                  RemovePlayerStockQuery removePlayerStockQuery = new RemovePlayerStockQuery(uniqueId.toString(), null);
                  if (this.cache) {
                     this.sqlBatch.addQuery(removePlayerStockQuery);
                  } else {
                     this.database.executeQuery(SQLBatch.Type.SELL_LIMIT, removePlayerStockQuery);
                  }

                  if (this.cache || this.plugin.displayCache) {
                     for (String key : this.CASHED_PLAYER_LIMITS.keySet()) {
                        this.CASHED_PLAYER_LIMITS.get(key).remove(uniqueId);
                     }
                  }

                  for (String restockKey : this.PLAYER_RESTOCK_TIMER.keySet()) {
                     this.PLAYER_RESTOCK_TIMER.get(restockKey).remove(uniqueId);
                  }
               } else {
                  ClearPlayerStockQuery clearPlayerStockQuery = new ClearPlayerStockQuery();
                  if (this.cache) {
                     this.sqlBatch.addQuery(clearPlayerStockQuery);
                  } else {
                     this.database.executeQuery(SQLBatch.Type.SELL_LIMIT, clearPlayerStockQuery);
                  }

                  if (this.cache || this.plugin.displayCache) {
                     this.CASHED_PLAYER_LIMITS.clear();
                  }

                  this.PLAYER_RESTOCK_TIMER.clear();
               }
            } else if (mode == 1) {
               ClearStockQuery clearStockQuery = new ClearStockQuery();
               if (this.cache) {
                  this.sqlBatch.addQuery(clearStockQuery);
               } else {
                  this.database.executeQuery(SQLBatch.Type.SELL_LIMIT, clearStockQuery);
               }

               if (this.cache || this.plugin.displayCache) {
                  this.CASHED_GLOBAL_LIMITS.clear();
               }

               this.GLOBAL_RESTOCK_TIMER.clear();
            }
         } else if (itemPath == null) {
            if (mode == 2) {
               if (uniqueId != null) {
                  RemovePlayerStockQuery removePlayerStockQuery = new RemovePlayerStockQuery(uniqueId.toString(), sectionId);
                  if (this.cache) {
                     this.sqlBatch.addQuery(removePlayerStockQuery);
                  } else {
                     this.database.executeQuery(SQLBatch.Type.SELL_LIMIT, removePlayerStockQuery);
                  }

                  if (this.cache || this.plugin.displayCache) {
                     for (String key : this.CASHED_PLAYER_LIMITS.keySet()) {
                        if (key.split("\\.")[0].equals(sectionId)) {
                           this.CASHED_PLAYER_LIMITS.get(key).remove(uniqueId);
                        }
                     }
                  }

                  for (String restockKey : this.PLAYER_RESTOCK_TIMER.keySet()) {
                     if (restockKey.split("\\.")[0].equals(sectionId)) {
                        this.PLAYER_RESTOCK_TIMER.get(restockKey).remove(uniqueId);
                     }
                  }
               } else {
                  RemovePlayerStocksQuery removePlayerStocksQuery = new RemovePlayerStocksQuery(sectionId);
                  if (this.cache) {
                     this.sqlBatch.addQuery(removePlayerStocksQuery);
                  } else {
                     this.database.executeQuery(SQLBatch.Type.SELL_LIMIT, removePlayerStocksQuery);
                  }

                  if (this.cache || this.plugin.displayCache) {
                     for (String key : this.CASHED_PLAYER_LIMITS.keySet()) {
                        if (key.split("\\.")[0].equals(sectionId)) {
                           this.CASHED_PLAYER_LIMITS.get(key).clear();
                        }
                     }
                  }

                  for (String restockKey : this.PLAYER_RESTOCK_TIMER.keySet()) {
                     if (restockKey.split("\\.")[0].equals(sectionId)) {
                        this.PLAYER_RESTOCK_TIMER.get(restockKey).clear();
                     }
                  }
               }
            } else if (mode == 1) {
               RemoveStockQuery removeStockQuery = new RemoveStockQuery(sectionId);
               if (this.cache) {
                  this.sqlBatch.addQuery(removeStockQuery);
               } else {
                  this.database.executeQuery(SQLBatch.Type.SELL_LIMIT, removeStockQuery);
               }

               if (this.cache || this.plugin.displayCache) {
                  for (String key : new ArrayList<>(this.CASHED_GLOBAL_LIMITS.keySet())) {
                     if (key.split("\\.")[0].equals(sectionId)) {
                        this.CASHED_GLOBAL_LIMITS.remove(key);
                     }
                  }
               }

               for (String restockKey : new ArrayList<>(this.GLOBAL_RESTOCK_TIMER.keySet())) {
                  if (restockKey.split("\\.")[0].equals(sectionId)) {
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

   private void updateCachedPlayerLimit(String itemId, UUID uniqueId, int limit) {
      if (uniqueId == null) {
         if (this.cache) {
            this.sqlBatch.addQuery(new UpdatePlayerStockQuery(itemId, limit));
         }

         try {
            this.CASHED_PLAYER_LIMITS.get(itemId).replaceAll((key, ignoredValue) -> limit);
         } catch (NullPointerException exception) {
         }
      } else {
         if (this.cache) {
            this.sqlBatch.addQuery(new PlayerStockQuery(itemId, uniqueId.toString(), limit));
         }

         try {
            this.CASHED_PLAYER_LIMITS.get(itemId).put(uniqueId, limit);
         } catch (NullPointerException exception) {
            Map<UUID, Integer> map = new ConcurrentHashMap<>();
            map.put(uniqueId, limit);
            this.CASHED_PLAYER_LIMITS.put(itemId, map);
         }
      }
   }

   private int getCashedPlayerLimit(String itemId, UUID uniqueId, boolean useDisplayCache) {
      return this.getCashedPlayerLimit(itemId, uniqueId, useDisplayCache, null);
   }

   private int getCashedPlayerLimit(String itemId, UUID uniqueId, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex) {
      if (this.cache || useDisplayCache && this.plugin.displayCache) {
         try {
            if (this.CASHED_PLAYER_LIMITS.get(itemId).containsKey(uniqueId)) {
               return this.CASHED_PLAYER_LIMITS.get(itemId).get(uniqueId);
            }
         } catch (NullPointerException exception) {
         }
      }

      if (useDisplayCache && pageIndex != null) {
         LimitedSellProvider.Snapshot snapshot = this.PAGE_LIMIT_SNAPSHOT.get();
         if (snapshot == null || snapshot.pageIndex != pageIndex) {
            snapshot = this.loadPageLimit(pageIndex, uniqueId);
         }

         if (snapshot.snapshot.containsKey(itemId)) {
            return snapshot.snapshot.get(itemId);
         }
      }

      try {
         // A missing row is the normal state for a first-time seller: their remaining limit
         // is the configured one. It must not be confused with an exhausted limit (0), which
         // is what routed new players into the restock sentinel and blocked their first sale.
         Integer stored = this.database.getPlayerSellLimit(uniqueId, itemId);
         return stored != null ? stored : this.getPlayerSellLimit(itemId);
      } catch (SQLException exception) {
         if (exception.getMessage() != null) {
            SendMessage.errorMessage("Failed to read stored player sell limit for " + itemId + ": " + exception.getMessage());
         }

         // A real read failure must fail closed: never hand out a fresh limit from an error path.
         Map<UUID, Integer> limits = this.CASHED_PLAYER_LIMITS.get(itemId);
         return limits != null && limits.containsKey(uniqueId) ? limits.get(uniqueId) : 0;
      }
   }

   private int getCashedGlobalLimit(String itemId, boolean useDisplayCache) {
      return this.getCashedGlobalLimit(itemId, useDisplayCache, null, null);
   }

   private int getCashedGlobalLimit(String itemId, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex, UUID uniqueId) {
      if (this.cache || useDisplayCache && this.plugin.displayCache) {
         Integer limit = this.CASHED_GLOBAL_LIMITS.get(itemId);
         if (limit != null) {
            return limit;
         }
      }

      if (useDisplayCache && pageIndex != null) {
         LimitedSellProvider.Snapshot snapshot = this.PAGE_LIMIT_SNAPSHOT.get();
         if (snapshot == null || snapshot.pageIndex != pageIndex) {
            snapshot = this.loadPageLimit(pageIndex, uniqueId);
         }

         if (snapshot.snapshot.containsKey(itemId)) {
            return snapshot.snapshot.get(itemId);
         }
      }

      try {
         // A missing row means the global limit was never written (a newly added item or a
         // freshly cleared table), so the configured limit is the correct starting value.
         // A real read failure still fails closed below.
         Integer stored = this.database.getSellLimit(itemId);
         return stored != null ? stored : this.getGlobalSellLimit(itemId);
      } catch (SQLException exception) {
         if (exception.getMessage() != null) {
            SendMessage.errorMessage("Failed to read stored global sell limit for " + itemId + ": " + exception.getMessage());
         }

         Integer cachedLimit = this.CASHED_GLOBAL_LIMITS.get(itemId);
         return cachedLimit != null ? cachedLimit : 0;
      }
   }

   public Translatable getStockLore(ShopItem shopItem, Player player, int stock) {
      int limit = Math.min(stock, this.getItemLimit(shopItem, player.getUniqueId(), true));
      if (limit >= 0) {
         return Lang.CURRENT_SELL_LIMIT.get(player).replace("%limit%", String.valueOf(limit));
      } else if (limit == -1) {
         return Lang.RESTOCKING_SELL_LIMIT.get(player).replace("%time%", this.getTimeLeftToRestock(shopItem.getItemPath()));
      } else if (limit == -2) {
         return Lang.RESTOCKING_SELL_LIMIT.get(player).replace("%time%", this.getTimeLeftToRestock(player.getUniqueId(), shopItem.getItemPath()));
      } else {
         return limit != -3 && limit != -4 ? SendMessage.fromConfig("∞") : Lang.REACHED_SELL_LIMIT.get(player);
      }
   }

   /**
    * Resolves the remaining sell limit for one item.
    *
    * @param checkRestock run the restock check (may reset an expired limit) instead of reading
    *                     the raw cached value
    * @return the remaining limit, or one of the negative sentinels consumed by
    *         {@link #getStockLore}: {@code -1}/{@code -2} restocking, {@code -3}/{@code -4}
    *         configuration errors
    */
   public int getItemLimit(ShopItem shopItem, UUID uniqueId, boolean checkRestock) {
      return this.getItemLimit(shopItem, uniqueId, checkRestock, false, null);
   }

   /**
    * Resolves the remaining sell limit, optionally through the page display-cache snapshot.
    *
    * @param useDisplayCache read through the page display-cache snapshot when the cache is on
    * @param pageIndex the rendered page whose snapshot should be used, or {@code null} for a
    *                  direct database read
    */
   public int getItemLimit(ShopItem shopItem, UUID uniqueId, boolean checkRestock, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex) {
      if (shopItem.getLimitedSellMode() == 2) {
         return checkRestock
            ? this.getPlayerLimit(uniqueId, shopItem.getItemPath(), useDisplayCache, pageIndex)
            : this.getCashedPlayerLimit(shopItem.getItemPath(), uniqueId, useDisplayCache);
      } else if (shopItem.getLimitedSellMode() == 1) {
         return checkRestock
            ? this.getSellLimit(shopItem.getItemPath(), useDisplayCache, pageIndex, uniqueId)
            : this.getCashedGlobalLimit(shopItem.getItemPath(), useDisplayCache);
      } else {
         return 123456789;
      }
   }

   private void setPlayerLimit(UUID playerId, String itemPath, int limit) {
      // updateCachedPlayerLimit already enqueues the correct playerstock/sellLimits query in
      // cache mode; shared databases must be written synchronously so other servers see it.
      this.updateCachedPlayerLimit(itemPath, playerId, limit);
      if (!this.cache) {
         if (playerId == null) {
            this.database.setPlayerSellLimit(itemPath, limit);
         } else {
            this.database.setPlayerSellLimit(playerId, itemPath, limit);
         }
      }
   }

   public int getPlayerLimit(UUID playerId, String itemPath) {
      return this.getPlayerLimit(playerId, itemPath, false, null);
   }

   public int getPlayerLimit(UUID playerId, String itemPath, boolean useDisplayCache, LoreFormatter.PageIndex pageIndex) {
      return this.getPlayerLimit(playerId, itemPath, this.getCashedPlayerLimit(itemPath, playerId, useDisplayCache, pageIndex));
   }

   private int getPlayerLimit(UUID playerId, String itemPath, int limit) {
      if (limit <= 0) {
         try {
            if (this.getLongLeftToRestock(playerId, itemPath) <= 0L) {
               this.PLAYER_RESTOCK_TIMER.get(itemPath).remove(playerId);
               int playerSellLimit = this.getPlayerSellLimit(itemPath);
               this.setPlayerLimit(playerId, itemPath, playerSellLimit);
               SendMessage.logDebugMessage(Lang.RESTOCKED_PLAYER_SELL_LIMIT.get().replace("%path%", itemPath).replace("%playerUUID%", String.valueOf(playerId)));
               return playerSellLimit;
            } else {
               return -2;
            }
         } catch (NullPointerException exception) {
            try {
               this.restockPlayerItem(playerId, itemPath);
               SendMessage.logDebugMessage(Lang.RESTOCKING_PLAYER_SELL_LIMIT.get().replace("%path%", itemPath).replace("%playerUUID%", String.valueOf(playerId)));
               return -2;
            } catch (ParseException restockTimeException) {
               SendMessage.errorMessage(
                  "Invalid time format for player sell restock time of item '" + itemPath + "', you need to specify a format like '00:05:00'(HH:mm:ss)"
               );
               return -3;
            } catch (NullPointerException restockLookupException) {
               return -4;
            }
         }
      } else {
         return limit;
      }
   }

   private String getItemLoc(String itemId) {
      String[] pathParts = itemId.split("\\.", 2);
      return (this.plugin.getShopType(pathParts[0]) == ShopType.CATEGORY ? "pages." : "") + pathParts[1];
   }

   /**
    * Per-page sell-limit snapshot, cached in a {@link ThreadLocal} for the duration of one render.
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
