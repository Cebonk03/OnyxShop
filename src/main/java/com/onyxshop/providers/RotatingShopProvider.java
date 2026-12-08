package com.onyxshop.providers;

import java.sql.SQLException;
import java.text.ParseException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.Database;
import com.onyxshop.database.types.MySQL;
import com.onyxshop.database.types.PostgreSQL;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.ScheduleCache;
import com.onyxshop.files.Translatable;
import com.onyxshop.files.config.Config;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.RotateHistory;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.ShopPageItems;
import com.onyxshop.objects.shops.types.RotatingShop;
import com.onyxshop.objects.titles.ShopTitle;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.SimplePair;
import com.onyxshop.util.SortOrder;
import com.onyxshop.util.TimeUtils;
import com.onyxshop.util.exceptions.ShopLoadException;
import com.onyxshop.util.scheduler.ScheduledTask;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

/**
 * Rotating shop implementation: fills pages with a randomised selection of items and rotates them
 * on an interval, cron frequency or an external database sync. Rotation state and pending timers
 * are persisted through {@link ScheduleCache}.
 */
public class RotatingShopProvider extends RotatingShop {
   private final Map<Integer, ShopPageItems> shopPages = new HashMap<>();
   private final Map<Integer, List<Integer>> displaySlots;
   private final Random random = new Random();
   private final RotatingShopProvider.RotationTask task;
   private final int totalSlots;
   private final List<RotatingShopProvider.Item> displayChances;
   private final RotateHistory history;
   private final List<String> pages;
   private volatile List<String> currentItems;
   private boolean repeatedRotation;
   private boolean canDuplicate = false;
   private boolean broadcast;

   public RotatingShopProvider(OnyxShop plugin, String shopId) throws ShopLoadException {
      super(plugin, shopId);
      super.setProvider(this);
      this.pages = this.initPages();
      this.displaySlots = this.getDisplaySlots();
      this.totalSlots = this.displaySlots.values().stream().mapToInt(List::size).sum();
      this.history = new RotateHistory(
         RotateHistory.getRequiredRotations(this.getDisplayItems().size(), this.totalSlots)
      );
      this.repeatedRotation = ConfigManager.getShop(this.getSection()).getBoolean("rotating-shop-settings.can-repeat", true);
      this.broadcast = ConfigManager.getShop(this.getSection()).getBoolean("rotating-shop-settings.broadcast", true);
      this.displayChances = this.getDisplayChances();
      if (this.totalSlots > this.getShopItems().size()) {
         SendMessage.warnMessage("RotatingShop " + this.getSection() + " has more display slots than there are shop items, disabling item chances...");
         this.repeatedRotation = false;
         this.canDuplicate = true;
      }

      try {
         this.task = new RotatingShopProvider.RotationTask();
         if (this.task.schedule instanceof RotatingShopProvider.ScheduleTypeInterval) {
            SendMessage.infoMessage(
               Lang.ENABLED_ROTATING_SHOP
                  .get()
                  .replace("%shop%", this.getSection())
                  .replace("%interval%", ConfigManager.getShop(this.getSection()).getString("rotating-shop-settings.interval"))
            );
         } else if (this.task.schedule instanceof RotatingShopProvider.ScheduleTypeFrequency) {
            SendMessage.infoMessage(
               Lang.ENABLED_ROTATING_SHOP_FREQUENCY
                  .get()
                  .replace("%shop%", this.getSection())
                  .replace("%frequency%", ConfigManager.getShop(this.getSection()).getString("rotating-shop-settings.frequency"))
                  .replace("%nextRotation%", Date.from(Instant.ofEpochMilli(this.task.schedule.getNextRotation())).toString())
            );
         } else if (this.task.schedule instanceof RotatingShopProvider.ScheduleTypeDatabaseSync) {
            SendMessage.infoMessage(Lang.ENABLED_ROTATING_SHOP_SYNC.get().replace("%shop%", this.getSection()));
         }
      } catch (IndexOutOfBoundsException exception) {
         throw new ShopLoadException(
            "Failed to load next rotation for shop %shop%, there are more display slots than there are shop items".replace("%shop%", this.getSection())
         );
      }
   }

   public List<String> getCurrentItems() {
      return this.currentItems;
   }

   public ShopPageItems getPage(int page) {
      return this.shopPages.get(page);
   }

   public int getPageSize() {
      return this.pages.size();
   }

   @Override
   public int getPageForShopItem(String shopId) {
      int page = 1;

      for (ShopPageItems shopPageItems : this.shopPages.values()) {
         if (shopPageItems.getItemOrder().contains(shopId)) {
            return page;
         }

         page++;
      }

      return 1;
   }

   @Override
   public List<ShopItem> getPageItems(int page) {
      return this.shopPages
         .get(page)
         .getItemOrder()
         .stream()
         .filter(Objects::nonNull)
         .map(element -> this.getDisplayItem(this.getSection() + "." + element))
         .filter(element -> element instanceof ShopItem)
         .map(element -> (ShopItem)element)
         .collect(Collectors.toList());
   }

