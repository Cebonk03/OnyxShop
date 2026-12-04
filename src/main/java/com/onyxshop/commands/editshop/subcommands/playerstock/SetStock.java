package com.onyxshop.commands.editshop.subcommands.playerstock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop playerstock set <player|*> <section> <item> <amount>} — sets the
 * per-player stock counter of a shop item.
 */
public class SetStock extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;
   String section;
   String itemLoc;
   String playerName;
   int amount;

   public SetStock(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "set";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_SET_PLAYERSTOCK_COMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_SET_PLAYERSTOCK_COMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.playerstock." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (args.length > 2) {
         this.playerName = args[2].equalsIgnoreCase("all") || args[2].equals("*") ? null : args[2];
         if (args.length > 3) {
            this.section = this.methods.getSection(sender, args[3]);
            if (this.section != null) {
               if (args.length > 4) {
                  this.itemLoc = this.methods.getShopItemLoc(sender, this.section, args[4]);
                  if (this.itemLoc != null) {
                     if (args.length > 5) {
                        try {
                           this.amount = Integer.parseInt(args[5]);
                        } catch (NumberFormatException exception) {
                           SendMessage.sendMessage(sender, Lang.NO_VALID_AMOUNT.get());
                           return;
                        }

                        this.plugin
                           .getLimitedStockProvider()
                           .setItemStock(
                              this.section + "." + this.itemLoc,
                              this.playerName == null ? null : Bukkit.getOfflinePlayer(this.playerName).getUniqueId(),
                              2,
                              this.amount
                           );
                        if (this.playerName == null) {
                           SendMessage.sendMessage(sender, Lang.PLAYERSTOCK_SET_ALL_PLAYERS.get().replace("%itemPath%", this.section + "." + this.itemLoc));
                        } else {
                           SendMessage.sendMessage(
                              sender,
                              Lang.PLAYERSTOCK_SET_SUCCESSFUL
                                 .get()
                                 .replace("%player%", this.playerName)
                                 .replace("%itemPath%", this.section + "." + this.itemLoc)
                           );
                        }
                     } else {
                        SendMessage.sendMessage(sender, this.getSyntax());
                     }
                  }
               } else {
                  SendMessage.sendMessage(sender, this.getSyntax());
               }
            }
         } else {
            SendMessage.sendMessage(sender, this.getSyntax());
         }
      } else {
         SendMessage.sendMessage(sender, this.getSyntax());
      }
   }

   @Override
   public List<String> getTabCompletion(String[] args) {
      switch (args.length) {
         case 3:
            if (!args[2].isEmpty()) {
               List playerNames = this.plugin.getServer().getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList());
               playerNames.add("all");
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[2], playerNames, suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            List names = this.plugin.getServer().getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList());
            names.add("all");
            return names;
         case 4:
            if (!args[3].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[3], this.plugin.getShopSections(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getShopSections();
         case 5:
            if (!this.plugin.getShopSections().contains(args[3])) {
               return null;
            } else {
               if (!args[4].isEmpty()) {
                  ArrayList suggestions = new ArrayList();
                  StringUtil.copyPartialMatches(args[4], this.plugin.getSection(args[3]).getShopItemLocs(), suggestions);
                  Collections.sort(suggestions);
                  return suggestions;
               }

               return this.plugin.getSection(args[3]).getShopItemLocs();
            }
         case 6:
            return Arrays.asList("1", "5", "10", "25");
         default:
            return null;
      }
   }
}
