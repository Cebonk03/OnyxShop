package com.onyxshop.commands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.base.PluginCommands;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.MainMenu;
import com.onyxshop.objects.ShopSearch;
import com.onyxshop.objects.TransactionMenu;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.util.AnvilGUI;
import com.onyxshop.util.BackButton;
import com.onyxshop.util.PermissionsCache;
import com.onyxshop.util.Transaction;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.StringUtil;

/**
 * {@code /shop} command. Opens the main menu for a player, or for console/command-block
 * senders opens a section, page, item transaction or the anvil-based search GUI on behalf
 * of a named player.
 *
 * <p>Permission flow: the base {@code OnyxShop.shop} node gates tab completion and normal
 * use, {@code OnyxShop.shop.search} gates the search GUI and {@code OnyxShop.shop.<section>}
 * gates each section. Tab completion and section opening only offer sections the sender may
 * access.</p>
 */
public class Shop extends PluginCommands {
   public Shop(OnyxShop plugin, List<String> shopIds, List<String> disabledWorlds) {
      super(plugin, (String)shopIds.get(0), "Opens the server shop", "/" + (String)shopIds.remove(0) + " <section/search>", "OnyxShop.shop", shopIds, disabledWorlds);
   }

   @Override
   public boolean execute(CommandSender sender, String command, String[] args) {
      if (ConfigManager.badYaml != null) {
         SendMessage.sendMessage(sender, ChatColor.DARK_RED + "This command cannot be executed now, please fix the configuration formatting first!");
         return true;
      } else {
         if (sender instanceof Player) {
            Player player = (Player)sender;
            if (this.canUse(player)) {
               if (args.length == 0) {
                  MainMenu.open(player);
                  this.plugin.getSoundEffects().openMainMenu(player);
               } else if (this.plugin.shopSearch && args[0].equalsIgnoreCase("search")) {
                  if (PermissionsCache.hasPermission(player, "OnyxShop.shop.search")) {
                     if (args.length == 1) {
                        new AnvilGUI.Builder()
                           .onComplete((viewer, input) -> {
                              new ShopSearch(viewer, input);
                              return AnvilGUI.Response.close();
                           })
                           // Refresh one tick after close: the server is still mid-close, so an immediate update can be discarded.
                           .onClose(viewer -> OnyxShop.getInstance().runTaskLaterFor(player::updateInventory, player, 1L))
                           .itemLeft(new ItemStack(Material.NAME_TAG))
                           .text(Lang.SHOPSEARCH_PRE_ENTERED_VALUE.get(player).getLegacy())
                           .title(TitleManager.get(TitleManager.Menu.SHOPSEARCH, player).getLegacy())
                           .plugin(OnyxShop.getInstance())
                           .open(player);
                     } else {
                        new ShopSearch(player, args[1]);
                     }
                  } else {
                     SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS.get(player));
                  }
               } else if (this.plugin.getShopSections().contains(args[0]) && !this.plugin.getSection(args[0]).isSubSection()) {
                  if (PermissionsCache.hasPermission(player, "OnyxShop.shop." + args[0])) {
                     if (args.length == 2) {
                        try {
                           int pageNumber = Integer.parseInt(args[1]);
                           ShopSection section = this.plugin.getSection(args[0]);
                           if (section.getShopPageItems(pageNumber) == null) {
                              throw new NumberFormatException();
                           }

                           section.openShopSection(player, pageNumber, BackButton.DIRECT);
                        } catch (NumberFormatException exception) {
                           SendMessage.warnMessage(player, Lang.NO_SHOP_PAGE_FOUND.get(player).replace("%page%", args[1]));
                        }
                     } else {
                        this.plugin.getSection(args[0]).openShopSection(player, BackButton.DIRECT);
                     }
                  } else {
                     SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS_TO_OPEN_SHOP.get(player));
                  }
               } else {
                  SendMessage.chatToPlayer(player, Lang.NO_SHOP_FOUND.get(player));
               }
            }
         } else if (sender instanceof ConsoleCommandSender || sender instanceof BlockCommandSender || sender instanceof RemoteConsoleCommandSender) {
            if (args.length == 0) {
               SendMessage.warnMessage(sender, ChatColor.RED + "Not enough params: /shop <section/search> <player> [page/searchParam]");
            } else if (args.length == 1) {
               Player player = this.plugin.getServer().getPlayer(args[0]);
               if (player != null) {
                  MainMenu.open(player);
                  this.plugin.getSoundEffects().openMainMenu(player);
               } else {
                  SendMessage.warnMessage(sender, Lang.PLAYER_NOT_ONLINE.get());
               }
            } else {
               if (args.length < 2) {
                  return false;
               }

               Player player = this.plugin.getServer().getPlayer(args[1]);
               if (player != null) {
                  if (this.plugin.shopSearch && args[0].equalsIgnoreCase("search")) {
                     if (args.length == 2) {
                        new AnvilGUI.Builder()
                           .onComplete((viewer, input) -> {
                              new ShopSearch(viewer, input);
                              return AnvilGUI.Response.close();
                           })
                           // Refresh one tick after close: the server is still mid-close, so an immediate update can be discarded.
                           .onClose(viewer -> OnyxShop.getInstance().runTaskLaterFor(viewer::updateInventory, viewer, 1L))
                           .itemLeft(new ItemStack(Material.NAME_TAG))
                           .text(Lang.SHOPSEARCH_PRE_ENTERED_VALUE.get(player).getLegacy())
                           .title(TitleManager.get(TitleManager.Menu.SHOPSEARCH, player).getLegacy())
                           .plugin(OnyxShop.getInstance())
                           .open(player);
                     } else {
                        new ShopSearch(player, args[2]);
                     }
                  } else if (this.plugin.getShopSections().contains(args[0])) {
                     if (args.length >= 3) {
                        if (args[2].matches("-?\\d+")) {
                           try {
                              int pageNumber = Integer.parseInt(args[2]);
                              ShopSection section = this.plugin.getSection(args[0]);
                              if (section.getShopPageItems(pageNumber) == null) {
                                 throw new NumberFormatException();
                              }

                              section.openShopSection(player, pageNumber, BackButton.DIRECT_CONSOLE);
                           } catch (NumberFormatException exception) {
                              SendMessage.warnMessage(sender, Lang.NO_SHOP_PAGE_FOUND.get().replace("%page%", args[2]));
                           }
                        } else if (this.plugin.getSection(args[0]).getItemLocs().contains(args[2])) {
                           if (args.length >= 4) {
                              try {
                                 Transaction.Mode mode = Transaction.Mode.valueOf(args[3].toUpperCase());
                                 new TransactionMenu(
                                       player,
                                       this.plugin.getShopItem(args[0], args[2]),
                                       null,
                                       BackButton.DIRECT_CONSOLE,
                                       mode,
                                       mode == Transaction.Mode.BUY ? Transaction.Type.BUY_SCREEN : Transaction.Type.SELL_SCREEN,
                                       1
                                    )
                                    .open(false);
                              } catch (IllegalArgumentException exception) {
                                 SendMessage.warnMessage(sender, ChatColor.RED + "Invalid transaction mode, should be buy/sell");
                              }
                           } else {
                              SendMessage.warnMessage(sender, ChatColor.RED + "/shop <section> <player> <item> <buy/sell>");
                           }
                        } else {
                           SendMessage.warnMessage(
                              sender, Lang.SECTION_DOES_NOT_CONTAIN_ITEM.get().replace("%shopsection%", args[0]).replace("%itemLoc%", args[2])
                           );
                        }
                     } else {
                        this.plugin.getSection(args[0]).openShopSection(player, BackButton.DIRECT_CONSOLE);
                     }
                  } else {
                     SendMessage.warnMessage(sender, Lang.NO_SHOP_FOUND.get());
                  }
               } else {
                  SendMessage.warnMessage(sender, Lang.PLAYER_NOT_ONLINE.get());
               }
            }
         }