   @Override
   public void stopCurrent() {
      this.task.end();
   }

   @Override
   public String getNextRotation() {
      return TimeUtils.getReadableTime(this.task.schedule.getNextRotation() - System.currentTimeMillis());
   }

   public void loadNextRotation(boolean quiet) {
      if (this.task.schedule instanceof RotatingShopProvider.ScheduleTypeDatabaseSync) {
         SendMessage.warnMessage(Lang.ROTATING_SHOP_FORCE_ROTATE_BLOCKED.get().replace("%shop%", this.getSection()));
      } else {
         try {
            if (!quiet) {
               SendMessage.logDebugMessage(Lang.LOADING_NEXT_ROTATION.get().replace("%shop%", this.getSection()));
            }

            if (this.currentItems != null) {
               this.processItems(false);
            }

            if (this.plugin.rotatingShops && !this.pages.isEmpty()) {
               this.loadPages();
            } else {
               this.shopPages.put(1, new ShopPageItems(this.getSection()));
            }

            this.processItems(true);
            this.task.rotate();
            this.reopen();
            Database database = this.plugin.getProviderManager().getDatabase();
            if (database instanceof MySQL || database instanceof PostgreSQL) {
               database.setRotatingShopItems(this.getSection(), this.currentItems, this.task.schedule.getNextRotation());
            }

            if (!quiet && this.broadcast) {
               SendMessage.broadcastMessage(
                  Lang.NEW_ITEMS_GLOBAL_MESSAGE
                     .get()
                     .replace("%shop%", this.getSection())
                     .replace("%shopName%", this.getShopName())
                     .replace("%interval%", this.getNextRotation())
               );
            }
         } catch (NullPointerException exception) {
            SendMessage.warnMessage(Lang.FAILED_LOADING_NEXT_ROTATION.get().replace("%shop%", this.getSection()));
            exception.printStackTrace();
         }
      }
   }

   private String getShopName() {
      return ChatUtil.formatColors(
         ConfigManager.getShop(this.getSection())
            .getString("item.name", ConfigManager.getShop(this.getSection()).getString("item.displayname", this.getSection()))
      );
   }

   private void loadPages() {
      try {
         this.currentItems = this.getNextRandomItems();
         int pageNumber = 1;
         int itemCounter = 0;

         for (String pageId : this.pages) {
            int pageSize = this.getPageSize(pageId);
            ArrayList itemNames = new ArrayList();
            List displaySlotList = this.displaySlots.get(pageNumber);
            LinkedHashMap slotItems = new LinkedHashMap();

            for (int slot = 0; slot < pageSize + 1; slot++) {
               if (displaySlotList.contains(slot)) {
                  String itemId = this.currentItems.get(itemCounter++);
                  slotItems.put(slot, this.getDisplayItem(itemId).getShopItem());
                  itemNames.add(itemId.split("\\.")[1] + "." + itemId.split("\\.")[2]);
               } else {
                  itemNames.add(null);
               }
            }

            this.shopPages.put(pageNumber, new ShopPageItems(slotItems, itemNames, this.getSection(), pageSize));
            pageNumber++;
         }
      } catch (Exception exception) {
         SendMessage.warnMessage(Lang.FAILED_LOADING_NEXT_ROTATION.get().replace("%shop%", this.getSection()));
         exception.printStackTrace();
      }
   }

   private void loadPages(List<String> itemIds) {
      try {
         if (this.currentItems != null) {
            this.processItems(false);
         }

         this.currentItems = itemIds;
         this.processItems(true);
         int pageNumber = 1;
         int itemCounter = 0;

         for (String pageId : this.pages) {
            int pageSize = this.getPageSize(pageId);
            ArrayList itemNames = new ArrayList();
            List displaySlotList = this.displaySlots.get(pageNumber);
            LinkedHashMap slotItems = new LinkedHashMap();

            for (int slot = 0; slot < pageSize + 1; slot++) {
               if (displaySlotList.contains(slot)) {
                  String itemId = (String)itemIds.get(itemCounter++);
                  slotItems.put(slot, this.getDisplayItem(itemId).getShopItem());
                  itemNames.add(itemId.split("\\.")[1] + "." + itemId.split("\\.")[2]);
               } else {
                  itemNames.add(null);
               }
            }

            this.shopPages.put(pageNumber, new ShopPageItems(slotItems, itemNames, this.getSection(), pageSize));
            pageNumber++;
         }
      } catch (Exception exception) {
         SendMessage.warnMessage(Lang.FAILED_LOADING_NEXT_ROTATION.get().replace("%shop%", this.getSection()));
         exception.printStackTrace();
      }
   }

