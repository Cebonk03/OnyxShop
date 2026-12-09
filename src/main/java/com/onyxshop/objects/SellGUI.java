package com.onyxshop.objects;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.api.events.PostTransactionEvent;
import com.onyxshop.api.events.PreTransactionEvent;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.providers.economys.ItemEconomy;
import com.onyxshop.util.CommandHelper;
import com.onyxshop.util.CommandType;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.EconomyType;
import com.onyxshop.util.LocalizedItemStack;
import com.onyxshop.util.SmartStack;
import com.onyxshop.util.Transaction;
import com.onyxshop.util.XMaterial;
import com.onyxshop.util.cache.Sold;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;

/**
* The sell GUI, which lets a player place items into an inventory and sell everything at once.
* The click handler drains the inventory, matches each stack against the shop, and feeds the
* resulting transaction through the normal payout pipeline.
*/
public class SellGUI extends ShopInventory {
   private Inventory inv;
   private boolean navBarEnabled;
   private final OnyxShop plugin = OnyxShop.getInstance();
   private final Set<Integer> staticSlots = new HashSet<>();
   private static final Map<Integer, LocalizedItemStack> staticItems = new HashMap<>();
   private static int size = Math.max(1, Math.min(6, ConfigManager.getGui().getInt("menus.sellgui.rows", 6))) * 9;
   private static boolean staticItemsLoaded;

   public SellGUI() {
   }

   public void open(Player player) {
      Map<Integer, LocalizedItemStack> layout;
      int inventorySize;
      // The static layout can be swapped by /sreload on another thread (Folia regions), so read
      // the mutable size and snapshot the layout under the same lock; otherwise a reload between
      // the size read and the snapshot caches a layout for the old row count.
      synchronized (SellGUI.class) {
         this.navBarEnabled = this.plugin.navBar.isEnableSellGUINav();
         inventorySize = this.getInventorySize();
         // Static items are loaded once, after NavBar is ready and using the effective content
         // boundary. A raw six-row bound would let a static item land under the navbar row.
         this.loadStaticItems(inventorySize - (this.navBarEnabled ? 9 : 0));
         // Snapshot the fill slots for this GUI so a later reload can swap the static layout
         // without changing how items already placed in this inventory are treated.
         this.staticSlots.clear();
         this.staticSlots.addAll(staticItems.keySet());
         layout = new HashMap<>(staticItems);
      }
      this.inv = this.plugin.getMetaUtils().createInventory(this, inventorySize, TitleManager.get(TitleManager.Menu.SELL_GUI, player));
      layout.forEach((slot, staticItem) -> this.inv.setItem(slot, staticItem.getItem(player)));
      this.plugin.navBar.addSellGUINavBar(this.inv, player);
      player.openInventory(this.inv);
   }

   /**
    * Drops the cached layout so a config reload picks up changed rows and fill items without a
    * restart. Open sell GUIs keep their own fill-slot snapshot, so they are not affected.
    */
   public static synchronized void reload() {
      staticItems.clear();
      staticItemsLoaded = false;
      size = Math.max(1, Math.min(6, ConfigManager.getGui().getInt("menus.sellgui.rows", 6))) * 9;
   }

   private static synchronized void loadStaticItems(int contentSize) {
      if (staticItemsLoaded) {
         return;
      }
      staticItemsLoaded = true;
      if (!ConfigManager.getGui().contains("menus.sellgui.items")) {
         return;
      }

      loadItems(contentSize);
   }

   private int getInventorySize() {
      // Use the instance snapshot: the live config can change while a GUI is open across /sreload.
      return CalculateAmount.ensureNavbarContent(this.size, this.navBarEnabled);
   }

   /** Whether this GUI reserved the bottom row for the navbar when it was opened. */
   public boolean isNavBarEnabled() {
      return this.navBarEnabled;
   }

