package com.onyxshop.commands.editshop.subcommands.globalstock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.command.CommandSender;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop globalstock add <section> <item> <amount>} — adds to the server-wide
 * stock counter of a shop item.
 */
public class AddStock extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;
   String section;
   String itemLoc;
   int amount;

   public AddStock(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "add";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_ADD_GLOBALSTOCK_COMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_ADD_GLOBALSTOCK_COMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.globalstock." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (args.length > 2) {
         this.section = this.methods.getSection(sender, args[2]);
         if (this.section != null) {
            if (args.length > 3) {
               this.itemLoc = this.methods.getShopItemLoc(sender, this.section, args[3]);
               if (this.itemLoc != null) {
                  if (args.length > 4) {
                     try {
                        this.amount = Integer.parseInt(args[4]);
                     } catch (NumberFormatException exception) {
                        SendMessage.sendMessage(sender, Lang.NO_VALID_AMOUNT.get());
                        return;
                     }

                     String sectionId = this.section + "." + this.itemLoc;
                     this.plugin.getLimitedStockProvider().addItemStock(sectionId, this.amount);
                     SendMessage.sendMessage(sender, Lang.GLOBALSTOCK_SET_SUCCESSFUL.get().replace("%itemPath%", sectionId));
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
   }

   @Override
   public List<String> getTabCompletion(String[] args) {
      switch (args.length) {
         case 3:
            if (!args[2].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[2], this.plugin.getShopSections(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getShopSections();
         case 4:
            if (!this.plugin.getShopSections().contains(args[2])) {
               return null;
            } else {
               if (!args[3].isEmpty()) {
                  ArrayList suggestions = new ArrayList();
                  StringUtil.copyPartialMatches(args[3], this.plugin.getSection(args[2]).getShopItemLocs(), suggestions);
                  Collections.sort(suggestions);
                  return suggestions;
               }

               return new ArrayList<>(this.plugin.getSection(args[2]).getShopItemLocs());
            }
         case 5:
            return Arrays.asList("1", "5", "10", "25");
         default:
            return null;
      }
   }
}
