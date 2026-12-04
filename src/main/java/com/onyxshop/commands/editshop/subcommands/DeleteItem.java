package com.onyxshop.commands.editshop.subcommands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.command.CommandSender;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop deleteitem <section> <itemLoc>} — removes an item entry from a shop
 * section's page configuration.
 */
public class DeleteItem extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;
   String section;
   String itemLoc;

   public DeleteItem(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "deleteitem";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_REMOVE_ITEM_SUBCOMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_REMOVE_ITEM_SUBCOMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (args.length > 1) {
         this.section = this.methods.getSection(sender, args[1]);
         if (this.section != null) {
            if (args.length > 2) {
               this.itemLoc = this.methods.getItemLoc(sender, this.section, args[2]);
               if (this.itemLoc != null) {
                  this.removeItem(sender);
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
         case 2:
            if (!args[1].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[1], this.plugin.getShopSections(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getShopSections();
         case 3:
            if (this.isSection(args[1])) {
               if (!args[2].isEmpty()) {
                  ArrayList suggestions = new ArrayList();
                  StringUtil.copyPartialMatches(args[2], this.plugin.getSection(args[1]).getItemLocs(), suggestions);
                  Collections.sort(suggestions);
                  return suggestions;
               }

               return this.plugin.getSection(args[1]).getItemLocs();
            }

            return null;
         default:
            return null;
      }
   }

   private boolean isSection(String sectionId) {
      return this.plugin.getShopSections().contains(sectionId);
   }

   private List<String> getClosest(String prefix, Set<String> candidates) {
      ArrayList suggestions = new ArrayList();
      StringUtil.copyPartialMatches(prefix, candidates, suggestions);
      Collections.sort(suggestions);
      return suggestions;
   }

   private void removeItem(Object sender) {
      SendMessage.sendMessage(sender, Lang.EDITSHOP_REMOVING_ITEM.get());
      ConfigManager.getShop(this.section).set("pages." + this.itemLoc, null);
      ConfigManager.saveShop(this.section);
      SendMessage.sendMessage(sender, Lang.EDITSHOP_REMOVE_ITEM_SUCCESSFUL.get().replace("%itemPath%", this.section + "." + this.itemLoc));
      SendMessage.sendMessage(sender, Lang.EDITSHOP_RELOAD_SHOP_TO_SEE_CHANGES.get());
   }
}