   private List<String> getNextRandomItems() {
      if (!this.repeatedRotation) {
         return this.getNextItems();
      } else {
         HashSet selectedItems = new HashSet();
         ArrayList remainingItems = new ArrayList();

         for (RotatingShopProvider.Item item : this.displayChances) {
            double roll = this.random.nextDouble() * 100.0;
            if (roll < item.chance) {
               selectedItems.add(item.item);
            } else {
               remainingItems.add(item);
            }
         }

         List<String> selection = new ArrayList<>(selectedItems);
         if (selection.size() < this.totalSlots) {
            Collections.shuffle(remainingItems, this.random);

            for (int index = 0; index < remainingItems.size() && selection.size() < this.totalSlots; index++) {
               selection.add(((RotatingShopProvider.Item)remainingItems.get(index)).item);
            }
         }

         if (selection.size() > this.totalSlots) {
            Collections.shuffle((List<?>)selection, this.random);
            selection = selection.subList(0, this.totalSlots);
         }

         return (List<String>)selection;
      }
   }

   private String getRandom(List<RotatingShopProvider.Item> candidates, double roll) {
      double cumulativeChance = 0.0;

      for (RotatingShopProvider.Item item : candidates) {
         cumulativeChance += item.chance;
         if (roll <= cumulativeChance) {
            return item.item;
         }
      }

      throw new IllegalStateException();
   }

   private int chooseIndex(double[] weights, double roll) {
      double cumulativeWeight = 0.0;

      for (int index = 0; index < weights.length; index++) {
         cumulativeWeight += weights[index];
         if (roll <= cumulativeWeight) {
            return index;
         }
      }

      throw new IllegalStateException();
   }

   private List<String> getNextItems() {
      List<String> selection = selectNextItems(
         this.itemLocs, this.history.getHistory(), this.totalSlots, this.canDuplicate, this.random, this.getSection()
      );
      this.history.rotate(selection);
      return selection;
   }

   /**
    * Chooses one rotation without spinning when fewer unseen items remain than display slots.
    * Unseen items are used first; if they run out the cycle is restarted, and distinct items are
    * still preferred. Only when the shop has fewer distinct items than slots are duplicates used.
    */
   static List<String> selectNextItems(
      List<String> itemLocs, List<String> history, int totalSlots, boolean canDuplicate, Random random, String section
   ) {
      ArrayList<String> selection = new ArrayList<>();
      if (itemLocs.isEmpty() || totalSlots <= 0) {
         return selection;
      }

      ArrayList<String> available = new ArrayList<>(itemLocs);
      if (!canDuplicate) {
         available.removeIf(itemId -> history.contains(section + "." + itemId));
      }

      Collections.shuffle(available, random);
      for (String itemId : available) {
         if (selection.size() >= totalSlots) {
            break;
         }

         selection.add(section + "." + itemId);
      }

      if (selection.size() < totalSlots && !canDuplicate) {
         // No unseen item is left for the final partial rotation. Start a new cycle rather than
         // looping forever looking for an item that cannot exist.
         history.clear();
         available = new ArrayList<>(itemLocs);
         available.removeIf(itemId -> selection.contains(section + "." + itemId));
         Collections.shuffle(available, random);
         for (String itemId : available) {
            if (selection.size() >= totalSlots) {
               break;
            }

            selection.add(section + "." + itemId);
         }
      }

      while (selection.size() < totalSlots) {
         String itemId = itemLocs.get(random.nextInt(itemLocs.size()));
         selection.add(section + "." + itemId);
      }

      return selection;
   }

   private void processItems(boolean adding) {
      for (String itemId : this.currentItems) {
         ShopItem shopItem = this.getShopItem(itemId);
         if (shopItem != null && !shopItem.hasItemError() && !shopItem.isDisplayItem()) {
            ItemStack itemStack = shopItem.getItemToGive();
            if (itemStack == null) {
               continue;
            }

            boolean prioritizeRotating = ConfigManager.getConfig().getBoolean("prioritize-rotating-shop-items", true);
            String type = itemStack.getType().name();
            List<ShopItem> shopItems = this.plugin.shopItemsByMaterialName.getOrDefault(type, new ArrayList<>());
            if (adding) {
               if (prioritizeRotating) {
                  shopItems.add(0, shopItem);
               } else {
                  shopItems.add(shopItem);
               }
            } else {
               shopItems.remove(shopItem);
            }

            if (!prioritizeRotating) {
               switch (SortOrder.fromConfig()) {
                  case DESCENDING_SELL_PRICE:
                     shopItems.sort((element, other) -> Double.compare(other.getSellPrice(), element.getSellPrice()));
                     break;
                  case ASCENDING_SELL_PRICE:
                     shopItems.sort((element, other) -> Double.compare(element.getSellPrice(), other.getSellPrice()));
               }
            }

            this.plugin.shopItemsByMaterialName.put(type, shopItems);
         }
      }

      if (adding) {
         this.plugin.getQueryBuilder().rotate(this);
      }
   }