   public void sellItems(Player player) {
      synchronized (this.getSellLock()) {
      ItemStack[] snapshot = new ItemStack[this.inv.getSize()];
      for (int index = 0; index < snapshot.length; index++) {
         ItemStack itemStack = this.inv.getItem(index);
         snapshot[index] = itemStack == null ? null : new ItemStack(itemStack);
      }

      boolean paid = false;
      try {
      Transaction.Result result = Transaction.Result.SUCCESS;
      HashMap<Integer, SmartStack> removedSlots = new HashMap<>();
      HashMap<ShopItem, Sold> soldItems = new HashMap<>();
      int totalAmount = 0;

      for (int slotIndex = 0; slotIndex <= this.inv.getSize() - (this.navBarEnabled ? 10 : 1); slotIndex++) {
         if (!this.isFillItem(slotIndex)) {
            ItemStack itemStack = this.inv.getItem(slotIndex);
            if (itemStack != null && itemStack.getType() != Material.AIR) {
               ShopItem shopItem = this.plugin.createItem.matchShopItem(itemStack, player, "sellgui");
               if (shopItem != null && shopItem.isSellAble()) {
                  int amount = itemStack.getAmount();
                  if (shopItem.isMaxSell(soldItems.getOrDefault(shopItem, new Sold()).getAmount() + amount)) {
                     if (soldItems.getOrDefault(shopItem, new Sold()).getAmount() >= shopItem.getMaxSell()) {
                        continue;
                     }

                     amount = shopItem.getMaxSell() - soldItems.getOrDefault(shopItem, new Sold()).getAmount();
                  }

                  if (shopItem.getLimitedSellMode() != 0 && this.plugin.sellLimits) {
                     int itemLimit = this.plugin.getLimitedSellProvider().getItemLimit(shopItem, player.getUniqueId(), true);
                     amount = Math.min(amount, itemLimit - soldItems.getOrDefault(shopItem, new Sold()).getAmount());
                     if (amount <= 0) {
                        continue;
                     }
                  }

                  Sold sold = soldItems.computeIfAbsent(shopItem, key -> new Sold());
                  sold.addValues(amount, this.getPrices(shopItem, player, itemStack, amount, sold.getAmount()));
                  totalAmount += amount;
                  ItemStack remainingStack = new ItemStack(itemStack);
                  remainingStack.setAmount(itemStack.getAmount() - amount);
                  if (!shopItem.isSellCommand() || shopItem.isRequireItem()) {
                     removedSlots.put(slotIndex, new SmartStack(remainingStack));
                     sold.addIndex(slotIndex);
                  }
               } else if (this.plugin.sellShulkers && XMaterial.isShulker(itemStack.getType())) {
                  Integer shulkerAmount = this.sellShulker(soldItems, removedSlots, player, itemStack, "sellgui", slotIndex);
                  if (shulkerAmount != null) {
                     totalAmount += shulkerAmount;
                  }
               }
            }
         }
      }

      for (Entry<ShopItem, Sold> entry : new HashSet<>(soldItems.entrySet())) {
         if (((ShopItem)entry.getKey()).isMinSell(((Sold)entry.getValue()).getAmount())) {
            soldItems.remove(entry.getKey());
            totalAmount -= ((Sold)entry.getValue()).getAmount();
            ((Sold)entry.getValue()).getIndexes().forEach(removedSlots::remove);
         }
      }

      Map<EcoType, Double> payouts = new HashMap<>();
      HashMap<ShopItem, Integer> payoutItems = new HashMap<>();
      if (totalAmount > 0) {
         payouts = this.callPreTransactionEvent(this.getItems(payoutItems, soldItems), this.getPrices(soldItems), player, totalAmount);
         if (payouts != null) {
            if (!payouts.keySet().stream().allMatch(element -> element.getType() != EconomyType.ITEM) && !this.canPay(player, (Map<EcoType, Double>)payouts)) {
               SendMessage.chatToPlayer(player, Lang.CANNOT_STORE_PAYMENT.get(player));
               result = Transaction.Result.CANT_STORE_PAYMENT;
            } else {
               this.removeItems(this.inv, removedSlots);
               this.plugin.getEcoHandler().deposit((Map<EcoType, Double>)payouts, player);
               paid = true;
               soldItems.forEach((key, sold) -> {
                  if (key.isSellCommand()) {
                     CommandHelper.executeCommandItem(key, player, CommandType.SELL, sold.getPrices(), sold.getAmount());
                  }
               });
               SendMessage.sendTransactionMessage(player, totalAmount, (Map<EcoType, Double>)payouts, payoutItems, Transaction.Type.SELL_GUI_SCREEN);
               this.sellItems(payoutItems, player.getUniqueId());
            }
         } else {
            result = Transaction.Result.TRANSACTION_CANCELLED;
         }
      } else {
         result = Transaction.Result.NO_ITEMS_FOUND;
         SendMessage.chatToPlayer(player, Lang.NO_ITEM_FOUND.get(player));
      }

      Bukkit.getPluginManager().callEvent(new PostTransactionEvent(payoutItems, (Map<EcoType, Double>)payouts, player, totalAmount, Transaction.Type.SELL_GUI_SCREEN, result));
      } finally {
         // The GUI is closed even when the sale breaks halfway. Restore the snapshot when the
         // payout never completed, then return every unsold slot instead of letting the
         // virtual inventory vanish with the player's items.
         if (!paid) {
            for (int index = 0; index < snapshot.length; index++) {
               this.inv.setItem(index, snapshot[index]);
            }
         }

         this.addUnsoldItems(player);
      }
      }
   }

