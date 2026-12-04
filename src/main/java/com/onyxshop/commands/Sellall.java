package com.onyxshop.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.api.events.PostTransactionEvent;
import com.onyxshop.api.events.PreTransactionEvent;
import com.onyxshop.commands.base.PluginCommands;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.ItemManager;
import com.onyxshop.providers.economys.ItemEconomy;
import com.onyxshop.util.CommandHelper;
import com.onyxshop.util.CommandType;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.EconomyType;
import com.onyxshop.util.PermissionsCache;
import com.onyxshop.util.SmartStack;
import com.onyxshop.util.Transaction;
import com.onyxshop.util.XMaterial;
import com.onyxshop.util.cache.Sold;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.util.StringUtil;

/**
 * {@code /sellall} command. Sells the player's whole inventory, everything in the held hand
 * or a named material from the inventory, optionally capped at a requested quantity.
 * Shulker boxes are expanded and sold per contained item when enabled.
 *
 * <p>Each mode has its own permission: {@code OnyxShop.sellall} (inventory),
 * {@code OnyxShop.sellallhand} (hand) and {@code OnyxShop.sellallitem} (per-material).
 * Selling runs while holding the provider's sell lock, fires the pre/post transaction
 * events and restores the inventory snapshot if the economy deposit fails.</p>
 */
public class Sellall extends PluginCommands {
   public Sellall(OnyxShop plugin, List<String> shopIds, List<String> disabledWorlds) {
      super(
         plugin,
         (String)shopIds.get(0),
         "Sell all items from your inventory, hand items or specific items",
         "/" + (String)shopIds.remove(0) + " <inventory/item/hand> [qty]",
         null,
         shopIds,
         disabledWorlds
      );
   }