   private int getPageSize(String pageId) {
      Config config = ConfigManager.getShop(this.getSection());
      if (config.contains("rotating-shop-settings.pages." + pageId + ".display-slots")) {
         try {
            int page = Integer.parseInt(config.getString("rotating-shop-settings.pages." + pageId + ".gui-rows"));
            if (page >= 1 && page <= 6) {
               return CalculateAmount.getScreenSlots(page, this.plugin.navBar.isEnabled(this.getSection()));
            }

            SendMessage.warnMessage(
               "Inventory size for page '" + pageId + "' from rotating shop '" + this.getSection() + "' has to be in range from 1-6, using default..."
            );
         } catch (NumberFormatException exception) {
            SendMessage.warnMessage("Invalid inventory size for page '" + pageId + "' from rotating shop '" + this.getSection() + "', using default...");
         }

         return 45;
      } else {
         int size = this.displaySlots.get(this.pages.indexOf(pageId) + 1).size();
         return size <= 45 && size >= 1 ? CalculateAmount.getSlots(size) : 45;
      }
   }

   private List<String> initPages() {
      LinkedList pageIds = new LinkedList();
      Config config = ConfigManager.getShop(this.getSection());
      if (config.contains("rotating-shop-settings.pages")) {
         int pageNumber = 1;
         ConfigurationSection section = config.getConfigurationSection("rotating-shop-settings.pages");

         for (String pageId : section.getKeys(false)) {
            if (section.contains(pageId + ".display-slots")) {
               pageIds.add(pageId);
            }

            this.pageTitles.put(pageNumber, this.getPageTitle(section, pageId));
            pageNumber++;
         }
      }

      return pageIds;
   }

   private ShopTitle getPageTitle(ConfigurationSection section, String pageId) {
      if (section.contains(pageId + ".title")) {
         String titleText = section.getString(pageId + ".title");
         Translatable bedrockTitle = null;
         if (section.contains(pageId + ".bedrock-title")) {
            bedrockTitle = SendMessage.fromConfig(this.plugin.getInvTitle(section.getString(pageId + ".bedrock-title")));
         }

         return new ShopTitle(SendMessage.fromConfig(this.plugin.getInvTitle(titleText)), bedrockTitle);
      } else {
         return this.title;
      }
   }

   private Map<Integer, List<Integer>> getDisplaySlots() {
      HashMap pageSlots = new HashMap();
      Config config = ConfigManager.getShop(this.getSection());

      for (int pageIndex = 0; pageIndex < this.pages.size(); pageIndex++) {
         String pageId = this.pages.get(pageIndex);
         List slots = config.getIntegerList("rotating-shop-settings.pages." + pageId + ".display-slots");

         for (int index = 0; index < slots.size(); index++) {
            int slot = (Integer)slots.get(index);
            if (super.getStaticItems(pageIndex + 1) != null && super.getStaticItems(pageIndex + 1).containsKey(slot)) {
               SendMessage.warnMessage(
                  Lang.CANNOT_LOAD_DISPLAY_SLOT
                     .get()
                     .replace("%slot%", String.valueOf(slot))
                     .replace("%page%", String.valueOf(pageIndex + 1))
                     .replace("%shop%", this.getSection())
               );
               slots.remove(index);
            }
         }

         pageSlots.put(pageIndex + 1, slots);
      }

      return pageSlots;
   }

   private List<RotatingShopProvider.Item> getDisplayChances() {
      ArrayList chances = new ArrayList();
      ArrayList<String> undecidedItems = new ArrayList<>(this.itemLocs);
      double assignedChance = 0.0;

      for (String itemId : this.itemLocs) {
         Double displayChance = this.getDisplayChance(itemId);
         if (displayChance != null) {
            if (displayChance < 0.01) {
               SendMessage.warnMessage(
                  "Invalid chance for item " + itemId + " from shop " + this.getSection() + ", should be greater then 0.01 but got " + displayChance + ". Using 0.01..."
               );
               displayChance = 0.01;
            }

            if (displayChance > 100.0 - assignedChance) {
               SendMessage.warnMessage(
                  "Invalid chances for items from shop "
                     + this.getSection()
                     + ", should be a sum of 100 but got "
                     + (assignedChance + displayChance)
                     + ". Trying to automatically correct value..."
               );
               if (assignedChance + undecidedItems.size() * 0.01 > 100.0) {
                  SendMessage.errorMessage(
                     "Failed to correct display chance automatically, disabling repeated rotations for shop "
                        + this.getSection()
                        + ". Please adjust the values manually for a total sum of 100(or nearly 100) to prevent this issue"
                  );
                  this.repeatedRotation = false;
                  return null;
               }

               double evenShare = (100.0 - assignedChance) / undecidedItems.size();
               SendMessage.warnMessage(
                  "Using "
                     + evenShare
                     + "% display chance for all left over items... Please adjust the values manually for a total sum of 100(or nearly 100) to prevent this issue"
               );

               for (String pendingItemId : undecidedItems) {
                  RotatingShopProvider.Item item = new RotatingShopProvider.Item(this.getSection() + "." + pendingItemId, evenShare);
                  chances.add(item);
               }

               return chances;
            }

            RotatingShopProvider.Item item = new RotatingShopProvider.Item(this.getSection() + "." + itemId, displayChance);
            chances.add(item);
            undecidedItems.remove(itemId);
            assignedChance += item.chance;
         }
      }

      if (!undecidedItems.isEmpty()) {
         double defaultShare = (100.0 - assignedChance) / undecidedItems.size();
         if (defaultShare < 0.01) {
            SendMessage.errorMessage(
               "Failed to automatically find a display chance for the items without a display chance set, because the sum of all display chances would be larger then 100. Disabling repeated rotations for shop "
                  + this.getSection()
                  + ".\nTo prevent this issue, please adjust the values manually to reach a total sum(or smaller) as "
                  + (100.0 - 0.01 * undecidedItems.size())
                  + ", current sum: "
                  + (assignedChance + 0.01 * undecidedItems.size())
            );
            this.repeatedRotation = false;
            return null;
         }

         for (String pendingItemId : undecidedItems) {
            RotatingShopProvider.Item item = new RotatingShopProvider.Item(this.getSection() + "." + pendingItemId, defaultShare);
            chances.add(item);
         }
      }

      return chances;
   }

