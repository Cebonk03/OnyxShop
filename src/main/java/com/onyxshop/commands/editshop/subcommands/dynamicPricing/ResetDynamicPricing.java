package com.onyxshop.commands.editshop.subcommands.dynamicPricing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.ConfirmRequest;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop dynamicpricing reset <section> [item] | all} — resets stored dynamic
 * pricing for one item, a whole section, or every item, after chat confirmation.
 */
public class ResetDynamicPricing extends SubCommad {
   private final OnyxShop plugin;
   private final Methods methods;
   String section;
   String itemLoc;

   public ResetDynamicPricing(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "reset";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_RESET_DYNAMICPRICING_SUBCOMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_RESET_DYNAMICPRICING_SUBCOMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.dynamicpricing." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (!this.plugin.dynamicPricing) {
         SendMessage.warnMessage(sender, "DynamicPricing needs to be enabled to use this command, you may enable it inside the config.yml or per item/section.");
      } else if (args.length > 2) {
         if (!args[2].equalsIgnoreCase("all") && !args[2].equalsIgnoreCase("*")) {
            this.section = this.methods.getSection(sender, args[2]);
            if (this.section != null) {
               if (args.length > 3) {
                  this.itemLoc = this.methods.getShopItemLoc(sender, this.section, args[3]);
                  if (this.itemLoc != null) {
                     this.plugin.getDynamicPricingProvider().resetDynamicPricing(this.section + "." + this.itemLoc);
                     SendMessage.sendMessage(sender, Lang.DYNAMICPRICING_RESET_SPECIFIC_ITEM.get().replace("%itemPath%", this.section + "." + this.itemLoc));
                  }
               } else {
                  SendMessage.sendMessage(sender, this.getSyntax());
               }
            }
         } else {
            if (sender instanceof Player) {
               new ConfirmRequest(
                  this.plugin,
                  ChatColor.RED
                     + "Are you sure you want to continue? This will reset all dynamic pricing data from the database.\n"
                     + ChatColor.GREEN
                     + "Enter 'yes' or 'no' in chat to continue",
                  (Player)sender,
                  subCommand -> {
                     if (subCommand) {
                        this.plugin.resetDynamicPricing(sender);
                     }
                  }
               );
            } else {
               this.plugin.resetDynamicPricing(sender);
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
               List shopSections = this.plugin.getShopSections();
               shopSections.add("all");
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[2], shopSections, suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            List shopSections = this.plugin.getShopSections();
            shopSections.add("all");
            return shopSections;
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

               return this.plugin.getSection(args[2]).getShopItemLocs();
            }
         default:
            return null;
      }
   }
}
