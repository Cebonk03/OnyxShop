package com.onyxshop.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.api.events.PostTransactionEvent;
import com.onyxshop.api.events.PreTransactionEvent;
import com.onyxshop.api.objects.BuyPrice;
import com.onyxshop.api.objects.PlayerPriceModifier;
import com.onyxshop.api.objects.SellPrice;
import com.onyxshop.api.objects.SellPrices;
import com.onyxshop.api.objects.TransactionResult;
import com.onyxshop.api.prices.AdvancedBuyPrice;
import com.onyxshop.api.prices.AdvancedSellPrice;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.PriceModifierType;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.TransactionMenu;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.providers.EconomyProvider;
import com.onyxshop.providers.LimitedSellProvider;
import com.onyxshop.providers.LimitedStockProvider;
import com.onyxshop.util.CommandHelper;
import com.onyxshop.util.CommandType;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.EconomyType;
import com.onyxshop.util.PermissionsCache;
import com.onyxshop.util.PlayerItems;
import com.onyxshop.util.Transaction;
import com.onyxshop.util.cache.Sold;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Static facade for third-party plugins. All methods must be called on the server thread unless
 * the underlying provider documents otherwise; the plugin instance is set on enable and cleared
 * on disable.
 */
public class OnyxShopHook {
   private static OnyxShop plugin;

   public OnyxShopHook(OnyxShop plugin) {
      OnyxShopHook.setPlugin(plugin);
   }

   /** Binds the static facade to the active plugin instance; called on every enable. */
   public static void setPlugin(OnyxShop plugin) {
      OnyxShopHook.plugin = plugin;
   }

   public static boolean isSellAble(ShopItem shopItem) {
      return shopItem.isSellAble();
   }

   @Deprecated
   @Nullable
   public static Double getItemSellPrice(ItemStack itemStack) {
      ShopItem shopItem = plugin.createItem.matchShopItem(itemStack);
      return shopItem == null ? null : shopItem.getSellPrice(itemStack);
   }

   @Deprecated
   @Nullable
   public static Double getItemSellPrice(Player player, ItemStack itemStack) {
      ShopItem shopItem = plugin.createItem.matchShopItem(player, itemStack, Transaction.Mode.SELL);
      return shopItem == null ? null : shopItem.getSellPrice(player, itemStack);
   }

   @Deprecated
   @Nullable
   public static Double getItemBuyPrice(ItemStack itemStack) {
      ShopItem shopItem = plugin.createItem.matchShopItem(itemStack);
      return shopItem == null ? null : shopItem.getBuyPrice(itemStack.getAmount());
   }

   @Deprecated
   @Nullable
   public static Double getItemBuyPrice(Player player, ItemStack itemStack) {
      ShopItem shopItem = plugin.createItem.matchShopItem(player, itemStack, Transaction.Mode.BUY);
      return shopItem == null ? null : shopItem.getBuyPrice(player, itemStack.getAmount());
   }

   public static Double getItemSellPrice(ShopItem shopItem, ItemStack itemStack) {
      return shopItem.getSellPrice(itemStack);
   }

   public static Double getItemSellPrice(ShopItem shopItem, ItemStack itemStack, int amount, int alreadySold) {
      return shopItem.getSellPrice(itemStack, amount, alreadySold);
   }

   public static Double getItemSellPrice(ShopItem shopItem, ItemStack itemStack, Player player) {
      return shopItem.getSellPrice(player, itemStack);
   }

   public static Double getItemSellPrice(ShopItem shopItem, ItemStack itemStack, Player player, int amount, int alreadySold) {
      return shopItem.getSellPrice(player, itemStack, amount, alreadySold);
   }

   /**
    * Prices selling the given stack without moving it. Returns empty when the stack does not match
    * a shop item, the item is not sellable, its min/max or stock/sell limits are violated, or the
    * player lacks access.
    *
    * @param offlinePlayer the seller, online or offline
    * @param itemStack the stack to price
    * @return the sale price, or empty when the sale is not possible
    */
   public static Optional<SellPrice> getSellPrice(OfflinePlayer offlinePlayer, ItemStack itemStack) {
      Objects.requireNonNull(itemStack, "Item cannot be null");
      Objects.requireNonNull(offlinePlayer, "Player cannot be null");
      boolean online = offlinePlayer.isOnline();
      int amount = itemStack.getAmount();
      ShopItem shopItem = !online ? getShopItem(itemStack) : plugin.createItem.matchShopItem((Player)offlinePlayer, itemStack, Transaction.Mode.SELL);
      if (shopItem == null || !shopItem.isSellAble()) {
         return Optional.empty();
      } else if (shopItem.isMaxSell(amount)) {
         return Optional.empty();
      } else if (shopItem.isMinSell(amount)) {
         return Optional.empty();
      } else {
         if (shopItem.getLimitedSellMode() != 0) {
            int sellLimit = getSellLimit(shopItem, offlinePlayer.getUniqueId());
            if (amount > sellLimit) {
               return Optional.empty();
            }
         }

         SellPrice sellPrice;
         if (shopItem.isASellPricing()) {
            Map prices = !online
               ? shopItem.getASellPrice().getSellPrices(shopItem.getASellPrice().isAll() ? null : shopItem.getASellPrice().getTypes().get(0), itemStack, amount, 0)
               : shopItem.getASellPrice()
                  .getSellPrices(
                     shopItem.getASellPrice().isAll() ? null : shopItem.getASellPrice().getTypes().get(0), (Player)offlinePlayer, itemStack, amount, 0, shopItem.getSellModifiers()
                  );
            sellPrice = new SellPrice(offlinePlayer, amount, shopItem, prices);
         } else {
            double unitPrice = !online ? shopItem.getSellPrice(itemStack, amount, 0) : shopItem.getSellPrice((Player)offlinePlayer, itemStack, amount, 0);
            sellPrice = new SellPrice(offlinePlayer, amount, shopItem, shopItem.getEcoType(), unitPrice);
         }

         return Optional.of(sellPrice);
      }
   }