   private Double getDisplayChance(String itemId) {
      Config config = ConfigManager.getShop(this.getSection());
      if (!config.contains(itemId + ".display-chance")) {
         return null;
      } else {
         try {
            return Double.parseDouble(config.getString(itemId + ".display-chance"));
         } catch (NumberFormatException exception) {
            return null;
         }
      }
   }

   private Long getInterval() throws ShopLoadException {
      String intervalSpec = ConfigManager.getShop(this.getSection()).getString("rotating-shop-settings.interval");
      if (intervalSpec == null) {
         return null;
      } else {
         try {
            return TimeUtils.getTime(intervalSpec);
         } catch (ParseException exception) {
            throw new ShopLoadException(Lang.INVALID_ROTATION_INTERVAL.get().getLegacy().replace("%shop%", this.getSection()).replace("%interval%", intervalSpec));
         }
      }
   }

   private RotatingShopProvider.RotationSchedule getSchedule() throws ShopLoadException {
      String intervalSpec = ConfigManager.getShop(this.getSection()).getString("rotating-shop-settings.interval");
      String frequencySpec = ConfigManager.getShop(this.getSection()).getString("rotating-shop-settings.frequency");
      if (!"SYNC".equalsIgnoreCase(intervalSpec) && !"SYNC".equalsIgnoreCase(frequencySpec)) {
         Long interval = this.getInterval();
         if (interval != null) {
            this.plugin.getScheduleManager().deleteJob(this.getSection() + "_JOB", "ONYX_ROTATING_SHOP");
            return new RotatingShopProvider.ScheduleTypeInterval(interval);
         } else {
            String cronSpec = ConfigManager.getShop(this.getSection()).getString("rotating-shop-settings.frequency");
            if (cronSpec == null) {
               throw new ShopLoadException("No rotation interval or frequency specified for rotating shop");
            } else {
               String name = this.getSection() + "_JOB";
               String group = "ONYX_ROTATING_SHOP";
               RotatingShopProvider.ScheduleTypeFrequency frequencySchedule = new RotatingShopProvider.ScheduleTypeFrequency(name, group);
               long nextFire;
               try {
                  nextFire = this.plugin.getScheduleManager().schedule(name, group, cronSpec, (leader, nextFireMillis) -> {
                     frequencySchedule.follow(nextFireMillis);
                     if (!leader) {
                        return;
                     }

                     Object sectionObject = this.plugin.getSection(this.getSection());
                     if (!(sectionObject instanceof RotatingShop)) {
                        this.plugin.getScheduleManager().deleteJob(name, group);
                        SendMessage.logDebugMessage("Removed stale rotation cron job for missing shop '" + this.getSection() + "'");
                        return;
                     }

                     RotatingShop rotatingShop = (RotatingShop)sectionObject;
                     this.plugin.runTask(() -> rotatingShop.forceRotate(false));
                     SendMessage.logDebugMessage("Cron task for rotating shop '" + this.getSection() + "' completed and will next schedule at " + new Date(nextFireMillis));
                  });
               } catch (IllegalArgumentException exception) {
                  Throwable reason = exception.getCause() != null ? exception.getCause() : exception;
                  throw new ShopLoadException("Invalid cron expression '" + cronSpec + "' for shop " + this.getSection() + ": " + reason.getMessage());
               }

               if (nextFire < 0L) {
                  throw new ShopLoadException("Failed to schedule cron expression as it will never fire again for " + cronSpec);
               }

               frequencySchedule.setNext(nextFire);
               return frequencySchedule;
            }
         }
      } else {
         this.plugin.getScheduleManager().deleteJob(this.getSection() + "_JOB", "ONYX_ROTATING_SHOP");
         return new RotatingShopProvider.ScheduleTypeDatabaseSync();
      }
   }