   private Object getSellLock() {
      return this.plugin.sellLimits && this.plugin.getLimitedSellProvider() != null ? this.plugin.getLimitedSellProvider().getSellLock() : this;
   }

   private void addUnsoldItems(Player player) {
      for (int slotIndex = 0; slotIndex <= this.inv.getSize() - (this.navBarEnabled ? 10 : 1); slotIndex++) {
         if (!this.isFillItem(slotIndex)) {
            ItemStack itemStack = this.inv.getItem(slotIndex);
            if (itemStack != null && itemStack.getType() != Material.AIR) {
               for (ItemStack droppedStack : player.getInventory().addItem(new ItemStack[]{itemStack}).values()) {
                  player.getWorld().dropItem(player.getLocation(), droppedStack);
               }
            }
         }
      }
   }

   private Integer sellShulker(Map<ShopItem, Sold> removedSlots, Map<Integer, SmartStack> soldItems, Player player, ItemStack itemStack, String shopId, int slot) {
      HashMap<ShopItem, Sold> contentsSold = new HashMap<>();
      HashMap<Integer, ItemStack> contentsRemoved = new HashMap<>();
      int totalAmount = 0;
      if (itemStack.getItemMeta() instanceof BlockStateMeta) {
         BlockStateMeta blockStateMeta = (BlockStateMeta)itemStack.getItemMeta();
         if (blockStateMeta.getBlockState() instanceof ShulkerBox) {
            Inventory inventory = ((ShulkerBox)blockStateMeta.getBlockState()).getInventory();
            if (inventory.isEmpty()) {
               return null;
            }

            for (int index = 0; index < 27; index++) {
               ItemStack boxStack = inventory.getItem(index);
               if (boxStack != null && !boxStack.getType().equals(Material.AIR)) {
                  ShopItem shopItem = this.plugin.createItem.matchShopItem(boxStack, player, shopId);
                  if (shopItem != null && shopItem.isSellAble()) {
                     int amount = boxStack.getAmount();
                     if (shopItem.isMaxSell(contentsSold.getOrDefault(shopItem, new Sold()).getAmount() + removedSlots.getOrDefault(shopItem, new Sold()).getAmount() + amount)) {
                        if (contentsSold.getOrDefault(shopItem, new Sold()).getAmount() + removedSlots.getOrDefault(shopItem, new Sold()).getAmount() >= shopItem.getMaxSell()) {
                           continue;
                        }

                        amount = shopItem.getMaxSell() - (contentsSold.getOrDefault(shopItem, new Sold()).getAmount() + removedSlots.getOrDefault(shopItem, new Sold()).getAmount());
                     }

                     if (shopItem.getLimitedSellMode() != 0) {
                        int itemLimit = this.plugin.getLimitedSellProvider().getItemLimit(shopItem, player.getUniqueId(), true);
                        int queued = contentsSold.getOrDefault(shopItem, new Sold()).getAmount() + this.getQueuedAmount(removedSlots, shopItem.getItemPath());
                        amount = Math.min(amount, itemLimit - queued);
                        if (amount <= 0) {
                           continue;
                        }
                     }

                     Sold sold = contentsSold.computeIfAbsent(shopItem, key -> new Sold());
                     sold.addValues(amount, this.getPrices(shopItem, player, boxStack, amount, sold.getAmount()));
                     totalAmount += amount;
                     ItemStack remainingStack = new ItemStack(boxStack);
                     remainingStack.setAmount(boxStack.getAmount() - amount);
                     if (!shopItem.isSellCommand() || shopItem.isRequireItem()) {
                        contentsRemoved.put(index, remainingStack);
                        sold.addIndex(index);
                     }
                  }
               }
            }

            for (Entry<ShopItem, Sold> entry : new HashSet<>(contentsSold.entrySet())) {
               if (((ShopItem)entry.getKey()).isMinSell(((Sold)entry.getValue()).getAmount())) {
                  contentsSold.remove(entry.getKey());
                  totalAmount -= ((Sold)entry.getValue()).getAmount();
                  ((Sold)entry.getValue()).getIndexes().forEach(contentsRemoved::remove);
               }
            }

            if (!contentsSold.isEmpty()) {
               ItemStack boxStack = new ItemStack(itemStack);
               this.emptyShulker(new SmartStack.Shulker(boxStack, contentsRemoved));
               ShopItem shopItem = this.plugin.createItem.matchShopItem(boxStack);
               if (shopItem != null
                  && this.isEmptyShulker(boxStack)
                  && shopItem.getLimitedSellMode() != 0
                  && this.plugin.sellLimits
                  && this.plugin.getLimitedSellProvider() != null
                  && this.plugin.getLimitedSellProvider().getItemLimit(shopItem, player.getUniqueId(), true)
                     > this.getQueuedAmount(removedSlots, shopItem.getItemPath())) {
                  totalAmount++;
                  soldItems.put(slot, new SmartStack(new ItemStack(Material.AIR)));
                  // The contents of the box were already priced into contentsSold. They must still be
                  // paid out and booked against their own sell limits; only the box itself is
                  // sold as one limited unit on top of them.
                  contentsSold.forEach((soldItem, soldEntry) -> removedSlots.merge(soldItem, soldEntry, Sold::addValue));
                  Sold boxSold = new Sold();
                  boxSold.addValues(
                     1,
                     shopItem.isASellPricing()
                        ? shopItem.getASellPrice().getSellPrices(null, player, 1, shopItem.getSellModifiers())
                        : Collections.singletonMap(shopItem.getEcoType(), shopItem.getSellPrice(player, 1))
                  );
                  removedSlots.put(
                     new ShopItem.Shulker(
                        shopItem, boxStack, contentsSold.entrySet().stream().collect(Collectors.toMap(Entry::getKey, entry -> ((Sold)entry.getValue()).getAmount()))
                     ),
                     boxSold
                  );
               } else {
                  soldItems.put(slot, new SmartStack.Shulker(itemStack, contentsRemoved));
                  contentsSold.forEach((soldItem, soldEntry) -> removedSlots.merge(soldItem, soldEntry, Sold::addValue));
               }

               return totalAmount;
            }
         }
      }

      return null;
   }