   /**
    * Prices a batch of stacks without consuming them, merging the payout per economy.
    *
    * @param offlinePlayer the seller, online or offline
    * @param itemStacks the stacks to price; shop items that fail their min/max or sell limits are
    *     omitted from the result
    * @return the aggregated sale
    */
   public static SellPrices getSellPrices(OfflinePlayer offlinePlayer, ItemStack... itemStacks) {
      Objects.requireNonNull(offlinePlayer, "Player cannot be null");
      Objects.requireNonNull(itemStacks, "Items cannot be null");
      boolean online = offlinePlayer.isOnline();
      HashMap<ShopItem, Sold> soldByShopItem = new HashMap<>();
      HashMap<EcoType, Double> totalPrices = new HashMap<>();

      for (ItemStack itemStack : itemStacks) {
         if (itemStack != null && itemStack.getType() != Material.AIR) {
            ShopItem shopItem = !online ? plugin.createItem.matchShopItem(itemStack) : plugin.createItem.matchShopItem((Player)offlinePlayer, itemStack, Transaction.Mode.SELL);
            if (shopItem != null && shopItem.isSellAble()) {
               Sold sold = soldByShopItem.computeIfAbsent(shopItem, matchedShopItem -> new Sold());
               int amount = sold.getAmount();
               if (!shopItem.isMaxSell(itemStack.getAmount() + amount)) {
                  if (shopItem.getLimitedSellMode() != 0) {
                     int sellLimit = getSellLimit(shopItem, offlinePlayer.getUniqueId());
                     if (itemStack.getAmount() + amount > sellLimit) {
                        continue;
                     }
                  }

                  Map<EcoType, Double> itemPrices;
                  if (shopItem.isASellPricing()) {
                     itemPrices = !online
                        ? shopItem.getASellPrice()
                           .getSellPrices(shopItem.getASellPrice().isAll() ? null : shopItem.getASellPrice().getTypes().get(0), itemStack, itemStack.getAmount(), amount)
                        : shopItem.getASellPrice()
                           .getSellPrices(
                              shopItem.getASellPrice().isAll() ? null : shopItem.getASellPrice().getTypes().get(0),
                              (Player)offlinePlayer,
                              itemStack,
                              itemStack.getAmount(),
                              amount,
                              shopItem.getSellModifiers()
                           );
                     itemPrices.forEach((economyType, price) -> totalPrices.merge(economyType, price, Double::sum));
                  } else {
                     double price = !online ? shopItem.getSellPrice(itemStack, itemStack.getAmount(), amount) : shopItem.getSellPrice((Player)offlinePlayer, itemStack, itemStack.getAmount(), amount);
                     totalPrices.merge(shopItem.getEcoType(), price, Double::sum);
                     itemPrices = Collections.singletonMap(shopItem.getEcoType(), price);
                  }

                  sold.addValues(itemStack.getAmount(), itemPrices);
               }
            }
         }
      }

      for (Entry<ShopItem, Sold> soldEntry : new HashSet<>(soldByShopItem.entrySet())) {
         if (soldEntry.getKey().isMinSell(soldEntry.getValue().getAmount())) {
            soldByShopItem.remove(soldEntry.getKey());
            soldEntry.getValue().getPrices().forEach((economyType, soldPrice) -> totalPrices.compute(economyType, (ignoredKey, currentTotal) -> {
               double remaining = currentTotal - soldPrice;
               return remaining <= 0.0 ? null : remaining;
            }));
         }
      }

      return new SellPrices(offlinePlayer, soldByShopItem.entrySet().stream().collect(Collectors.toMap(Entry::getKey, soldEntry -> soldEntry.getValue().getAmount())), totalPrices);
   }

   /**
    * Prices a sale of several stacks, capping each shop item at its stock and sell limits.
    *
    * @param offlinePlayer the seller, online or offline
    * @param itemStacks the stacks being sold; when {@code emitRemainders} is {@code true} this
    *     array is mutated in place so each entry holds the part of the stack that was not sold
    *     ({@code null} entries were sold completely)
    * @param emitRemainders whether to replace consumed entries with reduced remainder stacks
    * @return the aggregated sale, containing only shop items that passed their minimum amount
    */
   public static SellPrices getCutSellPrices(OfflinePlayer offlinePlayer, ItemStack[] itemStacks, boolean emitRemainders) {
      Objects.requireNonNull(offlinePlayer, "Player cannot be null");
      Objects.requireNonNull(itemStacks, "Items cannot be null");
      boolean online = offlinePlayer.isOnline();
      HashMap<ShopItem, Sold> soldByShopItem = new HashMap<>();
      HashMap<EcoType, Double> totalPrices = new HashMap<>();

      for (int slotIndex = 0; slotIndex < itemStacks.length; slotIndex++) {
         ItemStack itemStack = itemStacks[slotIndex];
         if (itemStack != null && itemStack.getType() != Material.AIR) {
            ShopItem shopItem = !online ? plugin.createItem.matchShopItem(itemStack) : plugin.createItem.matchShopItem((Player)offlinePlayer, itemStack, Transaction.Mode.SELL);
            if (shopItem != null && shopItem.isSellAble()) {
               Sold sold = soldByShopItem.computeIfAbsent(shopItem, matchedShopItem -> new Sold());
               int amount = sold.getAmount();
               int maxSell = getMaxSell(shopItem, itemStack.getAmount(), amount);
               if (maxSell >= 1) {
                  maxSell = getSellLimit(shopItem, offlinePlayer.getUniqueId(), maxSell, amount);
                  if (maxSell >= 1) {
                     Map<EcoType, Double> itemPrices;
                     if (shopItem.isASellPricing()) {
                        itemPrices = !online
                           ? shopItem.getASellPrice()
                              .getSellPrices(shopItem.getASellPrice().isAll() ? null : shopItem.getASellPrice().getTypes().get(0), itemStack, maxSell, amount)
                           : shopItem.getASellPrice()
                              .getSellPrices(
                                 shopItem.getASellPrice().isAll() ? null : shopItem.getASellPrice().getTypes().get(0),
                                 (Player)offlinePlayer,
                                 itemStack,
                                 maxSell,
                                 amount,
                                 shopItem.getSellModifiers()
                              );
                        itemPrices.forEach((economyType, price) -> totalPrices.merge(economyType, price, Double::sum));
                     } else {
                        double price = !online ? shopItem.getSellPrice(itemStack, maxSell, amount) : shopItem.getSellPrice((Player)offlinePlayer, itemStack, maxSell, amount);
                        totalPrices.merge(shopItem.getEcoType(), price, Double::sum);
                        itemPrices = Collections.singletonMap(shopItem.getEcoType(), price);
                     }

                     sold.addValues(maxSell, itemPrices);
                     if (!shopItem.isSellCommand() || shopItem.isRequireItem()) {
                        sold.addIndex(slotIndex);
                     }
                  }
               }
            }
         }
      }

      for (Entry<ShopItem, Sold> soldEntry : new HashSet<>(soldByShopItem.entrySet())) {
         if (soldEntry.getKey().isMinSell(soldEntry.getValue().getAmount())) {
            soldByShopItem.remove(soldEntry.getKey());
            soldEntry.getValue().getPrices().forEach((economyType, soldPrice) -> totalPrices.compute(economyType, (ignoredKey, currentTotal) -> {
               double remaining = currentTotal - soldPrice;
               return remaining <= 0.0 ? null : remaining;
            }));
         } else if (emitRemainders) {
            int amount = soldEntry.getValue().getAmount();

            for (Integer stackIndex : soldEntry.getValue().getIndexes()) {
               if (amount < itemStacks[stackIndex].getAmount()) {
                  ItemStack remainder = new ItemStack(itemStacks[stackIndex]);
                  remainder.setAmount(remainder.getAmount() - amount);
                  itemStacks[stackIndex] = remainder;
                  break;
               }

               amount -= itemStacks[stackIndex].getAmount();
               itemStacks[stackIndex] = null;
            }
         }
      }

      return new SellPrices(offlinePlayer, soldByShopItem.entrySet().stream().collect(Collectors.toMap(Entry::getKey, soldEntry -> soldEntry.getValue().getAmount())), totalPrices);
   }