   private class Item implements Comparable<RotatingShopProvider.Item> {
      String item;
      double chance;
      double randomKey;

      public Item(String itemId, double chanceValue) {
         this.item = itemId;
         this.chance = chanceValue;
      }

      public int compareTo(RotatingShopProvider.Item item) {
         return Double.compare(this.randomKey, item.randomKey);
      }
   }

   private interface RotationSchedule {
      long getNextRotation();

      void init(long delayMillis);

      void rotate();

      void follow(long next);

      void stop();
   }

   private class RotationTask {
      final RotatingShopProvider.RotationSchedule schedule = RotatingShopProvider.this.getSchedule();
      private ScheduledTask clusterTask;

      public RotationTask() throws ShopLoadException {
         boolean clusterFollower = RotatingShopProvider.this.plugin.getScheduleManager().isClustered()
            && !RotatingShopProvider.this.plugin.getScheduleManager().isClusterLeader();
         if (!(this.schedule instanceof RotatingShopProvider.ScheduleTypeDatabaseSync)) {
            this.rotate();
            long delayMillis = 0L;
            long nowMillis = new Date().toInstant().toEpochMilli();
            ScheduleCache.RotatingShopInterval rotatingShopInterval = RotatingShopProvider.this.plugin
               .getScheduleCache()
               .getRotatingInterval(RotatingShopProvider.this.getSection());
            if (rotatingShopInterval != null) {
               if (rotatingShopInterval.getNextRun() <= nowMillis) {
                  SendMessage.infoMessage(
                     "Rotating items inside shop "
                        + RotatingShopProvider.this.getSection()
                        + " now because the rotation interval ended at "
                        + Date.from(Instant.ofEpochMilli(rotatingShopInterval.getNextRun()))
                        + " when server was offline..."
                  );
                  if (!clusterFollower) {
                     RotatingShopProvider.this.plugin.runTask(() -> RotatingShopProvider.this.loadNextRotation(false));
                  } else {
                     this.schedule.rotate();
                  }

                  delayMillis = -1L;
               } else {
                  if (this.schedule instanceof RotatingShopProvider.ScheduleTypeInterval) {
                     if (rotatingShopInterval.getNextRun() - nowMillis > ((RotatingShopProvider.ScheduleTypeInterval)this.schedule).interval) {
                        SendMessage.logDebugMessage(
                           "Found cached interval for rotating shop "
                              + RotatingShopProvider.this.getSection()
                              + " with next rotation in "
                              + TimeUtils.getReadableTime(rotatingShopInterval.getNextRun() - nowMillis)
                              + ", but current interval does not match for "
                              + TimeUtils.getReadableTime(((RotatingShopProvider.ScheduleTypeInterval)this.schedule).interval)
                              + ", updating cache..."
                        );
                        delayMillis = -1L;
                     } else if (rotatingShopInterval.getNextRun() != 0L) {
                        SendMessage.infoMessage(
                           "Loaded cached interval for rotating shop "
                              + RotatingShopProvider.this.getSection()
                              + " with next rotation in "
                              + TimeUtils.getReadableTime(rotatingShopInterval.getNextRun() - nowMillis)
                              + "..."
                        );
                        delayMillis = rotatingShopInterval.getNextRun() - nowMillis;
                     }
                  } else if (this.schedule instanceof RotatingShopProvider.ScheduleTypeFrequency && rotatingShopInterval.getNextRun() != this.schedule.getNextRotation()) {
                     SendMessage.logDebugMessage(
                        "Found cached cron schedule for rotating shop "
                           + RotatingShopProvider.this.getSection()
                           + " with next rotation in "
                           + TimeUtils.getReadableTime(rotatingShopInterval.getNextRun() - nowMillis)
                           + ", but current interval does not match for "
                           + TimeUtils.getReadableTime(this.schedule.getNextRotation() - nowMillis)
                           + ", updating cache..."
                     );
                     this.schedule.rotate();
                  }

                  List shopIds = rotatingShopInterval.getItems().stream().filter(element -> RotatingShopProvider.this.getShopItem(element) != null).collect(Collectors.toList());
                  if (shopIds.isEmpty()) {
                     if (!clusterFollower) {
                        RotatingShopProvider.this.loadPages();
                     }
                  } else if (shopIds.size() != RotatingShopProvider.this.totalSlots) {
                     SendMessage.logDebugMessage(
                        "Size of items from cached rotation for "
                           + RotatingShopProvider.this.getSection()
                           + " does not match current display slots, loading new random items..."
                     );
                     if (!clusterFollower) {
                        RotatingShopProvider.this.loadPages(RotatingShopProvider.this.getNextRandomItems());
                     }

                     delayMillis = -1L;
                  } else {
                     RotatingShopProvider.this.loadPages(shopIds);
                  }
               }
            } else if (this.schedule instanceof RotatingShopProvider.ScheduleTypeFrequency && !clusterFollower) {
               RotatingShopProvider.this.loadPages(RotatingShopProvider.this.getNextRandomItems());
            }

            if (this.schedule instanceof RotatingShopProvider.ScheduleTypeInterval) {
               this.schedule.init(delayMillis);
            }
         } else {
            for (int size = 1; size <= Math.max(1, RotatingShopProvider.this.pages.size()); size++) {
               RotatingShopProvider.this.shopPages.put(size, new ShopPageItems(RotatingShopProvider.this.getSection()));
            }

            RotatingShopProvider.this.plugin.getScheduleManager().isClustered();
            this.schedule.init(0L);
         }

         if (!(this.schedule instanceof RotatingShopProvider.ScheduleTypeDatabaseSync)
            && RotatingShopProvider.this.plugin.getScheduleManager().isClustered()) {
            Database database = RotatingShopProvider.this.plugin.getProviderManager().getDatabase();
            if (database instanceof MySQL || database instanceof PostgreSQL) {
               try {
                  SimplePair<List<String>, Long> pair = database.getRotatingShopItems(RotatingShopProvider.this.getSection());
                  List<String> keys = pair == null
                     ? null
                     : pair.key.stream().filter(key -> RotatingShopProvider.this.getShopItem(key) != null).collect(Collectors.toList());
                  if (keys != null && pair.value != null && keys.size() == RotatingShopProvider.this.totalSlots) {
                     RotatingShopProvider.this.loadPages(keys);
                     this.schedule.follow(pair.value);
                  } else if (RotatingShopProvider.this.plugin.getScheduleManager().isClusterLeader()
                     && RotatingShopProvider.this.currentItems != null) {
                     database.setRotatingShopItems(RotatingShopProvider.this.getSection(), RotatingShopProvider.this.currentItems, this.schedule.getNextRotation());
                  }
               } catch (SQLException exception) {
                  SendMessage.warnMessage("Failed to reconcile the initial rotation for " + RotatingShopProvider.this.getSection());
                  exception.printStackTrace();
               }
            }

            this.clusterTask = RotatingShopProvider.this.plugin.runTaskAsyncTimer(this::syncClusterState, 0L, 200L);
         }
      }