         return true;
      }
   }

   @Override
   public List<String> tabComplete(CommandSender sender, String command, String[] args) {
      if (!PermissionsCache.hasPermission(sender, "OnyxShop.shop")) {
         return Collections.emptyList();
      } else if (args.length == 1) {
         List suggestions = this.plugin
            .getSections()
            .values()
            .stream()
            .filter(
               shopSection -> !shopSection.isSubSection() && !shopSection.isCommandItem() && PermissionsCache.hasPermission(sender, "OnyxShop.shop." + shopSection.getSection())
            )
            .map(ShopSection::getSection)
            .collect(Collectors.toList());
         if (this.plugin.shopSearch) {
            suggestions.add("search");
         }

         if (!args[0].isEmpty()) {
            ArrayList partialMatches = new ArrayList();
            StringUtil.copyPartialMatches(args[0], suggestions, partialMatches);
            Collections.sort(partialMatches);
            return partialMatches;
         } else {
            return suggestions;
         }
      } else {
         if (args.length == 2 && !args[0].equalsIgnoreCase("search")) {
            ShopSection section = this.plugin.getSection(args[0]);
            if (section != null) {
               return IntStream.rangeClosed(1, section.getPages()).mapToObj(String::valueOf).collect(Collectors.toList());
            }
         }

         return Collections.emptyList();
      }
   }
}