   @Deprecated
   public static TransactionResult sellItem(Player player, ShopItem shopItem, int amount) {
      return sellItem(player, shopItem, amount, false, false, true, false);
   }

   public static TransactionResult sellItem(Player player, ShopItem shopItem, int amount, @NotNull String customTypeId) {
      return sellItem(player, shopItem, amount, false, false, true, false, customTypeId);
   }

   @Deprecated
   public static TransactionResult sellItem(Player player, ShopItem shopItem, int amount, boolean checkPermissions, boolean enforceRequirements) {
      return sellItem(player, shopItem, amount, checkPermissions, enforceRequirements, true, false);
   }

   public static TransactionResult sellItem(Player player, ShopItem shopItem, int amount, boolean checkPermissions, boolean enforceRequirements, @NotNull String customTypeId) {
      return sellItem(player, shopItem, amount, checkPermissions, enforceRequirements, true, false, customTypeId);
   }

   @Deprecated
   public static TransactionResult sellItem(
      Player player, ShopItem shopItem, int amount, boolean checkPermissions, boolean enforceRequirements, boolean sellAsMuchAsPossible, boolean sendFeedback
   ) {
      return sellItem(player, shopItem, amount, checkPermissions, enforceRequirements, sellAsMuchAsPossible, sendFeedback, "Unknown");
   }

   /**
    * Sells up to {@code amount} of the item, firing the pre/post transaction events.
    *
    * @param player the seller, who must be online
    * @param shopItem the shop item to sell
    * @param amount the requested quantity; must be at least 1
    * @param checkPermissions whether to enforce the section's shop permission
    * @param enforceRequirements whether to enforce the item's requirements
    * @param sellAsMuchAsPossible when {@code true}, sells as much as the player actually has
    *     (bounded by stock/limits) instead of failing when the full amount is unavailable
    * @param sendFeedback whether to send chat and sound feedback to the player
    * @param customTypeId the caller-supplied id attached to the transaction type
    * @return the transaction outcome; the amount and prices in it reflect what was actually sold
    */
   public static TransactionResult sellItem(
      Player player, ShopItem shopItem, int amount, boolean checkPermissions, boolean enforceRequirements, boolean sellAsMuchAsPossible, boolean sendFeedback, @NotNull String customTypeId
   ) {
      // The live API can be called from any thread. Serialize the limit read, payout and limit
      // decrement with the same lock the menu/command flows use, or two callers can both pass
      // the check and be paid past a global sell limit on Folia.
      synchronized (getSellLock()) {
         return sellItemUnlocked(player, shopItem, amount, checkPermissions, enforceRequirements, sellAsMuchAsPossible, sendFeedback, customTypeId);
      }
   }

   private static Object getSellLock() {
      OnyxShop instance = plugin;
      return instance != null && instance.sellLimits && instance.getLimitedSellProvider() != null
         ? instance.getLimitedSellProvider().getSellLock()
         : OnyxShopHook.class;
   }