      public void rotate() {
         this.schedule.rotate();
      }

      public void end() {
         this.schedule.stop();
         if (this.clusterTask != null) {
            this.clusterTask.cancel();
         }

         if (!(this.schedule instanceof RotatingShopProvider.ScheduleTypeDatabaseSync)) {
            boolean leader = !RotatingShopProvider.this.plugin.getScheduleManager().isClustered()
               || RotatingShopProvider.this.plugin.getScheduleManager().isClusterLeader();
            if (RotatingShopProvider.this.plugin.getScheduleCache() != null) {
               if (leader) {
                  RotatingShopProvider.this.plugin
                     .getScheduleCache()
                     .cache(
                        ScheduleCache.ScheduleType.ROTATING_SHOP_INTERVAL,
                        RotatingShopProvider.this.getSection(),
                        this.schedule.getNextRotation(),
                        RotatingShopProvider.this.currentItems
                     );
               }
            } else {
               SendMessage.errorMessage("Failed to cache next rotation interval for rotating shop " + RotatingShopProvider.this.getSection());
            }
         }
      }

      private void syncClusterState() {
         try {
            SimplePair<List<String>, Long> pair = RotatingShopProvider.this.plugin
               .getProviderManager()
               .getDatabase()
               .getRotatingShopItems(RotatingShopProvider.this.getSection());
            if (pair == null || pair.value == null) {
               return;
            }

            long databaseNext = pair.value;
            List<String> keys = pair.key.stream().filter(key -> RotatingShopProvider.this.getShopItem(key) != null).collect(Collectors.toList());
            if (keys.size() != RotatingShopProvider.this.totalSlots) {
               return;
            }

            if (databaseNext == this.schedule.getNextRotation() && keys.equals(RotatingShopProvider.this.getCurrentItems())) {
               return;
            }

            RotatingShopProvider.this.plugin.runTask(() -> {
               RotatingShopProvider.this.loadPages(keys);
               this.schedule.follow(databaseNext);
               RotatingShopProvider.this.reopen();
            });
         } catch (SQLException exception) {
            SendMessage.warnMessage("Failed to sync rotating shop state for " + RotatingShopProvider.this.getSection() + " from database");
            exception.printStackTrace();
         }
      }
   }

   private class ScheduleTypeDatabaseSync implements RotatingShopProvider.RotationSchedule {
      private ScheduledTask task;
      private volatile long next;

