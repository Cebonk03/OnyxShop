package com.onyxshop.commands.editshop.subcommands;

import java.util.ArrayList;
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
 * {@code /editshop deletesection <section>} — deletes a shop section's config and shops file.
 */
public class DeleteSection extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;
   private String section;

   public DeleteSection(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "deletesection";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_REMOVE_SECTION_SUBCOMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_REMOVE_SECTION_SUBCOMMAND_SYNTAX.get().getLegacy();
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
            this.deleteSection(sender);
         }
      } else {
         SendMessage.warnMessage(sender, this.getSyntax());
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
         default:
            return null;
      }
   }

   private void deleteSection(Object sender) {
      SendMessage.sendMessage(sender, Lang.EDITSHOP_REMOVING_SECTION.get());
      this.plugin.getConfigManager().deleteSection(this.section);
      this.plugin.getConfigManager().deleteShopsConfig(this.section);
      SendMessage.sendMessage(sender, Lang.EDITSHOP_REMOVED_SECTION.get().replace("%itemPath%", "ShopSections." + this.section));
      SendMessage.sendMessage(sender, Lang.EDITSHOP_RELOAD_SHOP_TO_SEE_CHANGES.get());
   }
}