   private static TransactionResult sellItemUnlocked(
      Player player, ShopItem shopItem, int amount, boolean checkPermissions, boolean enforceRequirements, boolean sellAsMuchAsPossible, boolean sendFeedback, @NotNull String customTypeId
   ) {
      Objects.requireNonNull(player, "Player cannot be null");
      Objects.requireNonNull(shopItem, "ShopItem cannot be null");
      if (amount < 1) {
         throw new NullPointerException("Amount cannot be less then 1");
      } else if (!player.isOnline()) {
         throw new NullPointerException("Target player should be online");
      } else if (shopItem.hasItemError()) {
         return new TransactionResult(Transaction.Result.ITEM_ERROR);
      } else if (shopItem.isDisplayItem()) {
         return new TransactionResult(Transaction.Result.DISPLAY_ITEM);
      } else if (!shopItem.isSellAble()) {
         return new TransactionResult(Transaction.Result.NEGATIVE_ITEM_PRICE);
      } else if (!checkPermissions || PermissionsCache.hasPermission(player, "OnyxShop.shop." + shopItem.section) && shopItem.canPurchase(player, "shop", !sendFeedback)) {
         if (enforceRequirements && !shopItem.meetsRequirements(player, !sendFeedback)) {
            return new TransactionResult(Transaction.Result.REQUIREMENTS_FAILED);
         } else {
            ArrayList<ItemStack> itemStacks = null;
            HashMap<EcoType, Double> payout = new HashMap<>();
            if (sellAsMuchAsPossible
               ? PlayerItems.canSell(shopItem, player)
               : (itemStacks = PlayerItems.getSellAble(shopItem, player, amount, false)).stream().mapToInt(ItemStack::getAmount).sum() >= amount) {
               if (shopItem.getLimitedSellMode() != 0) {
                  int sellLimit = getSellLimit(shopItem, player.getUniqueId());
                  if (sellAsMuchAsPossible) {
                     amount = Math.min(amount, sellLimit);
                  }

                  if (sellAsMuchAsPossible ? amount <= 0 : sellLimit < amount) {
                     if (sendFeedback) {
                        SendMessage.chatToPlayer(player, Lang.LIMITED_ITEM_SELL_AMOUNT.get(player));
                     }

                     callPostS(shopItem, player, amount, payout, Transaction.Result.REACHED_SELL_LIMIT);
                     return new TransactionResult(Transaction.Result.REACHED_SELL_LIMIT);
                  }
               }

               amount = sellAsMuchAsPossible
                  ? (itemStacks = PlayerItems.getSellAble(shopItem, player, amount, true)).stream().mapToInt(ItemStack::getAmount).sum()
                  : amount;
               if (!sellAsMuchAsPossible && shopItem.isMaxSell(amount)) {
                  callPostS(shopItem, player, amount, payout, Transaction.Result.TO_MANY_ITEMS);
                  return new TransactionResult(Transaction.Result.TO_MANY_ITEMS);
               } else if (shopItem.isMinSell(amount)) {
                  if (sendFeedback) {
                     SendMessage.chatToPlayer(
                        player,
                        Lang.NOT_ENOUGH_ITEMS_TO_SELL
                           .get(player)
                           .replace("%min-sell%", String.valueOf(shopItem.getMinSell()))
                           .replace("%quantity%", String.valueOf(amount))
                     );
                  }

                  callPostS(shopItem, player, amount, payout, Transaction.Result.NOT_ENOUGH_ITEMS);
                  return new TransactionResult(Transaction.Result.NOT_ENOUGH_ITEMS);
               } else {
                  int processedAmount = 0;

                  for (ItemStack itemStack : itemStacks) {
                     // alreadySold is the amount sold *before* this stack; every other sell path
                     // passes it that way. Pre-counting the current stack shifts dynamic pricing
                     // up one stack per iteration and underpays bulk API sells.
                     int soldBefore = processedAmount;
                     if (shopItem.isASellPricing()) {
                        for (Entry<EcoType, Double> priceEntry : shopItem.getASellPrice()
                           .getSellPrices(null, player, itemStack, itemStack.getAmount(), soldBefore, shopItem.getSellModifiers())
                           .entrySet()) {
                           payout.merge(priceEntry.getKey(), priceEntry.getValue(), Double::sum);
                        }
                     } else {
                        payout.merge(
                           shopItem.getEcoType(),
                           shopItem.getSellPrice(player, itemStack, itemStack.getAmount(), soldBefore),
                           Double::sum
                        );
                     }

                     processedAmount += itemStack.getAmount();
                  }

                  if (payout.entrySet()
                     .stream()
                     .anyMatch(
                        priceEntry -> priceEntry.getKey().getType() == EconomyType.ITEM
                           && !PlayerItems.canPay(player, priceEntry.getKey(), priceEntry.getValue())
                     )) {
                     if (sendFeedback) {
                        SendMessage.chatToPlayer(player, Lang.CANNOT_STORE_PAYMENT.get(player));
                     }

                     callPostS(shopItem, player, amount, payout, Transaction.Result.CANT_STORE_PAYMENT);
                     return new TransactionResult(Transaction.Result.CANT_STORE_PAYMENT);
                  } else {
                     PreTransactionEvent preTransactionEvent = new PreTransactionEvent(Collections.singletonMap(shopItem, amount), payout, player, amount, Transaction.Type.API_SELL);
                     Bukkit.getPluginManager().callEvent(preTransactionEvent);
                     Map prices = preTransactionEvent.getPrices();
                     if (preTransactionEvent.isCancelled()) {
                        callPostS(shopItem, player, amount, prices, Transaction.Result.TRANSACTION_CANCELLED);
                        return new TransactionResult(Transaction.Result.TRANSACTION_CANCELLED);
                     } else if (!arePricesValid(prices)) {
                        // A listener is allowed to change the payout, not to turn it into a
                        // negative deposit (which withdraws money from the seller).
                        callPostS(shopItem, player, amount, prices, Transaction.Result.NEGATIVE_ITEM_PRICE);
                        return new TransactionResult(Transaction.Result.NEGATIVE_ITEM_PRICE, prices, amount);
                     } else {
                        plugin.getEcoHandler().deposit(prices, player);
                        if (shopItem.isSellCommand()) {
                           CommandHelper.executeCommandItem(shopItem, player, CommandType.SELL, prices.toString(), amount);
                        }

                        if (!shopItem.isSellCommand() || shopItem.isRequireItem()) {
                           itemStacks.forEach(stack -> player.getInventory().removeItem(new ItemStack[]{stack}));
                        }

                        if (shopItem.getLimitedSellMode() != 0) {
                           sellItemLimit(shopItem, player.getUniqueId(), amount);
                        }

                        if (shopItem.isRefillStock()) {
                           sellItemStock(shopItem, player.getUniqueId(), amount);
                        }

                        if (shopItem.isDynamicPricing()) {
                           sellItem(shopItem, amount);
                        }

                        if (sendFeedback) {
                           SendMessage.sendTransactionMessage(
                              player,
                              amount,
                              prices,
                              shopItem,
                              Transaction.Mode.SELL,
                              Transaction.Type.API_SELL.withCustomType(customTypeId),
                              shopItem.isSellCommand() && !shopItem.isRequireItem()
                           );
                        }

                        callPostS(shopItem, player, amount, prices, shopItem.isSellCommand() ? Transaction.Result.SUCCESS_COMMANDS_EXECUTED : Transaction.Result.SUCCESS);
                        return new TransactionResult(
                           shopItem.isSellCommand() ? Transaction.Result.SUCCESS_COMMANDS_EXECUTED : Transaction.Result.SUCCESS, prices, amount
                        );
                     }
                  }
               }
            } else {
               if (sendFeedback) {
                  SendMessage.chatToPlayer(player, Lang.NO_ITEM_FOUND.get(player));
               }

               callPostS(shopItem, player, amount, payout, Transaction.Result.NO_ITEMS_FOUND);
               return new TransactionResult(Transaction.Result.NO_ITEMS_FOUND);
            }
         }
      } else {
         return new TransactionResult(Transaction.Result.NO_PERMISSIONS);
      }
   }

   public static boolean isBuyAble(ShopItem shopItem) {
      return shopItem.isBuyAble();
   }

   @Deprecated
   public static Double getItemBuyPrice(ShopItem shopItem, ItemStack itemStack) {
      return shopItem.getBuyPrice(itemStack.getAmount());
   }

   @Deprecated
   public static Double getItemBuyPrice(ShopItem shopItem, ItemStack itemStack, Player player) {
      return shopItem.getBuyPrice(player, itemStack.getAmount());
   }

   public static double getItemBuyPrice(ShopItem shopItem, int amount) {
      return shopItem.getBuyPrice(amount);
   }

   public static double getItemBuyPrice(ShopItem shopItem, Player player, int amount) {
      return shopItem.getBuyPrice(player, amount);
   }