   @Override
   public boolean execute(CommandSender sender, String command, String[] args) {
      if (ConfigManager.badYaml != null) {
         SendMessage.sendMessage(sender, ChatColor.DARK_RED + "This command cannot be executed now, please fix the configuration formatting first!");
         return true;
      } else {
         if (sender instanceof Player) {
            Player player = (Player)sender;
            if (!this.canUse(player)) {
               return true;
            }

            if (args.length == 0) {
               if (this.hasPermissions(player)) {
                  String commandUsages = this.getCommandUsages(player);
                  if (!commandUsages.isEmpty()) {
                     SendMessage.chatToPlayer(player, Lang.SELLALL_COMMAND_USAGES.get(player));
                     SendMessage.chatToPlayer(player, commandUsages);
                  } else {
                     SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS.get(player));
                  }
               } else {
                  SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS.get(player));
               }
            } else {
               String subCommand = args[0].toUpperCase(Locale.ENGLISH);
               switch (subCommand) {
                  case "INVENTORY":
                     if (PermissionsCache.hasPermission(player, "OnyxShop.sellall")) {
                        synchronized (this.getSellLock()) {
                           this.sellInventory(player);
                        }
                     } else {
                        SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS.get(player));
                     }
                     break;
                  case "HAND":
                     if (PermissionsCache.hasPermission(player, "OnyxShop.sellallhand")) {
                        int quantity = 0;
                        if (args.length >= 2) {
                           try {
                              quantity = Integer.parseInt(args[1]);
                              if (quantity <= 0) {
                                 throw new NumberFormatException();
                              }
                           } catch (NumberFormatException exception) {
                              SendMessage.chatToPlayer(player, Lang.NO_VALID_AMOUNT.get(player));
                              return true;
                           }
                        }

                        synchronized (this.getSellLock()) {
                           this.sellHand(player, quantity);
                        }
                     } else {
                        SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS.get(player));
                     }
                     break;
                  default:
                     if (PermissionsCache.hasPermission(player, "OnyxShop.sellallitem")) {
                        Sellall.SelectedMat selectedMat;
                        try {
                           selectedMat = new Sellall.SelectedMat(player, args[0]);
                        } catch (NullPointerException exception) {
                           return true;
                        }

                        int limit;
                        if (args.length >= 2) {
                           try {
                              limit = Integer.parseInt(args[1]);
                              if (limit <= 0) {
                                 throw new NumberFormatException();
                              }
                           } catch (NumberFormatException exception) {
                              SendMessage.chatToPlayer(player, Lang.NO_VALID_AMOUNT.get(player));
                              return true;
                           }
                        } else {
                           limit = Integer.MAX_VALUE;
                        }

                        synchronized (this.getSellLock()) {
                           this.removeItems(player, selectedMat, limit);
                        }
                     } else {
                        SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS.get(player));
                     }
               }
            }
         } else {
            SendMessage.sendMessage(sender, Lang.REAL_PLAYER.get());
         }

         return true;
      }
   }

   private Object getSellLock() {
      return this.plugin.sellLimits && this.plugin.getLimitedSellProvider() != null ? this.plugin.getLimitedSellProvider().getSellLock() : this;
   }

   private void sellInventory(Player player) {
      Transaction.Result result = Transaction.Result.SUCCESS;
      HashMap slotStacks = new HashMap();
      HashMap<ShopItem, Sold> soldItems = new HashMap<>();
      int totalAmount = 0;

      for (int index = 0; index <= 35; index++) {
         ItemStack itemStack = player.getInventory().getItem(index);
         if (itemStack != null && itemStack.getType() != Material.AIR) {
            ShopItem shopItem = this.plugin.createItem.matchShopItem(itemStack, player, "sellall");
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

               Sold sold = soldItems.computeIfAbsent(shopItem, soldShopItem -> new Sold());
               sold.addValues(amount, this.getPrice(shopItem, player, itemStack, amount, sold.getAmount()));
               totalAmount += amount;
               ItemStack remainingStack = new ItemStack(itemStack);
               remainingStack.setAmount(remainingStack.getAmount() - amount);
               if (!shopItem.isSellCommand() || shopItem.isRequireItem()) {
                  slotStacks.put(index, new SmartStack(remainingStack));
                  sold.addIndex(index);
               }
            } else if (this.plugin.sellShulkers && XMaterial.isShulker(itemStack.getType())) {
               Integer shulkerAmount = this.sellShulker(soldItems, slotStacks, player, itemStack, "sellall", index);
               if (shulkerAmount != null) {
                  totalAmount += shulkerAmount;
               }
            }
         }
      }

      for (Entry<ShopItem, Sold> entry : new HashSet<>(soldItems.entrySet())) {
         if (entry.getKey().isMinSell(entry.getValue().getAmount())) {
            soldItems.remove(entry.getKey());
            totalAmount -= entry.getValue().getAmount();
            entry.getValue().getIndexes().forEach(slotStacks::remove);
         }
      }

      Map<EcoType, Double> prices = new HashMap<>();
      HashMap soldCounts = new HashMap();
      if (totalAmount > 0) {
         prices = this.callPreTransactionEvent(this.getItems(soldCounts, soldItems), this.getPrices((Map<EcoType, Double>)prices, soldItems), player, totalAmount);
         if (prices != null) {
            if (!prices.keySet().stream().allMatch(ecoType -> ecoType.getType() != EconomyType.ITEM) && !this.canPay(player, (Map<EcoType, Double>)prices)) {
               SendMessage.chatToPlayer(player, Lang.CANNOT_STORE_PAYMENT.get(player));
               result = Transaction.Result.CANT_STORE_PAYMENT;
            } else {
               Map<Integer, ItemStack> snapshot = this.snapshotInventory(player.getInventory(), slotStacks);
               boolean paid = false;
               try {
                  this.removeItems(player.getInventory(), slotStacks);
                  this.plugin.getEcoHandler().deposit((Map<EcoType, Double>)prices, player);
                  paid = true;
                  soldItems.forEach((soldShopItem, soldData) -> {
                     if (soldShopItem.isSellCommand()) {
                        CommandHelper.executeCommandItem(soldShopItem, player, CommandType.SELL, soldData.getPrices(), soldData.getAmount());
                     }
                  });
                  SendMessage.sendTransactionMessage(player, totalAmount, (Map<EcoType, Double>)prices, soldCounts, Transaction.Type.SELL_ALL_COMMAND);
                  this.sellItems(soldCounts, player.getUniqueId());
               } catch (RuntimeException exception) {
                  if (!paid) {
                     this.restoreInventory(player.getInventory(), snapshot);
                  }

                  throw exception;
               }
            }
         } else {
            result = Transaction.Result.TRANSACTION_CANCELLED;
         }
      } else {
         result = Transaction.Result.NO_ITEMS_FOUND;
         SendMessage.chatToPlayer(player, Lang.NO_ITEM_FOUND.get(player));
      }

      Bukkit.getPluginManager().callEvent(new PostTransactionEvent(soldCounts, (Map<EcoType, Double>)prices, player, totalAmount, Transaction.Type.SELL_ALL_COMMAND, result));
   }

   private void sellHand(Player player, int requestedAmount) {
      Transaction.Result result = Transaction.Result.SUCCESS;
      ItemStack itemStack = this.plugin.versionHandler.getItemInHand(player);
      ShopItem shopItem = null;
      Object prices = new HashMap();
      if (itemStack != null && itemStack.getType() != Material.AIR) {
         shopItem = this.plugin.createItem.matchShopItem(itemStack, player, "sellallhand");
         if (shopItem != null) {
            if (shopItem.isSellAble()) {
               if (requestedAmount == 0 || requestedAmount >= itemStack.getAmount()) {
                  requestedAmount = itemStack.getAmount();
               }

               if (shopItem.getLimitedSellMode() != 0 && this.plugin.sellLimits) {
                  int itemLimit = this.plugin.getLimitedSellProvider().getItemLimit(shopItem, player.getUniqueId(), true);
                  requestedAmount = Math.min(itemLimit, requestedAmount);
               }

               if (shopItem.isMaxSell(requestedAmount)) {
                  requestedAmount = shopItem.getMaxSell();
               }

               if (requestedAmount > 0) {
                  if (!shopItem.isMinSell(requestedAmount)) {
                     prices = this.callPreTransactionEvent(
                        Collections.singletonMap(shopItem, requestedAmount),
                        this.getPrices(shopItem, player, itemStack, requestedAmount),
                        player,
                        requestedAmount
                     );
                     if (prices != null) {
                        if (shopItem.getEcoType().getType() == EconomyType.ITEM && !this.canPay(player, (Map<EcoType, Double>)prices)) {
                           SendMessage.chatToPlayer(player, Lang.CANNOT_STORE_PAYMENT.get(player));
                           result = Transaction.Result.CANT_STORE_PAYMENT;
                        } else {
                           int heldSlot = player.getInventory().getHeldItemSlot();
                           ItemStack handSnapshot = new ItemStack(itemStack);
                           boolean paid = false;
                           try {
                              if (!shopItem.isSellCommand() || shopItem.isRequireItem()) {
                                 if (requestedAmount == itemStack.getAmount()) {
                                    if (this.plugin.version <= 110) {
                                       player.getInventory().removeItem(new ItemStack[]{itemStack});
                                    } else {
                                       itemStack.setAmount(0);
                                    }
                                 } else {
                                    itemStack.setAmount(itemStack.getAmount() - requestedAmount);
                                 }
                              }

                              this.plugin.getEcoHandler().deposit((Map<EcoType, Double>)prices, player);
                              paid = true;
                              SendMessage.sendTransactionMessage(
                                 player,
                                 requestedAmount,
                                 (Map<EcoType, Double>)prices,
                                 shopItem,
                                 Transaction.Mode.SELL,
                                 Transaction.Type.SELL_ALL_COMMAND,
                                 shopItem.isSellCommand() && !shopItem.isRequireItem()
                              );
                              this.sellItems(shopItem, requestedAmount, player.getUniqueId());
                              CommandHelper.executeCommandItem(shopItem, player, CommandType.SELL, prices.toString(), requestedAmount);
                           } catch (RuntimeException exception) {
                              if (!paid) {
                                 player.getInventory().setItem(heldSlot, handSnapshot);
                              }

                              throw exception;
                           }
                        }
                     } else {
                        result = Transaction.Result.TRANSACTION_CANCELLED;
                     }
                  } else {
                     SendMessage.chatToPlayer(
                        player,
                        Lang.NOT_ENOUGH_ITEMS_TO_SELL
                           .get(player)
                           .replace("%min-sell%", String.valueOf(shopItem.getMinSell()))
                           .replace("%quantity%", String.valueOf(requestedAmount))
                     );
                     result = Transaction.Result.NOT_ENOUGH_ITEMS;
                  }
               } else {
                  result = Transaction.Result.REACHED_SELL_LIMIT;
                  SendMessage.chatToPlayer(player, Lang.LIMITED_ITEM_SELL_AMOUNT.get(player));
               }
            } else {
               result = Transaction.Result.NEGATIVE_ITEM_PRICE;
               SendMessage.chatToPlayer(player, Lang.CANNOT_SELL_ITEM.get(player));
            }
         } else if (this.plugin.sellShulkers && XMaterial.isShulker(itemStack.getType())) {
            HashMap slotStacks = new HashMap();
            HashMap<ShopItem, Sold> soldItems = new HashMap<>();
            Integer slot = this.sellShulker(soldItems, slotStacks, player, itemStack, "sellallhand", player.getInventory().getHeldItemSlot());
            if (slot != null) {
               Map<EcoType, Double> boxPrices = this.getPrices(soldItems);
               if (!boxPrices.keySet().stream().allMatch(ecoType -> ecoType.getType() != EconomyType.ITEM) && !this.canPay(player, boxPrices)) {
                  SendMessage.chatToPlayer(player, Lang.CANNOT_STORE_PAYMENT.get(player));
                  result = Transaction.Result.CANT_STORE_PAYMENT;
               } else {
                  Map<ShopItem, Integer> items = this.getItems(soldItems);
                  boxPrices = this.callPreTransactionEvent(items, boxPrices, player, slot);
                  if (boxPrices != null) {
                     Map<Integer, ItemStack> snapshot = this.snapshotInventory(player.getInventory(), slotStacks);
                     boolean paid = false;
                     try {
                        this.removeItems(player.getInventory(), slotStacks);
                        this.plugin.getEcoHandler().deposit(boxPrices, player);
                        paid = true;
                        soldItems.forEach((soldShopItem, soldData) -> {
                           if (soldShopItem.isSellCommand()) {
                              CommandHelper.executeCommandItem(soldShopItem, player, CommandType.SELL, soldData.getPrices(), soldData.getAmount());
                           }
                        });
                        SendMessage.sendTransactionMessage(player, slot, boxPrices, items, Transaction.Type.SELL_ALL_COMMAND);
                     } catch (RuntimeException exception) {
                        if (!paid) {
                           this.restoreInventory(player.getInventory(), snapshot);
                        }

                        throw exception;
                     }
                  } else {
                     result = Transaction.Result.TRANSACTION_CANCELLED;
                  }
               }
            } else {
               result = Transaction.Result.NO_ITEMS_FOUND;
               SendMessage.chatToPlayer(player, Lang.NO_ITEM_FOUND.get(player));
            }
         } else {
            result = Transaction.Result.NO_ITEMS_FOUND;
            SendMessage.chatToPlayer(player, Lang.NO_ITEM_FOUND.get(player));
         }
      } else {
         result = Transaction.Result.NO_ITEMS_FOUND;
         SendMessage.chatToPlayer(player, Lang.CANNOT_SELL_AIR.get(player));
      }

      Bukkit.getPluginManager()
         .callEvent(
            new PostTransactionEvent(
               Collections.singletonMap(shopItem, requestedAmount), (Map<EcoType, Double>)prices, player, requestedAmount, Transaction.Type.SELL_ALL_COMMAND, result
            )
         );
   }

   private void removeItems(Player player, Sellall.SelectedMat selectedMat, int requestedLimit) {
      Transaction.Result result = Transaction.Result.SUCCESS;
      HashMap slotStacks = new HashMap();
      HashMap<ShopItem, Sold> soldItems = new HashMap<>();
      int totalAmount = 0;
      boolean unlimited = requestedLimit == Integer.MAX_VALUE;

      for (int index = 0; index < 36; index++) {
         if (requestedLimit <= 0) {
            break;
         }

         ItemStack itemStack = player.getInventory().getItem(index);
         if (itemStack != null && !itemStack.getType().equals(Material.AIR) && selectedMat.match(itemStack)) {
            ShopItem shopItem = this.plugin.createItem.matchShopItem(itemStack, player, "sellallitem");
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

               if (amount > requestedLimit) {
                  amount = requestedLimit;
               }

               Sold sold = soldItems.computeIfAbsent(shopItem, soldShopItem -> new Sold());
               sold.addValues(amount, this.getPrice(shopItem, player, itemStack, amount, sold.getAmount()));
               totalAmount += amount;
               requestedLimit -= amount;
               ItemStack remainingStack = new ItemStack(itemStack);
               remainingStack.setAmount(itemStack.getAmount() - amount);
               if (!shopItem.isSellCommand() || shopItem.isRequireItem()) {
                  slotStacks.put(index, new SmartStack(remainingStack));
                  sold.addIndex(index);
               }

               if (requestedLimit <= 0) {
                  break;
               }
            } else if (unlimited && this.plugin.sellShulkers && XMaterial.isShulker(itemStack.getType())) {
               // A shulker is sold as a whole box. With a finite /sellall <amount> request we
               // cannot partially empty it without leaving a modified box behind, so skip it
               // rather than overselling the requested amount.
               Integer shulkerAmount = this.sellShulker(soldItems, slotStacks, player, itemStack, "sellallitem", index);
               if (shulkerAmount != null) {
                  totalAmount += shulkerAmount;
               }
            }
         }
      }

      for (Entry<ShopItem, Sold> entry : new HashSet<>(soldItems.entrySet())) {
         if (entry.getKey().isMinSell(entry.getValue().getAmount())) {
            totalAmount -= entry.getValue().getAmount();
            soldItems.remove(entry.getKey());
            entry.getValue().getIndexes().forEach(slotStacks::remove);
         }
      }

      Map<EcoType, Double> prices = new HashMap<>();
      HashMap soldCounts = new HashMap();
      if (totalAmount > 0) {
         prices = this.callPreTransactionEvent(this.getItems(soldCounts, soldItems), this.getPrices((Map<EcoType, Double>)prices, soldItems), player, totalAmount);
         if (prices != null) {
            if (!prices.keySet().stream().allMatch(ecoType -> ecoType.getType() != EconomyType.ITEM) && !this.canPay(player, (Map<EcoType, Double>)prices)) {
               SendMessage.chatToPlayer(player, Lang.CANNOT_STORE_PAYMENT.get(player));
               result = Transaction.Result.CANT_STORE_PAYMENT;
            } else {
               Map<Integer, ItemStack> snapshot = this.snapshotInventory(player.getInventory(), slotStacks);
               boolean paid = false;
               try {
                  this.removeItems(player.getInventory(), slotStacks);
                  this.plugin.getEcoHandler().deposit((Map<EcoType, Double>)prices, player);
                  paid = true;
                  soldItems.forEach((soldShopItem, soldData) -> {
                     if (soldShopItem.isSellCommand()) {
                        CommandHelper.executeCommandItem(soldShopItem, player, CommandType.SELL, soldData.getPrices(), soldData.getAmount());
                     }
                  });
                  if (soldCounts.size() != 1) {
                     SendMessage.sendTransactionMessage(player, totalAmount, (Map<EcoType, Double>)prices, soldCounts, Transaction.Type.SELL_ALL_COMMAND);
                  } else {
                     ShopItem shopItem = (ShopItem)soldCounts.keySet().stream().findFirst().get();
                     SendMessage.sendTransactionMessage(
                        player,
                        totalAmount,
                        (Map<EcoType, Double>)prices,
                        shopItem,
                        Transaction.Mode.SELL,
                        Transaction.Type.SELL_ALL_COMMAND,
                        shopItem.isSellCommand() && !shopItem.isRequireItem()
                     );
                  }

                  this.sellItems(soldCounts, player.getUniqueId());
               } catch (RuntimeException exception) {
                  if (!paid) {
                     this.restoreInventory(player.getInventory(), snapshot);
                  }

                  throw exception;
               }
            }
         } else {
            result = Transaction.Result.TRANSACTION_CANCELLED;
         }
      } else {
         result = Transaction.Result.NO_ITEMS_FOUND;
         SendMessage.chatToPlayer(player, Lang.NO_ITEM_FOUND.get(player));
      }

      Bukkit.getPluginManager().callEvent(new PostTransactionEvent(soldCounts, (Map<EcoType, Double>)prices, player, totalAmount, Transaction.Type.SELL_ALL_COMMAND, result));
   }

   private Integer sellShulker(
         Map<ShopItem, Sold> soldItems, Map<Integer, SmartStack> slotStacks, Player player, ItemStack itemStack, String shopId, int slotIndex) {
      HashMap<ShopItem, Sold> boxSoldItems = new HashMap<>();
      HashMap boxSlots = new HashMap();
      int boxAmount = 0;
      if (itemStack.getItemMeta() instanceof BlockStateMeta) {
         BlockStateMeta blockStateMeta = (BlockStateMeta)itemStack.getItemMeta();
         if (blockStateMeta.getBlockState() instanceof ShulkerBox) {
            Inventory inventory = ((ShulkerBox)blockStateMeta.getBlockState()).getInventory();
            if (inventory.isEmpty()) {
               return null;
            }

            for (int index = 0; index < 27; index++) {
               ItemStack contents = inventory.getItem(index);
               if (contents != null && !contents.getType().equals(Material.AIR)) {
                  ShopItem shopItem = this.plugin.createItem.matchShopItem(contents, player, shopId);
                  if (shopItem != null && shopItem.isSellAble()) {
                     int amount = contents.getAmount();
                     if (shopItem.isMaxSell(
                        boxSoldItems.getOrDefault(shopItem, new Sold()).getAmount() + soldItems.getOrDefault(shopItem, new Sold()).getAmount() + amount
                     )) {
                        if (boxSoldItems.getOrDefault(shopItem, new Sold()).getAmount()
                              + soldItems.getOrDefault(shopItem, new Sold()).getAmount()
                           >= shopItem.getMaxSell()) {
                           continue;
                        }

                        amount = shopItem.getMaxSell()
                           - (boxSoldItems.getOrDefault(shopItem, new Sold()).getAmount() + soldItems.getOrDefault(shopItem, new Sold()).getAmount());
                     }

                     if (shopItem.getLimitedSellMode() != 0 && this.plugin.sellLimits) {
                        int itemLimit = this.plugin.getLimitedSellProvider().getItemLimit(shopItem, player.getUniqueId(), true);
                        int queued = boxSoldItems.getOrDefault(shopItem, new Sold()).getAmount()
                           + this.getQueuedAmount(soldItems, shopItem.getItemPath());
                        amount = Math.min(amount, itemLimit - queued);
                        if (amount <= 0) {
                           continue;
                        }
                     }

                     Sold sold = boxSoldItems.computeIfAbsent(shopItem, soldShopItem -> new Sold());
                     sold.addValues(amount, this.getPrice(shopItem, player, contents, amount, sold.getAmount()));
                     boxAmount += amount;
                     ItemStack remainder = new ItemStack(contents);
                     remainder.setAmount(contents.getAmount() - amount);
                     if (!shopItem.isSellCommand() || shopItem.isRequireItem()) {
                        boxSlots.put(index, remainder);
                        sold.addIndex(index);
                     }
                  }
               }
            }

            for (Entry<ShopItem, Sold> entry : new HashSet<>(boxSoldItems.entrySet())) {
               if (entry.getKey().isMinSell(entry.getValue().getAmount())) {
                  boxSoldItems.remove(entry.getKey());
                  boxAmount -= entry.getValue().getAmount();
                  entry.getValue().getIndexes().forEach(boxSlots::remove);
               }
            }

            if (!boxSoldItems.isEmpty()) {
               ItemStack contents = new ItemStack(itemStack);
               this.emptyShulker(new SmartStack.Shulker(contents, boxSlots));
               ShopItem shopItem = this.plugin.createItem.matchShopItem(contents);
               int queuedForShell = shopItem == null
                  ? 0
                  : this.getQueuedAmount(soldItems, boxSoldItems, shopItem.getItemPath());
               if (shopItem != null
                  && this.isEmptyShulker(contents)
                  && shopItem.getLimitedSellMode() != 0
                  && this.plugin.sellLimits
                  && this.plugin.getLimitedSellProvider() != null
                  && this.plugin.getLimitedSellProvider().getItemLimit(shopItem, player.getUniqueId(), true) > queuedForShell
                  && !shopItem.isMaxSell(queuedForShell + 1)) {
                  boxAmount++;
                  slotStacks.put(slotIndex, new SmartStack(new ItemStack(Material.AIR)));
                  // The contents of the box were already priced into boxSoldItems. They must
                  // still be paid out and booked against their own sell limits; only the box
                  // itself is sold as one limited unit on top of them.
                  boxSoldItems.forEach((key, soldData) -> soldItems.merge(key, soldData, Sold::addValue));
                  Sold boxSold = new Sold();
                  boxSold.addValues(
                     1,
                     shopItem.isASellPricing()
                        ? shopItem.getASellPrice().getSellPrices(null, player, 1, shopItem.getSellModifiers())
                        : Collections.singletonMap(shopItem.getEcoType(), shopItem.getSellPrice(player, 1))
                  );
                  soldItems.put(
                     new ShopItem.Shulker(
                        shopItem, contents, boxSoldItems.entrySet().stream().collect(Collectors.toMap(Entry::getKey, entry -> entry.getValue().getAmount()))
                     ),
                     boxSold
                  );
               } else {
                  slotStacks.put(slotIndex, new SmartStack.Shulker(itemStack, boxSlots));
                  boxSoldItems.forEach((key, soldData) -> soldItems.merge(key, soldData, Sold::addValue));
               }

               return boxAmount;
            }
         }
      }

      return null;
   }

   private Map<Integer, ItemStack> snapshotInventory(Inventory inventory, Map<Integer, SmartStack> slots) {
      Map<Integer, ItemStack> snapshot = new HashMap<>();
      for (Integer slot : slots.keySet()) {
         ItemStack itemStack = inventory.getItem(slot);
         snapshot.put(slot, itemStack == null ? null : new ItemStack(itemStack));
      }

      return snapshot;
   }

   private void restoreInventory(Inventory inventory, Map<Integer, ItemStack> snapshot) {
      snapshot.forEach((slot, itemStack) -> inventory.setItem(slot, itemStack));
   }

   private void removeItems(Inventory inventory, Map<Integer, SmartStack> slotStacks) {
      slotStacks.forEach((slot, stack) -> {
         if (stack instanceof SmartStack.Shulker) {
            this.emptyShulker((SmartStack.Shulker)stack);
         } else if (stack.getItem().getAmount() != 0) {
            inventory.setItem(slot, stack.getItem());
         } else {
            inventory.clear(slot);
         }
      });
   }

   private int getQueuedAmount(Map<ShopItem, Sold> soldItems, String itemPath) {
      // Every queued entry that shares this path (loose stacks, other boxes and their
      // contents) consumes the same sell limit, so the next unit must fit the remainder.
      int amount = 0;
      for (Entry<ShopItem, Sold> entry : soldItems.entrySet()) {
         if (entry.getKey().getItemPath().equals(itemPath)) {
            amount += entry.getValue().getAmount();
         }
      }

      return amount;
   }

   private int getQueuedAmount(Map<ShopItem, Sold> first, Map<ShopItem, Sold> second, String itemPath) {
      return this.getQueuedAmount(first, itemPath) + this.getQueuedAmount(second, itemPath);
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
      shulker.getItems().forEach((slot, content) -> {
         if (content.getAmount() != 0) {
            shulkerBox.getInventory().setItem(slot, content);
         } else {
            shulkerBox.getInventory().clear(slot);
         }
      });
      blockStateMeta.setBlockState(shulkerBox);
      itemStack.setItemMeta(blockStateMeta);
   }

   private void sellItems(ShopItem shopItem, int quantity, UUID uniqueId) {
      if (this.plugin.sellLimits && shopItem.getLimitedSellMode() != 0) {
         this.plugin.getLimitedSellProvider().sellItems(shopItem, uniqueId, quantity, true);
      }

      if (this.plugin.itemStock && shopItem.isRefillStock()) {
         this.plugin.getLimitedStockProvider().sellItems(shopItem, uniqueId, quantity);
      }

      if (this.plugin.dynamicPricing && shopItem.isDynamicPricing()) {
         this.plugin.runTaskAsync(() -> this.plugin.getDynamicPricingProvider().sellItem(shopItem.getItemPath(), quantity));
      }
   }

   private void sellItems(Map<ShopItem, Integer> perItemCounts, UUID uniqueId) {
      if (this.plugin.sellLimits) {
         perItemCounts.forEach((soldShopItem, amountSold) -> {
            if (soldShopItem.getLimitedSellMode() != 0) {
               this.plugin.getLimitedSellProvider().sellItems(soldShopItem, uniqueId, amountSold, true);
            }
         });
      }

      if (this.plugin.itemStock) {
         perItemCounts.forEach((soldShopItem, amountSold) -> {
            if (soldShopItem.isRefillStock()) {
               this.plugin.getLimitedStockProvider().sellItems(soldShopItem, uniqueId, amountSold);
            }
         });
      }

      if (this.plugin.dynamicPricing) {
         perItemCounts.forEach((soldShopItem, amountSold) -> {
            if (soldShopItem.isDynamicPricing()) {
               this.plugin.getDynamicPricingProvider().sellItem(soldShopItem.getItemPath(), amountSold);
            }
         });
      }
   }

   private double callPreTransactionEvent(ShopItem shopItem, Player player, int quantity, double payout) {
      PreTransactionEvent preTransactionEvent = new PreTransactionEvent(shopItem, player, quantity, payout, Transaction.Type.SELL_ALL_COMMAND);
      Bukkit.getPluginManager().callEvent(preTransactionEvent);
      payout = preTransactionEvent.getPrice();
      return preTransactionEvent.isCancelled() ? -1.0 : payout;
   }

   private Map<EcoType, Double> callPreTransactionEvent(Map<ShopItem, Integer> items, Map<EcoType, Double> payouts, Player player, int totalAmount) {
      PreTransactionEvent preTransactionEvent = new PreTransactionEvent(items, payouts, player, totalAmount, Transaction.Type.SELL_ALL_COMMAND);
      Bukkit.getPluginManager().callEvent(preTransactionEvent);
      if (preTransactionEvent.isCancelled()) {
         return null;
      }

      // Listeners may adjust the payout, but a null/NaN/negative value must never reach the
      // economy provider: deposit(-x) withdraws money from the seller.
      for (Double payout : preTransactionEvent.getPrices().values()) {
         if (payout == null || !Double.isFinite(payout) || payout < 0.0) {
            return null;
         }
      }

      return preTransactionEvent.getPrices();
   }

   private String getCommandUsages(Player player) {
      StringBuilder builder = new StringBuilder();
      if (PermissionsCache.hasPermission(player, "OnyxShop.sellall")) {
         builder.append(Lang.SELLALL_INVENTORY_COMMAND_USAGE.get(player).getLegacy()).append("\n");
      }

      if (PermissionsCache.hasPermission(player, "OnyxShop.sellallhand")) {
         builder.append(Lang.SELLALL_HAND_COMMAND_USAGE.get(player).getLegacy()).append("\n");
      }

      if (PermissionsCache.hasPermission(player, "OnyxShop.sellallitem")) {
         builder.append(Lang.SELLALL_ITEM_COMMAND_USAGE.get(player).getLegacy()).append("\n");
      }

      return builder.toString();
   }

   private boolean hasPermissions(Player player) {
      return PermissionsCache.hasPermission(player, "OnyxShop.sellall")
         || PermissionsCache.hasPermission(player, "OnyxShop.sellallhand")
         || PermissionsCache.hasPermission(player, "OnyxShop.sellallitem");
   }

   private boolean canPay(Player player, Map<EcoType, Double> prices) {
      for (EcoType ecoType : prices.keySet().stream().filter(pricedType -> pricedType.getType() == EconomyType.ITEM).collect(Collectors.toList())) {
         ItemStack itemStack = ((ItemEconomy)OnyxShop.getInstance().getEcoHandler().getEcon(ecoType)).getItem();
         int capacity = 0;
         int maxStackSize = itemStack.getMaxStackSize();

         for (int index = 0; index < 36; index++) {
            ItemStack slotItem = player.getInventory().getItem(index);
            if (slotItem == null || slotItem.getType().equals(Material.AIR)) {
               capacity += maxStackSize;
            } else if (slotItem.isSimilar(itemStack) && slotItem.getAmount() < maxStackSize) {
               capacity += maxStackSize - slotItem.getAmount();
            }
         }

         if ((Double)prices.get(ecoType) > capacity) {
            return false;
         }
      }

      return true;
   }

   private Map<EcoType, Double> getPrice(ShopItem shopItem, Player player, ItemStack itemStack, int quantity, int alreadySold) {
      return shopItem.isASellPricing()
         ? shopItem.getASellPrice()
            .getSellPrices(shopItem.getASellPrice().isAll() ? null : shopItem.getASellPrice().getTypes().get(0), player, itemStack, quantity, alreadySold, shopItem.getSellModifiers())
         : Collections.singletonMap(shopItem.getEcoType(), shopItem.getSellPrice(player, itemStack, quantity, alreadySold));
   }

   private Map<EcoType, Double> getPrices(ShopItem shopItem, Player player, ItemStack itemStack, int quantity) {
      return this.getPrices(shopItem, player, itemStack, quantity, 0);
   }

   private Map<EcoType, Double> getPrices(ShopItem shopItem, Player player, ItemStack itemStack, int quantity, int alreadySold) {
      return shopItem.isASellPricing()
         ? shopItem.getASellPrice()
            .getSellPrices(shopItem.getASellPrice().isAll() ? null : shopItem.getASellPrice().getTypes().get(0), player, itemStack, quantity, alreadySold, shopItem.getSellModifiers())
         : Collections.singletonMap(shopItem.getEcoType(), shopItem.getSellPrice(player, itemStack, quantity, alreadySold));
   }

   private boolean canPay(Player player, EcoType ecoType, double amount) {
      int capacity = 0;
      int maxStackSize = ((ItemEconomy)this.plugin.getEcoHandler().getEcon(ecoType)).getItem().getMaxStackSize();

      for (int index = 0; index < 36; index++) {
         ItemStack itemStack = player.getInventory().getItem(index);
         if (itemStack == null || itemStack.getType().equals(Material.AIR)) {
            capacity += maxStackSize;
         } else if (itemStack.isSimilar(((ItemEconomy)this.plugin.getEcoHandler().getEcon(ecoType)).getItem()) && itemStack.getAmount() < maxStackSize) {
            capacity += maxStackSize - itemStack.getAmount();
         }
      }

      return capacity >= amount;
   }

   private Map<EcoType, Double> getPrices(Map<EcoType, Double> payouts, Map<ShopItem, Sold> soldItems) {
      for (Entry entry : soldItems.entrySet()) {
         ((Sold)entry.getValue()).getPrices().forEach((ecoType, amount) -> payouts.merge(ecoType, amount, Double::sum));
      }

      return payouts;
   }

   private Map<ShopItem, Integer> getItems(Map<ShopItem, Integer> counts, Map<ShopItem, Sold> soldItems) {
      for (Entry entry : soldItems.entrySet()) {
         counts.merge((ShopItem)entry.getKey(), ((Sold)entry.getValue()).getAmount(), Integer::sum);
      }

      return counts;
   }

   private Map<EcoType, Double> getPrices(Map<ShopItem, Sold> soldItems) {
      HashMap<EcoType, Double> payouts = new HashMap<>();

      for (Entry<ShopItem, Sold> entry : soldItems.entrySet()) {
         entry.getValue().getPrices().forEach((ecoType, amount) -> payouts.merge(ecoType, amount, Double::sum));
      }

      return payouts;
   }

   private Map<ShopItem, Integer> getItems(Map<ShopItem, Sold> soldItems) {
      HashMap<ShopItem, Integer> counts = new HashMap<>();

      for (Entry<ShopItem, Sold> entry : soldItems.entrySet()) {
         counts.put(entry.getKey(), counts.getOrDefault(entry.getKey(), 0) + entry.getValue().getAmount());
      }

      return counts;
   }

   @Override
   public List<String> tabComplete(CommandSender sender, String command, String[] args) {
      if (PermissionsCache.hasPermission(sender, "OnyxShop.sellall")
         && PermissionsCache.hasPermission(sender, "OnyxShop.sellallhand")
         && PermissionsCache.hasPermission(sender, "OnyxShop.sellallitem")) {
         if (args.length == 1) {
            ArrayList suggestions = new ArrayList<>(this.plugin.getSupportedMatNames());
            suggestions.addAll(this.plugin.getItemManager().getAllLoaded());
            suggestions.add("hand");
            suggestions.add("inventory");
            if (!args[0].isEmpty()) {
               ArrayList partialMatches = new ArrayList();
               StringUtil.copyPartialMatches(args[0], suggestions, partialMatches);
               Collections.sort(partialMatches);
               return partialMatches;
            } else {
               return suggestions;
            }
         } else if (args.length != 2) {
            return Collections.emptyList();
         } else if (!args[1].isEmpty()) {
            ArrayList suggestions = new ArrayList();
            StringUtil.copyPartialMatches(args[1], Arrays.asList("8", "16", "32", "64", "128", "256", "512", "1024"), suggestions);
            Collections.sort(suggestions);
            return suggestions;
         } else {
            return Arrays.asList("8", "16", "32", "64", "128", "256", "512", "1024");
         }
      } else {
         return Collections.emptyList();
      }
   }

   private final class SelectedMat {
      private final Object item;

      public SelectedMat(Player player, String materialName) {
         ItemManager.CustomItem customItem = Sellall.this.plugin.getItemManager().getRegistered(materialName);
         if (customItem != null) {
            this.item = customItem;
         } else {
            Optional optional = XMaterial.matchXMaterial(materialName);
            if (optional.isPresent()) {
               XMaterial xMaterial = (XMaterial)optional.get();
               if (!xMaterial.isSupported()) {
                  SendMessage.warnMessage(player, Lang.MATERIAL_NOT_SUPPORTED.get(player) + " (" + materialName + ")");
                  throw new NullPointerException();
               } else if (xMaterial == XMaterial.AIR) {
                  SendMessage.warnMessage(player, Lang.CANNOT_SELL_AIR.get(player));
                  throw new NullPointerException();
               } else {
                  this.item = xMaterial;
               }
            } else {
               SendMessage.warnMessage(player, Lang.INVALID_ITEM_TYPE.get(player).replace("%type%", materialName));
               throw new NullPointerException();
            }
         }
      }

      public boolean match(ItemStack itemStack) {
         return this.item instanceof ItemManager.CustomItem
            ? ((ItemManager.CustomItem)this.item).match(itemStack)
            : XMaterial.matchXMaterial(itemStack).equals(this.item);
      }
   }
}
