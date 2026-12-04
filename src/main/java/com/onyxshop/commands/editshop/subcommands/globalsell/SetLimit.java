package com.onyxshop.commands.editshop.subcommands.globalsell;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.command.CommandSender;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop globalsell set <section> <item> <amount>} — sets the server-wide sell
 * limit of a shop item for every player.
 */
public class SetLimit extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;
   String section;
   String itemLoc;
   int amount;

   public SetLimit(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "set";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_SET_GLOBALSELL_COMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_SET_GLOBALSELL_COMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.globalsell." + this.getName());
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
                        SendMessage.warnMessage(sender, Lang.NO_VALID_AMOUNT.get());
                        return;
                     }

                     ShopItem shopItem = this.plugin.getShopItem(this.section, this.itemLoc);
                     this.plugin.getLimitedSellProvider().setLimit(shopItem, null, this.amount);
                     SendMessage.sendMessage(sender, Lang.GLOBALSELL_SET_SUCCESSFUL.get().replace("%itemPath%", shopItem.getItemPath()));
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