   /**
    * Prices buying the given stack without moving any items or money. Returns empty when the stack
    * does not match a shop item, the item is not buyable, its min/max or stock limits are violated,
    * or the player lacks access.
    *
    * @param offlinePlayer the buyer, online or offline
    * @param itemStack the stack to price
    * @return the purchase price, or empty when the purchase is not possible
    */
   public static Optional<BuyPrice> getBuyPrice(OfflinePlayer offlinePlayer, ItemStack itemStack) {
      Objects.requireNonNull(itemStack, "Item cannot be null");
      Objects.requireNonNull(offlinePlayer, "Player cannot be null");
      boolean online = offlinePlayer.isOnline();
      int amount = itemStack.getAmount();
      ShopItem shopItem = !online ? getShopItem(itemStack) : plugin.createItem.matchShopItem((Player)offlinePlayer, itemStack, Transaction.Mode.BUY);
      if (shopItem == null || !shopItem.isBuyAble()) {
         return Optional.empty();
      } else if (shopItem.isMaxBuy(itemStack.getAmount())) {
         return Optional.empty();
      } else if (shopItem.isMinBuy(itemStack.getAmount())) {
         return Optional.empty();
      } else {
         if (shopItem.getLimitedStockMode() != 0) {
            int itemStock = getItemStock(shopItem, offlinePlayer.getUniqueId());
            if (amount > itemStock) {
               return Optional.empty();
            }
         }

         BuyPrice buyPrice;
         if (shopItem.isABuyPricing()) {
            Map prices = !online
               ? shopItem.getABuyPrice().getBuyPrices(shopItem.getABuyPrice().isAll() ? null : shopItem.getABuyPrice().getTypes().get(0), amount)
               : shopItem.getABuyPrice()
                  .getBuyPrices(shopItem.getABuyPrice().isAll() ? null : shopItem.getABuyPrice().getTypes().get(0), (Player)offlinePlayer, amount, shopItem.getBuyModifiers());
            buyPrice = new BuyPrice(offlinePlayer, amount, shopItem, prices);
         } else {
            double unitPrice = !online ? shopItem.getBuyPrice(amount) : shopItem.getBuyPrice((Player)offlinePlayer, amount);
            buyPrice = new BuyPrice(offlinePlayer, amount, shopItem, shopItem.getEcoType(), unitPrice);
         }

         return Optional.of(buyPrice);
      }
   }

   public static boolean hasMultipleBuyPrices(ShopItem shopItem) {
      return shopItem.isABuyPricing();
   }

   public static AdvancedBuyPrice getMultipleBuyPrices(ShopItem shopItem) {
      return new AdvancedBuyPrice(shopItem);
   }

   public static boolean hasMultipleSellPrices(ShopItem shopItem) {
      return shopItem.isASellPricing();
   }

   public static AdvancedSellPrice getMultipleSellPrices(ShopItem shopItem) {
      return new AdvancedSellPrice(shopItem);
   }

   @Deprecated
   public static TransactionResult purchaseItem(Player player, ShopItem shopItem, int amount) {
      return purchaseItem(player, shopItem, amount, false, false, true, false);
   }

   public static TransactionResult purchaseItem(Player player, ShopItem shopItem, int amount, @NotNull String customTypeId) {
      return purchaseItem(player, shopItem, amount, false, false, true, false, customTypeId);
   }

   @Deprecated
   public static TransactionResult purchaseItem(Player player, ShopItem shopItem, int amount, boolean checkPermissions, boolean enforceRequirements) {
      return purchaseItem(player, shopItem, amount, checkPermissions, enforceRequirements, true, false);
   }

   public static TransactionResult purchaseItem(Player player, ShopItem shopItem, int amount, boolean checkPermissions, boolean enforceRequirements, @NotNull String customTypeId) {
      return purchaseItem(player, shopItem, amount, checkPermissions, enforceRequirements, true, false, customTypeId);
   }

   @Deprecated
   public static TransactionResult purchaseItem(
      Player player, ShopItem shopItem, int amount, boolean checkPermissions, boolean enforceRequirements, boolean buyAsMuchAsPossible, boolean sendFeedback
   ) {
      return purchaseItem(player, shopItem, amount, checkPermissions, enforceRequirements, buyAsMuchAsPossible, sendFeedback, "Unknown");
   }

