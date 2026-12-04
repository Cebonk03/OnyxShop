package com.onyxshop.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.base.PluginCommand;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.CommandHelper;
import com.onyxshop.util.CommandType;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.StringUtil;

/**
 * {@code /shopgive} command. Grants a section item to a player (or to the sender) with an
 * optional amount, honouring the item's buy-command and give-item settings.
 *
 * <p>Requires {@code OnyxShop.shopgive}; the sender must also have access to the named
 * section/item. Console and command-block senders must name an online target player.</p>
 */
public class ShopGive extends PluginCommand {
   public ShopGive(OnyxShop plugin, List<String> shopIds) {
      super(plugin, "shopgive", "Give a shop item to a player", "/shopgive <section> <itemIndex> [player] [amount]", "OnyxShop.shopgive", shopIds);
   }

   @Override
   public boolean execute(CommandSender sender, String command, String[] args) {
      if (!PermissionsCache.hasPermission(sender, "OnyxShop.shopgive")) {
         SendMessage.sendMessage(sender, Lang.NO_PERMISSIONS.get());
         return true;
      } else if (ConfigManager.badYaml != null) {
         SendMessage.sendMessage(sender, ChatColor.DARK_RED + "This command cannot be executed now, please fix the configuration formatting first!");
         return true;
      } else if (!this.hasAccessInWorld(sender)) {
         return true;
      } else if (args.length > 0) {
         if (this.plugin.getShopSections().stream().noneMatch(shopSection -> shopSection.equals(args[0]))) {
            SendMessage.sendMessage(sender, sender instanceof Player ? Lang.NO_SHOP_FOUND.get((Player)sender) : Lang.NO_SHOP_FOUND.get());
            return true;
         } else if (args.length > 1) {
            if (this.plugin.getSection(args[0]).getShopItemLocs().stream().noneMatch(shopSection -> shopSection.equals(args[1]))) {
               SendMessage.sendMessage(
                  sender,
                  (sender instanceof Player ? Lang.SECTION_DOES_NOT_CONTAIN_ITEM.get((Player)sender) : Lang.SECTION_DOES_NOT_CONTAIN_ITEM.get())
                     .replace("%shopsection%", args[0])
                     .replace("%itemLoc%", args[1])
               );
               return true;
            } else {
               if (args.length > 2 && !this.isInt(args[2])) {
                  Player player = this.plugin.getServer().getPlayer(args[2]);
                  if (player != null) {
                     ShopItem shopItem = this.plugin.getShopItem(args[0], args[1]);
                     int quantity = 1;
                     if (args.length > 3) {
                        quantity = this.getAmount(args[3]);
                        if (quantity < 1 || quantity > 128) {
                           SendMessage.sendMessage(sender, sender instanceof Player ? Lang.NO_VALID_AMOUNT.get((Player)sender) : Lang.NO_VALID_AMOUNT.get());
                           return true;
                        }
                     }

                     if (shopItem.isBuyCommand()) {
                        CommandHelper.executeCommandItem(shopItem, player, CommandType.BUY, "0", quantity);
                     }

                     if (!shopItem.isBuyCommand() || shopItem.isGiveItem()) {
                        SendMessage.sendMessage(
                           sender,
                           (sender instanceof Player ? Lang.SHOP_ITEM_GIVEN.get((Player)sender) : Lang.SHOP_ITEM_GIVEN.get())
                              .replace("%amount%", String.valueOf(quantity))
                              .replace("%section%", args[0])
                              .replace("%itemIndex%", args[1])
                              .replace("%material%", shopItem.getName())
                        );
                        this.giveItemStack(player, shopItem.getItemToGive(), quantity);
                     }
                  } else {
                     SendMessage.warnMessage(sender, sender instanceof Player ? Lang.PLAYER_NOT_ONLINE.get((Player)sender) : Lang.PLAYER_NOT_ONLINE.get());
                  }
               } else if (sender instanceof Player) {
                  ShopItem shopItem = this.plugin.getShopItem(args[0], args[1]);
                  int quantity = 1;
                  if (args.length > 2) {
                     quantity = this.getAmount(args[2]);
                     if (quantity < 1 || quantity > 128) {
                        SendMessage.chatToPlayer((Player)sender, Lang.NO_VALID_AMOUNT.get((Player)sender));
                        return true;
                     }
                  }

                  if (shopItem.isBuyCommand()) {
                     CommandHelper.executeCommandItem(shopItem, (Player)sender, CommandType.BUY, "0", quantity);
                  }

                  if (!shopItem.isBuyCommand() || shopItem.isGiveItem()) {
                     SendMessage.sendMessage(
                        sender,
                        Lang.SHOP_ITEM_RECEIVED
                           .get((Player)sender)
                           .replace("%amount%", String.valueOf(quantity))
                           .replace("%section%", args[0])
                           .replace("%itemIndex%", args[1])
                           .replace("%material%", shopItem.getName())
                     );
                     this.giveItemStack((Player)sender, shopItem.getItemToGive(), quantity);
                  }
               } else {
                  SendMessage.sendMessage(sender, ChatColor.GREEN + "/shopgive <section> <itemIndex> [player] [amount]");
               }

               return true;
            }
         } else {
            SendMessage.sendMessage(sender, ChatColor.GREEN + "/shopgive <section> <itemIndex> [player] [amount]");
            return true;
         }
      } else {
         SendMessage.sendMessage(sender, ChatColor.GREEN + "/shopgive <section> <itemIndex> [player] [amount]");
         return true;
      }
   }

