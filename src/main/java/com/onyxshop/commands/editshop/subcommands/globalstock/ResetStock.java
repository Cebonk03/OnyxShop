package com.onyxshop.commands.editshop.subcommands.globalstock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop globalstock reset <section> [item]} — clears the server-wide stock
 * counters of one item, a section, or all items. A {@code *} argument widens the scope.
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
      return Lang.EDITSHOP_RESET_GLOBALSTOCK_COMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_RESET_GLOBALSTOCK_COMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.globalstock." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (args.length > 2) {
         String selection = args[2].equals("*") ? null : args[2];
         if (selection != null) {
            this.section = this.methods.getSection(sender, selection);
            if (this.section == null) {
               return;
            }
         } else {
            this.section = null;
         }

         if (this.section != null) {
            if (args.length <= 3) {
               SendMessage.sendMessage(sender, this.getSyntax());
               return;
            }

            selection = args[3].equals("*") ? null : args[3];
            if (selection != null) {
               this.itemLoc = this.methods.getShopItemLoc(sender, this.section, selection);
               if (this.itemLoc == null) {
                  return;
               }

               if (this.plugin.getLimitedStockProvider().getItemStockMode(this.section + "." + this.itemLoc) != 1) {
                  SendMessage.warnMessage(sender, "This item does not have any global stock limits");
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
               .resetItemStock(this.section, this.itemLoc, this.playerName == null ? null : Bukkit.getOfflinePlayer(this.playerName).getUniqueId(), 1);
            SendMessage.infoMessage(sender, Lang.STOCK_LIMIT_RESET_SUCCESSFUL.get().replace("%time%", String.valueOf(System.currentTimeMillis() - startTime)));
         } catch (Exception exception) {
            SendMessage.warnMessage(sender, "Failed to reset stock limit, see console for details");
            exception.printStackTrace();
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
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[2], this.plugin.getShopSections(), suggestions);
               Collections.sort(suggestions);
               suggestions.add("*");
               return suggestions;
            }

            ArrayList suggestions = new ArrayList<>(this.plugin.getShopSections());
            suggestions.add("*");
            return suggestions;
         case 4:
            if (args[2].equals("*") && !this.plugin.getShopSections().contains(args[2])) {
               return null;
            } else {
               if (!args[3].isEmpty()) {
                  ArrayList partialMatches = new ArrayList();
                  StringUtil.copyPartialMatches(args[3], this.plugin.getSection(args[2]).getShopItemLocs(), partialMatches);
                  Collections.sort(partialMatches);
                  partialMatches.add("*");
                  return partialMatches;
               }

               List shopItemLocs = this.plugin.getSection(args[2]).getShopItemLocs();
               shopItemLocs.add("*");
               return shopItemLocs;
            }
         default:
            return null;
      }
   }
}