   private Map<EcoType, Double> getPrices(ShopItem shopItem, Player player, ItemStack itemStack, int quantity, int soldAmount) {
      return shopItem.isASellPricing()
         ? shopItem.getASellPrice()
            .getSellPrices(shopItem.getASellPrice().isAll() ? null : shopItem.getASellPrice().getTypes().get(0), player, itemStack, quantity, soldAmount, shopItem.getSellModifiers())
         : Collections.singletonMap(shopItem.getEcoType(), shopItem.getSellPrice(player, itemStack, quantity, soldAmount));
   }

   private void removeItems(Inventory inventory, Map<Integer, SmartStack> removedSlots) {
      removedSlots.forEach((slot, removedStack) -> {
         if (removedStack instanceof SmartStack.Shulker) {
            this.emptyShulker((SmartStack.Shulker)removedStack);
         } else if (removedStack.getItem().getAmount() != 0) {
            inventory.setItem(slot, removedStack.getItem());
         } else {
            inventory.clear(slot);
         }
      });
   }

   private int getQueuedAmount(Map<ShopItem, Sold> queuedItems, String itemPath) {
      // Every queued entry that shares this path (loose stacks, other boxes and their
      // contents) consumes the same sell limit, so the next unit must fit the remainder.
      int amount = 0;
      for (Entry<ShopItem, Sold> entry : queuedItems.entrySet()) {
         if (entry.getKey().getItemPath().equals(itemPath)) {
            amount += entry.getValue().getAmount();
         }
      }

      return amount;
   }