   private void giveItemStack(Player player, ItemStack template, int amount) {
      // getItemToGive() is the live shop template: never mutate it, or /shopgive would change
      // the item (and stack size) every other player buys until the next reload.
      ItemStack itemStack = new ItemStack(template);
      itemStack.setAmount(amount);
      for (ItemStack stack : this.getStacks(itemStack)) {
         this.giveItem(player, stack);
      }
   }

   private void giveItem(Player player, ItemStack itemStack) {
      // Drop every stack that did not fit. Stopping after two silently deleted the rest,
      // which is easy to hit when an oversized give is split into many small stacks.
      for (ItemStack overflow : player.getInventory().addItem(new ItemStack[]{itemStack}).values()) {
         player.getWorld().dropItem(player.getLocation(), overflow);
      }
   }

   private ItemStack[] getStacks(ItemStack itemStack) {
      int amount = itemStack.getAmount();
      int maxStackSize = itemStack.getMaxStackSize();
      double exactStacks = (double)amount / maxStackSize;
      int fullStacks = (int)Math.floor(exactStacks);
      int stackCount = exactStacks == Math.floor(exactStacks) ? fullStacks : (int)Math.ceil(exactStacks);
      int remaining = amount;
      ItemStack[] stacks = new ItemStack[stackCount];
      if (fullStacks >= 1) {
         for (int index = 0; index < fullStacks; index++) {
            ItemStack filledStack = new ItemStack(itemStack);
            filledStack.setAmount(maxStackSize);
            stacks[index] = filledStack;
            remaining -= maxStackSize;
         }
      }

      if (remaining >= 1) {
         ItemStack remainderStack = new ItemStack(itemStack);
         remainderStack.setAmount(remaining);
         stacks[stackCount - 1] = remainderStack;
      }

      return stacks;
   }

   private void setAmount(ItemStack itemStack, String amountText) {
      try {
         itemStack.setAmount(Integer.parseInt(amountText));
      } catch (NumberFormatException exception) {
      }
   }

   private int getAmount(String amountText) {
      try {
         return Integer.parseInt(amountText);
      } catch (NumberFormatException exception) {
         return -1;
      }
   }

   private boolean isLimit(String amountText, ItemStack itemStack) {
      try {
         return Integer.parseInt(amountText) > 128;
      } catch (NumberFormatException exception) {
         return true;
      }
   }

   private boolean isInt(String amountText) {
      try {
         Integer.parseInt(amountText);
         return true;
      } catch (NumberFormatException exception) {
         return false;
      }
   }

   private boolean hasAccessInWorld(CommandSender sender) {
      return !(sender instanceof Player) ? true : this.hasAccessInWorld((Player)sender);
   }

   @Override
   public List<String> tabComplete(CommandSender sender, String command, String[] args) {
      if (!PermissionsCache.hasPermission(sender, "OnyxShop.shopgive")) {
         return Collections.emptyList();
      } else {
         switch (args.length) {
            case 1:
               if (!args[0].isEmpty()) {
                  ArrayList suggestions = new ArrayList();
                  StringUtil.copyPartialMatches(args[0], this.plugin.getShopSections(), suggestions);
                  Collections.sort(suggestions);
                  return suggestions;
               }

               return this.plugin.getShopSections();
            case 2:
               if (!this.isSection(args[0])) {
                  return null;
               } else {
                  if (!args[1].isEmpty()) {
                     ArrayList suggestions = new ArrayList();
                     StringUtil.copyPartialMatches(args[1], this.plugin.getSection(args[0]).getShopItemLocs(), suggestions);
                     Collections.sort(suggestions);
                     return suggestions;
                  }

                  return this.plugin.getSection(args[0]).getShopItemLocs();
               }
            case 3:
               return this.plugin.getServer().getOnlinePlayers().stream().<String>map(Player::getName).collect(Collectors.toList());
            case 4:
               return Arrays.asList("1", "16", "32", "64", "128");
            default:
               return null;
         }
      }
   }

   private boolean isSection(String sectionId) {
      return this.plugin.getShopSections().contains(sectionId);
   }
}