   /**
    * Purchases up to {@code amount} of the item, firing the pre/post transaction events.
    *
    * @param player the buyer, who must be online
    * @param shopItem the shop item to buy
    * @param amount the requested quantity; must be at least 1
    * @param checkPermissions whether to enforce the section's shop permission
    * @param enforceRequirements whether to enforce the item's requirements
    * @param buyAsMuchAsPossible when {@code true}, buys as many as the player can afford and hold
    *     instead of failing when the full amount is unavailable
    * @param sendFeedback whether to send chat and sound feedback to the player
    * @param customTypeId the caller-supplied id attached to the transaction type
    * @return the transaction outcome; the amount and prices in it reflect what was actually bought
    */
   public static TransactionResult purchaseItem(
      Player player, ShopItem shopItem, int amount, boolean checkPermissions, boolean enforceRequirements, boolean buyAsMuchAsPossible, boolean sendFeedback, @NotNull String customTypeId
   ) {
      Objects.requireNonNull(player, "Player cannot be null");
      Objects.requireNonNull(shopItem, "ShopItem cannot be null");
      if (amount < 1) {
         throw new NullPointerException("Amount cannot be less then 1");
      } else if (!player.isOnline()) {
         throw new NullPointerException("Target player should be online");
      } else if (shopItem.hasItemError()) {
         return new TransactionResult(Transaction.Result.ITEM_ERROR);
      } else if (shopItem.isDisplayItem()) {
         return new TransactionResult(Transaction.Result.DISPLAY_ITEM);
      } else if (!shopItem.isBuyAble()) {
         return new TransactionResult(Transaction.Result.NEGATIVE_ITEM_PRICE);
      } else if (!checkPermissions || PermissionsCache.hasPermission(player, "OnyxShop.shop." + shopItem.section) && shopItem.canPurchase(player, "shop", !sendFeedback)) {
         if (enforceRequirements && !shopItem.meetsRequirements(player, !sendFeedback)) {
            return new TransactionResult(Transaction.Result.REQUIREMENTS_FAILED);
         } else {
            HashMap payout = new HashMap();
            if (buyAsMuchAsPossible
               ? plugin.dropItemsOnGround || PlayerItems.canBuy(player, shopItem)
               : PlayerItems.getFinalAmount(shopItem, player, amount, false) >= amount) {
               amount = buyAsMuchAsPossible ? PlayerItems.getFinalAmount(shopItem, player, amount, true) : amount;
               if (!buyAsMuchAsPossible && shopItem.isMaxBuy(amount)) {
                  callPostB(shopItem, player, amount, payout, Transaction.Result.TO_MANY_ITEMS);
                  return new TransactionResult(Transaction.Result.TO_MANY_ITEMS);
               } else if (shopItem.isMinBuy(amount)) {
                  if (sendFeedback) {
                     SendMessage.chatToPlayer(player, Lang.NOT_ENOUGH_ITEMS_TO_BUY.get(player).replace("%min-buy%", String.valueOf(shopItem.getMinBuy())));
                  }

                  callPostB(shopItem, player, amount, payout, Transaction.Result.NOT_ENOUGH_ITEMS);
                  return new TransactionResult(Transaction.Result.NOT_ENOUGH_ITEMS);
               } else {
                  if (shopItem.getLimitedStockMode() != 0) {
                     int itemStock = getItemStock(shopItem, player.getUniqueId());
                     if (buyAsMuchAsPossible) {
                        amount = Math.min(amount, itemStock);
                     }

                     if (buyAsMuchAsPossible ? amount <= 0 : itemStock < amount) {
                        if (sendFeedback) {
                           SendMessage.chatToPlayer(player, Lang.NOT_ENOUGH_STOCK_AVAILABLE.get(player));
                           plugin.getSoundEffects().insufficientStock(player);
                        }

                        callPostB(shopItem, player, amount, payout, Transaction.Result.NO_ITEM_STOCK_LEFT);
                        return new TransactionResult(Transaction.Result.NO_ITEM_STOCK_LEFT);
                     }
                  }

                  PreTransactionEvent preTransactionEvent = new PreTransactionEvent(
                     Collections.singletonMap(shopItem, amount),
                     shopItem.isABuyPricing()
                        ? shopItem.getABuyPrice().getBuyPrices(null, player, amount, shopItem.getBuyModifiers())
                        : Collections.singletonMap(shopItem.getEcoType(), shopItem.getBuyPrice(player, amount)),
                     player,
                     amount,
                     Transaction.Type.API_BUY
                  );
                  Bukkit.getPluginManager().callEvent(preTransactionEvent);
                  Map prices = preTransactionEvent.getPrices();
                  if (preTransactionEvent.isCancelled()) {
                     callPostB(shopItem, player, amount, prices, Transaction.Result.TRANSACTION_CANCELLED);
                     return new TransactionResult(Transaction.Result.TRANSACTION_CANCELLED);
                  } else if (!arePricesValid(prices)) {
                     callPostB(shopItem, player, amount, prices, Transaction.Result.NEGATIVE_ITEM_PRICE);
                     return new TransactionResult(Transaction.Result.NEGATIVE_ITEM_PRICE, prices, amount);
                  } else {
                     Map missingFunds = plugin.getEcoHandler().has(prices, player);
                     if (missingFunds.size() != 0) {
                        if (sendFeedback) {
                           SendMessage.chatToPlayer(
                              player,
                              Lang.INSUFFICIENT_MONEY
                                 .get(player)
                                 .replace(
                                    "%currency%",
                                    shopItem.isABuyPricing()
                                       ? plugin.formatPrices(
                                          Lang.INSUFFICIENT_MONEY.get(player).getLegacy().split("%currency%")[0], missingFunds.keySet(), shopItem.getABuyPrice().isAll()
                                       )
                                       : plugin.getEcoHandler().getEcon(shopItem.getEcoType()).getFriendly()
                                 )
                           );
                           plugin.getSoundEffects().insufficientFunds(player);
                        }

                        callPostB(shopItem, player, amount, prices, Transaction.Result.INSUFFICIENT_FUNDS);
                        return new TransactionResult(Transaction.Result.INSUFFICIENT_FUNDS);
                     } else if (!plugin.getEcoHandler().withdraw(prices, player)) {
                        if (sendFeedback) {
                           SendMessage.chatToPlayer(
                              player,
                              Lang.INSUFFICIENT_MONEY
                                 .get(player)
                                 .replace(
                                    "%currency%",
                                    shopItem.isABuyPricing()
                                       ? plugin.formatPrices(
                                          Lang.INSUFFICIENT_MONEY.get(player).getLegacy().split("%currency%")[0], prices.keySet(), shopItem.getABuyPrice().isAll()
                                       )
                                       : plugin.getEcoHandler().getEcon(shopItem.getEcoType()).getFriendly()
                                 )
                           );
                           plugin.getSoundEffects().insufficientFunds(player);
                        }

                        callPostB(shopItem, player, amount, prices, Transaction.Result.INSUFFICIENT_FUNDS);
                        return new TransactionResult(Transaction.Result.INSUFFICIENT_FUNDS, prices, amount);
                     } else {
                        if (shopItem.getLimitedStockMode() != 0) {
                           int reserved = plugin.getLimitedStockProvider().reserveStock(shopItem, player.getUniqueId(), amount);
                           if (reserved < amount) {
                              if (reserved > 0) {
                                 plugin.getLimitedStockProvider().sellItems(shopItem, player.getUniqueId(), reserved);
                              }

                              plugin.getEcoHandler().deposit(prices, player);
                              if (sendFeedback) {
                                 SendMessage.chatToPlayer(player, Lang.NOT_ENOUGH_STOCK_AVAILABLE.get(player));
                                 plugin.getSoundEffects().insufficientStock(player);
                              }

                              callPostB(shopItem, player, amount, prices, Transaction.Result.NO_ITEM_STOCK_LEFT);
                              return new TransactionResult(Transaction.Result.NO_ITEM_STOCK_LEFT, prices, amount);
                           }
                        }

                        if (shopItem.isBuyCommand()) {
                           CommandHelper.executeCommandItem(shopItem, player, CommandType.BUY, prices.toString(), amount);
                        }

                        if (!shopItem.isBuyCommand() || shopItem.isGiveItem()) {
                           int undelivered = PlayerItems.giveItems(player, shopItem, amount);
                           if (undelivered > 0 && amount > 0) {
                              Map<EcoType, Double> refund = new HashMap<>();
                              for (Object economyType : prices.keySet()) {
                                 refund.put((EcoType)economyType, ((Double)prices.get(economyType)) / amount * undelivered);
                              }

                              plugin.getEcoHandler().deposit(refund, player);
                              if (shopItem.getLimitedStockMode() != 0) {
                                 plugin.getLimitedStockProvider().sellItems(shopItem, player.getUniqueId(), undelivered);
                              }

                              if (sendFeedback) {
                                 SendMessage.chatToPlayer(
                                    player, Lang.COULD_NOT_STORE_ALL_ITEMS.get(player).replace("%amount%", Integer.toString(undelivered))
                                 );
                              }

                              Map<EcoType, Double> net = new HashMap<>();
                              for (Object economyType : prices.keySet()) {
                                 net.put((EcoType)economyType, ((Double)prices.get(economyType)) - refund.get(economyType));
                              }

                              prices = net;
                              amount -= undelivered;
                           }
                        }

                        if (shopItem.isDynamicPricing()) {
                           buyItem(shopItem, amount);
                        }

                        if (sendFeedback) {
                           SendMessage.sendTransactionMessage(
                              player,
                              amount,
                              prices,
                              shopItem,
                              Transaction.Mode.BUY,
                              Transaction.Type.API_BUY.withCustomType(customTypeId),
                              shopItem.isBuyCommand() && !shopItem.isGiveItem()
                           );
                        }

                        callPostB(shopItem, player, amount, prices, shopItem.isBuyCommand() ? Transaction.Result.SUCCESS_COMMANDS_EXECUTED : Transaction.Result.SUCCESS);
                        return new TransactionResult(
                           shopItem.isBuyCommand() ? Transaction.Result.SUCCESS_COMMANDS_EXECUTED : Transaction.Result.SUCCESS, prices, amount
                        );
                     }
                  }
               }
            } else {
               if (sendFeedback) {
                  SendMessage.chatToPlayer(player, Lang.MORE_SPACE_NEEDED.get(player));
               }

               callPostB(shopItem, player, amount, payout, Transaction.Result.NO_INVENTORY_SPACE);
               return new TransactionResult(Transaction.Result.NO_INVENTORY_SPACE);
            }
         }
      } else {
         return new TransactionResult(Transaction.Result.NO_PERMISSIONS);
      }
   }

