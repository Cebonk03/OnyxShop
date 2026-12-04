package com.onyxshop.commands.editshop.subcommands.playerstock;

import java.util.ArrayList;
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
 * {@code /editshop playerstock reset <player|*> [<section> [item]]} — clears per-player
 * stock counters for the named player(s), section and/or item.
 */
public class ResetStock extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;
   String section;
   String itemLoc;
   String playerName;

   public ResetStock(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "reset";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_RESET_PLAYERSTOCK_COMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_RESET_PLAYERSTOCK_COMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.playerstock." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (args.length > 2) {
         this.playerName = args[2].equals("*") || args[2].equalsIgnoreCase("all") ? null : args[2];
         if (args.length > 3) {
            String selection = args[3].equals("*") ? null : args[3];
            if (selection != null) {
               this.section = this.methods.getSection(sender, selection);
               if (this.section == null) {
                  return;
               }
            } else {
               this.section = null;
            }

            if (this.section != null) {
               if (args.length <= 4) {
                  SendMessage.sendMessage(sender, this.getSyntax());
                  return;
               }

               selection = args[4].equals("*") ? null : args[4];
               if (selection != null) {
                  this.itemLoc = this.methods.getShopItemLoc(sender, this.section, selection);
                  if (this.itemLoc == null) {
                     return;
                  }

                  if (this.plugin.getLimitedStockProvider().getItemStockMode(this.section + "." + this.itemLoc) != 2) {
                     SendMessage.warnMessage(sender, "This item does not have any player stock limits");
                     return;
                  }
               } else {
                  this.itemLoc = null;
               }
            }

            try {
               long startTime = System.currentTimeMillis();
               this.plugin
                  .getLimitedStockProvider()
                  .resetItemStock(this.section, this.itemLoc, this.playerName == null ? null : Bukkit.getOfflinePlayer(this.playerName).getUniqueId(), 2);
               SendMessage.infoMessage(sender, Lang.STOCK_LIMIT_RESET_SUCCESSFUL.get().replace("%time%", String.valueOf(System.currentTimeMillis() - startTime)));
            } catch (Exception exception) {
               SendMessage.sendMessage(sender, "Failed to reset stock limit, see console for details");
               exception.printStackTrace();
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
               playerNames.add("*");
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[2], playerNames, suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            List names = this.plugin.getServer().getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList());
            names.add("*");
            return names;
         case 4:
            if (!args[3].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[3], this.plugin.getShopSections(), suggestions);
               Collections.sort(suggestions);
               suggestions.add("*");
               return suggestions;
            }

            ArrayList suggestions = new ArrayList<>(this.plugin.getShopSections());
            suggestions.add("*");
            return suggestions;
         case 5:
            if (args[3].equals("*") && !this.plugin.getShopSections().contains(args[3])) {
               return null;
            } else {
               if (!args[4].isEmpty()) {
                  ArrayList partialMatches = new ArrayList();
                  StringUtil.copyPartialMatches(args[4], this.plugin.getSection(args[3]).getShopItemLocs(), partialMatches);
                  Collections.sort(partialMatches);
                  partialMatches.add("*");
                  return partialMatches;
               }

               List shopItemLocs = this.plugin.getSection(args[3]).getShopItemLocs();
               shopItemLocs.add("*");
               return shopItemLocs;
            }
         default:
            return null;
      }
   }
}