   private boolean isEmptyShulker(ItemStack box) {
      if (!(box.getItemMeta() instanceof BlockStateMeta)) {
         return false;
      }

      BlockStateMeta blockStateMeta = (BlockStateMeta)box.getItemMeta();
      if (!(blockStateMeta.getBlockState() instanceof ShulkerBox)) {
         return false;
      }

      for (ItemStack content : ((ShulkerBox)blockStateMeta.getBlockState()).getInventory().getContents()) {
         if (content != null && content.getType() != Material.AIR) {
            return false;
         }
      }

      return true;
   }

   private void emptyShulker(SmartStack.Shulker shulker) {
      ItemStack itemStack = shulker.getItem();
      BlockStateMeta blockStateMeta = (BlockStateMeta)itemStack.getItemMeta();
      ShulkerBox shulkerBox = (ShulkerBox)blockStateMeta.getBlockState();
      shulker.getItems().forEach((slot, storedItem) -> {
         if (storedItem.getAmount() != 0) {
            shulkerBox.getInventory().setItem(slot, storedItem);
         } else {
            shulkerBox.getInventory().clear(slot);
         }
      });
      blockStateMeta.setBlockState(shulkerBox);
      itemStack.setItemMeta(blockStateMeta);
   }

   private boolean canPay(Player player, Map<EcoType, Double> payouts) {
      for (EcoType ecoType : payouts.keySet().stream().filter(element -> element.getType() == EconomyType.ITEM).collect(Collectors.toList())) {
         ItemStack currencyItem = ((ItemEconomy)this.plugin.getEcoHandler().getEcon(ecoType)).getItem();
         int freeSpace = 0;
         int maxStackSize = currencyItem.getMaxStackSize();

         for (int index = 0; index < 36; index++) {
            ItemStack slotItem = player.getInventory().getItem(index);
            if (slotItem == null || slotItem.getType().equals(Material.AIR)) {
               freeSpace += maxStackSize;
            } else if (slotItem.isSimilar(currencyItem) && slotItem.getAmount() < maxStackSize) {
               freeSpace += maxStackSize - slotItem.getAmount();
            }
         }

         if ((Double)payouts.get(ecoType) > freeSpace) {
            return false;
         }
      }

      return true;
   }

