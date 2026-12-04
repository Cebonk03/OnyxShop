package com.onyxshop.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.economys.ItemEconomy;
import com.onyxshop.providers.items.CraftEngineHook;
import com.onyxshop.providers.items.ExecutableItemsHook;
import com.onyxshop.providers.items.MythicMobsHook;
import com.onyxshop.providers.spawners.UpgradeableSpawnersHook;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Inventory-side helpers for paying and receiving shop items: capacity checks,
 * stack splitting, and the actual {@code give}/overflow handling.
 *
 * <p>All methods must run on the thread that owns the player's inventory (main
 * server thread on Bukkit, the player's region thread on Folia). Items are never
 * mutated in place: new {@link ItemStack} copies are built and returned.</p>
 */
public class PlayerItems {
   private static final OnyxShop plugin = OnyxShop.getInstance();

   public PlayerItems() {
   }

   /**
    * Builds and delivers {@code totalAmount} of the shop item, tagging each stack
    * for the configured item providers.
    *
    * @return number of items that could not fit into the inventory
    */
   public static int giveItems(Player player, ShopItem shopItem, int totalAmount) {
      int maxStackSize = shopItem.getItemToGive().getMaxStackSize();
      double stackCount = (double)totalAmount / maxStackSize;
      int fullStacks = (int)Math.floor(stackCount);
      int slotCount = stackCount == Math.floor(stackCount) ? fullStacks : (int)Math.ceil(stackCount);
      int remaining = totalAmount;
      ItemStack[] stacks = new ItemStack[slotCount];
      if (fullStacks >= 1) {
         for (int stackIndex = 0; stackIndex < fullStacks; stackIndex++) {
            ItemStack stack = new ItemStack(shopItem.getItemToGive());
            if (!shopItem.getItgPlaceholders().isEmpty()) {
               PlaceholderAPIHook.parsePlaceholders(shopItem, stack, player);
            }

            stack.setAmount(maxStackSize);
            stacks[stackIndex] = stack;
            remaining -= maxStackSize;
         }
      }

      if (remaining >= 1) {
         ItemStack stack = new ItemStack(shopItem.getItemToGive());
         if (!shopItem.getItgPlaceholders().isEmpty()) {
            PlaceholderAPIHook.parsePlaceholders(shopItem, stack, player);
         }

         stack.setAmount(remaining);
         stacks[slotCount - 1] = stack;
      }

      for (TaggableItemType taggableItemType : shopItem.getTaggables()) {
         switch (taggableItemType) {
            case EXECUTABLE_ITEMS:
               stacks = Arrays.stream(stacks).map(element -> ExecutableItemsHook.tag(element, player)).collect(Collectors.toList()).toArray(new ItemStack[slotCount]);
               break;
            case UPGRADEABLE_SPAWNERS:
               stacks = Arrays.stream(stacks).map(element -> UpgradeableSpawnersHook.tag(element, player)).collect(Collectors.toList()).toArray(new ItemStack[slotCount]);
               break;
            case MYTHIC_MOBS_ITEM:
               stacks = Arrays.stream(stacks).map(element -> MythicMobsHook.tag(element, player)).collect(Collectors.toList()).toArray(new ItemStack[slotCount]);
               break;
            case CRAFT_ENGINE:
               stacks = Arrays.stream(stacks).map(element -> CraftEngineHook.tag(element, player)).collect(Collectors.toList()).toArray(new ItemStack[slotCount]);
         }
      }

      return addItems(player, stacks);
   }

   /**
    * Adds stacks to the inventory, dropping or reporting the overflow depending
    * on {@code dropItemsOnGround}.
    *
    * @return number of items that did not fit
    */
   private static int addItems(Player player, ItemStack[] stacks) {
      HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(stacks);
      int overflowAmount = 0;
      if (!overflow.isEmpty()) {
         if (OnyxShop.getInstance().dropItemsOnGround) {
            Location location = player.getLocation();
            World world = player.getWorld();

            for (ItemStack itemStack : overflow.values()) {
               world.dropItem(location, itemStack);
            }

            SendMessage.chatToPlayer(player, Lang.NOT_ENOUGH_SPACE_INSIDE_INVENTORY.get());
         } else {
            for (ItemStack itemStack : overflow.values()) {
               overflowAmount += itemStack.getAmount();
            }

            SendMessage.chatToPlayer(player, Lang.COULD_NOT_STORE_ALL_ITEMS.get().replace("%amount%", Integer.toString(overflowAmount)));
         }
      }

      player.updateInventory();
      return overflowAmount;
   }

   public static boolean canSell(ShopItem shopItem, Player player) {
      if (shopItem.isSellCommand() && !shopItem.isRequireItem()) {
         return true;
      } else {
         for (int slot = 0; slot < 36; slot++) {
            ItemStack itemStack = player.getInventory().getItem(slot);
            if (itemStack != null && !itemStack.getType().equals(Material.AIR) && shopItem.match(itemStack)) {
               return true;
            }
         }

         return false;
      }
   }