      public ScheduleTypeDatabaseSync() throws ShopLoadException {
         Database database = RotatingShopProvider.this.plugin.getProviderManager().getDatabase();
         if (!(database instanceof MySQL) && !(database instanceof PostgreSQL)) {
            throw new ShopLoadException(
               "Setting rotating-shop-settings.interval/frequency option to SYNC requires MySQL or PostgreSQL as the storage-type, for shop "
                  + RotatingShopProvider.this.getSection()
            );
         }
      }

      @Override
      public long getNextRotation() {
         return this.next;
      }

      @Override
      public void rotate() {
         this.poll();
      }

      @Override
      public void follow(long next) {
         this.next = next;
      }

      @Override
      public void init(long delayMillis) {
         this.task = RotatingShopProvider.this.plugin.runTaskAsyncTimer(this::poll, 0L, 200L);
      }

      @Override
      public void stop() {
         if (this.task != null) {
            this.task.cancel();
         }
      }

      private void poll() {
         try {
            SimplePair simplePair = RotatingShopProvider.this.plugin.getProviderManager().getDatabase().getRotatingShopItems(RotatingShopProvider.this.getSection());
            if (simplePair == null || (Long)simplePair.value == this.next) {
               return;
            }

            List<String> keys = ((List<String>)simplePair.key).stream().filter(element -> RotatingShopProvider.this.getShopItem(element) != null).collect(Collectors.toList());
            if (keys.size() != RotatingShopProvider.this.totalSlots) {
               SendMessage.logDebugMessage(
                  "Size of synced rotation items for " + RotatingShopProvider.this.getSection() + " does not match current display slots, skipping..."
               );
               return;
            }

            RotatingShopProvider.this.plugin
               .runTask(
                  () -> {
                     RotatingShopProvider.this.loadPages(keys);
                     this.next = (Long)simplePair.value;
                     RotatingShopProvider.this.reopen();
                     if (RotatingShopProvider.this.broadcast
                        && (!RotatingShopProvider.this.plugin.getScheduleManager().isClustered()
                           || RotatingShopProvider.this.plugin.getScheduleManager().isClusterLeader())) {
                        SendMessage.broadcastMessage(
                           Lang.NEW_ITEMS_GLOBAL_MESSAGE
                              .get()
                              .replace("%shop%", RotatingShopProvider.this.getSection())
                              .replace("%shopName%", RotatingShopProvider.this.getShopName())
                              .replace("%interval%", RotatingShopProvider.this.getNextRotation())
                        );
                     }
                  }
               );
         } catch (SQLException exception) {
            SendMessage.warnMessage("Failed to sync rotating shop state for " + RotatingShopProvider.this.getSection() + " from database");
            exception.printStackTrace();
         }
      }
   }

   private class ScheduleTypeFrequency implements RotatingShopProvider.RotationSchedule {
      private final String name;
      private final String group;
      private volatile long next;

      public ScheduleTypeFrequency(String name, String group) {
         this.name = name;
         this.group = group;
      }

      public void setNext(long next) {
         this.next = next;
      }

      @Override
      public long getNextRotation() {
         return this.next;
      }

      @Override
      public void init(long delayMillis) {
      }

      @Override
      public void rotate() {
         Long nextFire = RotatingShopProvider.this.plugin.getScheduleManager().getNextFire(this.name, this.group);
         if (nextFire != null && nextFire > 0L) {
            this.next = nextFire;
         }
      }

      @Override
      public void follow(long next) {
         this.next = next;
      }

      @Override
      public void stop() {
         RotatingShopProvider.this.plugin.getScheduleManager().deleteJob(this.name, this.group);
      }
   }

   private class ScheduleTypeInterval implements RotatingShopProvider.RotationSchedule {
      private ScheduledTask task;
      private final long interval;
      private volatile long next;

      public ScheduleTypeInterval(long intervalMillis) {
         this.interval = intervalMillis;
      }

      @Override
      public long getNextRotation() {
         return this.next;
      }

      @Override
      public void rotate() {
         this.next = new Date().toInstant().toEpochMilli() + this.interval;
      }

      @Override
      public void follow(long next) {
         this.next = next;
      }

      @Override
      public void init(long delayMillis) {
         this.task = RotatingShopProvider.this.plugin
            .runTaskTimer(
               () -> {
                  if (RotatingShopProvider.this.plugin.getScheduleManager().isClusterLeader()) {
                     RotatingShopProvider.this.loadNextRotation(false);
                  } else {
                     this.rotate();
                  }
               },
               (delayMillis < 0L ? this.interval : delayMillis) / 1000L * 20L,
               this.interval / 1000L * 20L
            );
         this.next = new Date().toInstant().toEpochMilli() + (delayMillis < 0L ? this.interval : delayMillis);
      }

      @Override
      public void stop() {
         this.task.cancel();
      }
   }
}