   public static void setSectionPriceModifier(UUID uniqueId, String sectionId, PriceModifierType priceModifierType, double price) {
      plugin.getModifierManager().setCommandSectionModifier(uniqueId, sectionId, priceModifierType, price < 0.0 ? 0.0 : price);
   }

   public static void setItemPriceModifier(UUID uniqueId, String itemId, PriceModifierType priceModifierType, double price) {
      plugin.getModifierManager().setCommandItemModifier(uniqueId, itemId, priceModifierType, price < 0.0 ? 0.0 : price);
   }

   public static void removeSectionModifier(UUID uniqueId, String sectionId, PriceModifierType priceModifierType) {
      plugin.getModifierManager().removeCommandSectionModifier(uniqueId, sectionId, priceModifierType);
   }

   public static void removeItemModifier(UUID uniqueId, String itemId, PriceModifierType priceModifierType) {
      plugin.getModifierManager().removeCommandItemModifier(uniqueId, itemId, priceModifierType);
   }

   @Nullable
   public static PlayerPriceModifier getPlayerPriceModifiers(UUID playerId) {
      com.onyxshop.objects.PlayerPriceModifier playerPriceModifier = plugin.getModifierManager().getCommandModifiersForPlayer(playerId);
      return playerPriceModifier != null ? new PlayerPriceModifier(playerPriceModifier) : null;
   }

   @Nullable
   public static PlayerPriceModifier loadPlayerPriceModifiers(UUID playerId) {
      com.onyxshop.objects.PlayerPriceModifier playerPriceModifier = plugin.getModifierManager().loadCommandModifiersForPlayer(playerId);
      return playerPriceModifier != null ? new PlayerPriceModifier(playerPriceModifier) : null;
   }

   public static EconomyProvider getEcon(@Nullable EcoType ecoType) {
      return plugin.getEcoHandler().getEcon(ecoType);
   }

   public static void logTransaction(UUID uniqueId, ShopItem shopItem, Map<EcoType, Double> prices, int amount, Transaction.Mode mode, @NotNull String shopId) {
      plugin.getTransactionLog()
         .log(uniqueId, shopItem, prices, amount, mode, (mode == Transaction.Mode.BUY ? Transaction.Type.API_BUY : Transaction.Type.API_SELL).withCustomType(shopId));
   }

   public static void logTransaction(UUID uniqueId, Map<ShopItem, Integer> items, Map<EcoType, Double> prices, int amount, Transaction.Mode mode, @NotNull String shopId) {
      plugin.getTransactionLog()
         .log(uniqueId, items, prices, amount, mode, (mode == Transaction.Mode.BUY ? Transaction.Type.API_BUY : Transaction.Type.API_SELL).withCustomType(shopId));
   }

   @Deprecated
   public static void buyItem(ItemStack itemStack, int amount) {
      if (plugin.dynamicPricing) {
         plugin.getDynamicPricingProvider().buyItem(plugin.createItem.matchShopItem(itemStack).getItemPath(), amount);
      }
   }

   @Deprecated
   public static void sellItem(ItemStack itemStack, int amount) {
      if (plugin.dynamicPricing) {
         plugin.getDynamicPricingProvider().sellItem(plugin.createItem.matchShopItem(itemStack).getItemPath(), amount);
      }
   }

   public static void buyItem(ShopItem shopItem, int amount) {
      if (plugin.dynamicPricing) {
         plugin.getDynamicPricingProvider().buyItem(shopItem.getItemPath(), amount);
      }
   }

   public static void sellItem(ShopItem shopItem, int amount) {
      if (plugin.dynamicPricing) {
         plugin.getDynamicPricingProvider().sellItem(shopItem.getItemPath(), amount);
      }
   }

   /**
    * Opens the buy or sell screen for the shop item at {@code sectionId.itemIndex}.
    *
    * @param player the viewer
    * @param sectionId the shop section id
    * @param itemIndex the item index within the section
    * @param mode whether to open the buy or the sell screen
    * @throws NullPointerException when the section or item does not exist
    */
   public static void openTransactionScreen(Player player, String sectionId, String itemIndex, Transaction.Mode mode) {
      ShopSection section = plugin.getSection(sectionId);
      if (section == null) {
         throw new NullPointerException("A section with name '" + sectionId + "' does not exist");
      } else {
         ShopItem shopItem = section.getShopItem(sectionId + "." + itemIndex);
         if (shopItem == null) {
            throw new NullPointerException("The shop item at section " + sectionId + " with index " + itemIndex + " does not exist");
         } else {
            openTransactionScreen(player, shopItem, mode);
         }
      }
   }

   public static void openTransactionScreen(Player player, ShopItem shopItem, Transaction.Mode mode) {
      new TransactionMenu(player, shopItem, true, mode, mode == Transaction.Mode.BUY ? Transaction.Type.BUY_SCREEN : Transaction.Type.SELL_SCREEN, 1)
         .open(false);
   }

   @Nullable
   public static ShopItem getShopItem(ItemStack itemStack) {
      return plugin.createItem.matchShopItem(itemStack);
   }

   @Nullable
   public static ShopItem getShopItem(Player player, ItemStack itemStack) {
      return plugin.createItem.matchShopItem(player, itemStack);
   }