   public static ArrayList<ItemStack> getSellAble(ShopItem shopItem, Player player, int requestedAmount) {
      return getSellAble(shopItem, player, requestedAmount, true);
   }

   /**
    * Collects up to {@code requestedAmount} matching stacks from the inventory,
    * splitting the last stack when only part of it is sold.
    *
    * @param respectMaxSell when true the shop's max-sell cap is applied first
    */
   public static ArrayList<ItemStack> getSellAble(ShopItem shopItem, Player player, int requestedAmount, boolean respectMaxSell) {
      if (respectMaxSell && shopItem.isMaxSell(requestedAmount)) {
         requestedAmount = shopItem.getMaxSell();
      }

      ArrayList stacks = new ArrayList();

      for (int slot = 0; slot < 36; slot++) {
         if (requestedAmount <= 0) {
            break;
         }

         ItemStack itemStack = player.getInventory().getItem(slot);
         if (itemStack != null && !itemStack.getType().equals(Material.AIR) && shopItem.match(itemStack)) {
            if (requestedAmount < itemStack.getAmount()) {
               ItemStack partialStack = new ItemStack(itemStack);
               partialStack.setAmount(requestedAmount);
               stacks.add(partialStack);
               break;
            }

            stacks.add(itemStack);
            requestedAmount -= itemStack.getAmount();
         }
      }

      return stacks;
   }

   public static boolean canPay(Player player, EcoType ecoType, double amount) {
      int freeCapacity = 0;
      int maxStackSize = ((ItemEconomy)plugin.getEcoHandler().getEcon(ecoType)).getItem().getMaxStackSize();

      for (int slot = 0; slot < 36; slot++) {
         ItemStack itemStack = player.getInventory().getItem(slot);
         if (itemStack == null || itemStack.getType().equals(Material.AIR)) {
            freeCapacity += maxStackSize;
         } else if (itemStack.isSimilar(((ItemEconomy)plugin.getEcoHandler().getEcon(ecoType)).getItem()) && itemStack.getAmount() < maxStackSize) {
            freeCapacity += maxStackSize - itemStack.getAmount();
         }
      }

      return freeCapacity >= amount;
   }

   public static boolean canBuy(Player player, ShopItem shopItem) {
      return player.getInventory().firstEmpty() != -1
         || Arrays.stream(player.getInventory().getContents())
            .anyMatch(element -> element != null && element.isSimilar(shopItem.getItemToGive()) && element.getAmount() < element.getMaxStackSize());
   }

   public static int getFinalAmount(ShopItem shopItem, Player player, int amount) {
      return getFinalAmount(shopItem, player, amount, true);
   }

   /**
    * Caps a requested amount by free inventory capacity (unless overflow items
    * may drop) and then by the shop's max-buy rule.
    *
    * @param respectMaxBuy when true the shop's max-buy cap is applied last
    */
   public static int getFinalAmount(ShopItem shopItem, Player player, int amount, boolean respectMaxBuy) {
      int freeCapacity = 0;
      int maxStackSize = shopItem.getItemToGive().getMaxStackSize();
      List contents = Arrays.asList(player.getInventory().getContents());

      for (int slot = 0; slot < 36; slot++) {
         ItemStack itemStack = (ItemStack)contents.get(slot);
         if (itemStack == null || itemStack.getType().equals(Material.AIR)) {
            freeCapacity += maxStackSize;
         } else if (itemStack.isSimilar(shopItem.getItemToGive()) && itemStack.getAmount() < maxStackSize) {
            freeCapacity += maxStackSize - itemStack.getAmount();
         }
      }

      // max-buy is a purchase cap, not only an inventory-capacity cap. The old ternary
      // returned the raw request whenever dropItemsOnGround was enabled, bypassing max-buy.
      int result = plugin.dropItemsOnGround ? amount : Math.min(amount, freeCapacity);
      if (respectMaxBuy && shopItem.isMaxBuy(result)) {
         result = shopItem.getMaxBuy();
      }

      return result;
   }

   public static String getRawDisplayName(Material material, ItemMeta itemMeta) {
      if (itemMeta.hasDisplayName()) {
         return plugin.getMetaUtils().getRawDisplayName(itemMeta);
      } else {
         return ServerInfo.supportsComponents() && itemMeta.hasItemName() ? plugin.getMetaUtils().getRawItemName(itemMeta) : plugin.getMaterialName(material.name());
      }
   }

   public static String getDisplayName(ItemMeta itemMeta) {
      if (itemMeta.hasDisplayName()) {
         return plugin.getMetaUtils().getRawDisplayName(itemMeta);
      } else {
         return ServerInfo.supportsComponents() && itemMeta.hasItemName() ? plugin.getMetaUtils().getRawItemName(itemMeta) : null;
      }
   }

   public static boolean hasCustomName(ItemMeta itemMeta) {
      return itemMeta.hasDisplayName() || ServerInfo.supportsComponents() && itemMeta.hasItemName();
   }
}