   private Map<ShopItem, Integer> getItems(Map<ShopItem, Integer> itemAmounts, Map<ShopItem, Sold> soldItems) {
      for (Entry entry : soldItems.entrySet()) {
         itemAmounts.merge((ShopItem)entry.getKey(), ((Sold)entry.getValue()).getAmount(), Integer::sum);
      }

      return itemAmounts;
   }

   private Map<EcoType, Double> getPrices(Map<ShopItem, Sold> soldItems) {
      HashMap<EcoType, Double> payouts = new HashMap<>();

      for (Entry entry : soldItems.entrySet()) {
         ((Sold)entry.getValue()).getPrices().forEach((economyType, payout) -> payouts.merge(economyType, payout, Double::sum));
      }

      return payouts;
   }

   private void sellItems(Map<ShopItem, Integer> itemAmounts, UUID uniqueId) {
      if (this.plugin.sellLimits) {
         itemAmounts.forEach((shopItem, amount) -> {
            if (shopItem.getLimitedSellMode() != 0) {
               this.plugin.getLimitedSellProvider().sellItems(shopItem, uniqueId, amount, true);
            }
         });
      }

      if (this.plugin.itemStock) {
         itemAmounts.forEach((shopItem, amount) -> {
            if (shopItem.isRefillStock()) {
               this.plugin.getLimitedStockProvider().sellItems(shopItem, uniqueId, amount);
            }
         });
      }

      if (this.plugin.dynamicPricing) {
         itemAmounts.forEach((shopItem, amount) -> {
            if (shopItem.isDynamicPricing()) {
               this.plugin.getDynamicPricingProvider().sellItem(shopItem.getItemPath(), amount);
            }
         });
      }
   }

   private Map<EcoType, Double> callPreTransactionEvent(Map<ShopItem, Integer> soldItems, Map<EcoType, Double> prices, Player player, int totalAmount) {
      PreTransactionEvent preTransactionEvent = new PreTransactionEvent(soldItems, prices, player, totalAmount, Transaction.Type.SELL_GUI_SCREEN);
      Bukkit.getPluginManager().callEvent(preTransactionEvent);
      if (preTransactionEvent.isCancelled()) {
         return null;
      }

      // Listeners may adjust the payout, but a null/NaN/negative value must never reach the
      // economy provider: deposit(-x) withdraws money from the seller.
      for (Double amount : preTransactionEvent.getPrices().values()) {
         if (amount == null || !Double.isFinite(amount) || amount < 0.0) {
            return null;
         }
      }

      return preTransactionEvent.getPrices();
   }

   @Override
   public Inventory getInventory() {
      return this.inv;
   }

   private static void loadItems(int contentSize) {
      for (String sectionId : ConfigManager.getGui().getConfigurationSection("menus.sellgui.items").getKeys(false)) {
         ArrayList slots = OnyxShop.getInstance()
            .calculateAmount
            .getSlots(ConfigManager.getGui().getString("menus.sellgui.items." + sectionId + ".slot", null));
         if (slots == null) {
            SendMessage.warnMessage("Invalid slot for item, skipping...");
            SendMessage.errorItemConfig("menus.sellgui.items." + sectionId);
         } else {
            LocalizedItemStack localizedItemStack = OnyxShop.getInstance()
               .createItem
               .createFillItem(ConfigManager.getGui().getConfigurationSection("menus.sellgui.items." + sectionId), null);

            for (int slotListIndex = slots.size() - 1; slotListIndex > -1; slotListIndex--) {
               int slot = (Integer)slots.get(slotListIndex);
               if (slot < contentSize && slot >= 0) {
                  staticItems.put(slot, localizedItemStack);
               } else {
                  SendMessage.warnMessage("Item slot " + slot + " is out of bounds for menu size of " + contentSize + ", skipping ...");
                  SendMessage.errorItemConfig("menus.sellgui.items." + sectionId);
               }
            }
         }
      }
   }

   public boolean isFillItem(int value) {
      return this.staticSlots.contains(value);
   }

}