   @Nullable
   public static ShopItem getShopItem(String shopId) {
      try {
         ShopSection section = plugin.getSection(shopId.split("\\.")[0]);
         return section.getShopItem(shopId);
      } catch (Exception exception) {
         return null;
      }
   }

   @Nullable
   public static ShopSection getShopSection(String shopId) {
      return plugin.getSection(shopId);
   }

   public static List<String> getShopSections() {
      return plugin.getShopSections();
   }

   public static Map<String, ShopSection> getSections() {
      return plugin.getSections();
   }

   private static LimitedStockProvider requireStockProvider() {
      LimitedStockProvider provider = plugin.getLimitedStockProvider();
      if (provider == null) {
         throw new IllegalStateException("Limited stock is not enabled");
      }

      return provider;
   }

   private static LimitedSellProvider requireSellProvider() {
      LimitedSellProvider provider = plugin.getLimitedSellProvider();
      if (provider == null) {
         throw new IllegalStateException("Sell limits are not enabled");
      }

      return provider;
   }

   public static void clear() {
      plugin = null;
   }

   /**
    * Returns the remaining stock for an item, or the configured default when no row exists.
    *
    * @param shopItem the shop item
    * @param uniqueId the player id, or {@code null} for the global stock
    * @return the remaining stock
    * @throws IllegalStateException if limited stock is not enabled
    */
   public static int getItemStock(ShopItem shopItem, @Nullable UUID uniqueId) {
      return requireStockProvider().getItemStock(shopItem, uniqueId, true);
   }

   /**
    * Remaining milliseconds until the item's global restock time.
    *
    * @param shopItem the shop item
    * @param uniqueId the player id, or {@code null} for the global stock
    * @return the remaining milliseconds, or {@code -1} when no restock is scheduled
    * @throws IllegalStateException if limited stock is not enabled
    */
   public static Long getItemStockRestockTime(ShopItem shopItem, @Nullable UUID uniqueId) {
      return requireStockProvider().getTimeLeftToRestock(shopItem, uniqueId);
   }

   /**
    * Reserves up to {@code stock} units and returns the amount actually reserved.
    *
    * @param shopItem the shop item
    * @param uniqueId the player id, or {@code null} for the global stock
    * @param stock the requested units
    * @return the units reserved (may be less than {@code stock})
    * @throws IllegalStateException if limited stock is not enabled
    */
   public static int buyItemStock(ShopItem shopItem, @Nullable UUID uniqueId, int stock) {
      return requireStockProvider().buyItemsSafe(shopItem, uniqueId, stock);
   }

   /**
    * Returns stock to the item or player pool.
    *
    * @param shopItem the shop item
    * @param uniqueId the player id, or {@code null} for the global stock
    * @param stock the units to return
    * @throws IllegalStateException if limited stock is not enabled
    */
   public static void sellItemStock(ShopItem shopItem, @Nullable UUID uniqueId, int stock) {
      requireStockProvider().sellItems(shopItem, uniqueId, stock);
   }

   /**
    * Returns the remaining sell limit for an item.
    *
    * @param shopItem the shop item
    * @param uniqueId the player id, or {@code null} for the global limit
    * @return the remaining limit
    * @throws IllegalStateException if sell limits are not enabled
    */
   public static int getSellLimit(ShopItem shopItem, @Nullable UUID uniqueId) {
      return requireSellProvider().getItemLimit(shopItem, uniqueId, true);
   }

   /**
    * Remaining milliseconds until the player's sell-limit restock time.
    *
    * @param shopItem the shop item
    * @param uniqueId the player id, or {@code null} for the global limit
    * @return the remaining milliseconds, or {@code -1} when no restock is scheduled
    * @throws IllegalStateException if sell limits are not enabled
    */
   public static Long getSellLimitRestockTime(ShopItem shopItem, @Nullable UUID uniqueId) {
      return requireSellProvider().getTimeLeftToRestock(shopItem, uniqueId);
   }

   /**
    * Consumes up to {@code limit} units and returns the amount actually consumed.
    *
    * @param shopItem the shop item
    * @param uniqueId the player id, or {@code null} for the global limit
    * @param limit the requested units
    * @return the units consumed (may be less than {@code limit})
    * @throws IllegalStateException if sell limits are not enabled
    */
   public static int sellItemLimit(ShopItem shopItem, @Nullable UUID uniqueId, int limit) {
      return requireSellProvider().sellItemsSafe(shopItem, uniqueId, limit, true);
   }

   public static boolean hasPermissions(ShopItem shopItem, Player player) {
      return shopItem.hasPermission(player, "shop", true);
   }

   public static boolean hasPermissions(ShopItem shopItem, Player player, String shopId) {
      return shopItem.hasPermission(player, shopId, true);
   }

   private static int getMaxSell(ShopItem shopItem, int requestedAmount, int alreadySold) {
      if (shopItem.getMaxSell() > 0) {
         if (shopItem.isMaxSell(alreadySold)) {
            return -1;
         }

         requestedAmount = Math.min(requestedAmount, shopItem.getMaxSell() - alreadySold);
      }

      return requestedAmount;
   }

   private static int getSellLimit(ShopItem shopItem, UUID uniqueId, int requestedAmount, int alreadySold) {
      if (shopItem.getLimitedSellMode() != 0) {
         int sellLimit = getSellLimit(shopItem, uniqueId);
         if (sellLimit <= alreadySold) {
            return -1;
         }

         if (sellLimit < requestedAmount + alreadySold) {
            requestedAmount = sellLimit - alreadySold;
         }
      }

      return requestedAmount;
   }

   private static boolean arePricesValid(Map<EcoType, Double> prices) {
      for (Double price : prices.values()) {
         if (price == null || !Double.isFinite(price) || price < 0.0) {
            return false;
         }
      }

      return true;
   }

   private static void callPostB(ShopItem shopItem, Player player, int amount, Map<EcoType, Double> prices, Transaction.Result result) {
      callPost(shopItem, player, amount, prices, Transaction.Type.API_BUY, result);
   }

   private static void callPostS(ShopItem shopItem, Player player, int amount, Map<EcoType, Double> prices, Transaction.Result result) {
      callPost(shopItem, player, amount, prices, Transaction.Type.API_SELL, result);
   }

   private static void callPost(ShopItem shopItem, Player player, int amount, Map<EcoType, Double> prices, Transaction.Type type, Transaction.Result result) {
      Bukkit.getPluginManager().callEvent(new PostTransactionEvent(Collections.singletonMap(shopItem, amount), prices, player, amount, type, result));
   }
}
