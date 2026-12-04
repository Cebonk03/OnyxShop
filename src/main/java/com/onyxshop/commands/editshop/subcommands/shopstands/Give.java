package com.onyxshop.commands.editshop.subcommands.shopstands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.stands.StandType;
import com.onyxshop.util.ItemBuilder;
import com.onyxshop.util.PermissionsCache;
import com.onyxshop.util.exceptions.StandLoadException;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop shopstands give <standType> <section> <index>} — gives the executing player a
 * shop stand item bound to the given shop item. Only players can use this subcommand; the item is
 * added to their inventory, or refused when no slot is free.
 */
public class Give extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;
   StandType type;
   String section;
   String itemLoc;

   public Give(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "give";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_SHOPSTANDS_GIVE_SUBCOMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_SHOPSTANDS_GIVE_SUBCOMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.shopstands." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (sender instanceof Player) {
         if (args.length > 2) {
            try {
               this.type = StandType.fromName(args[2]);
            } catch (StandLoadException exception) {
               SendMessage.sendMessage(sender, Lang.INVALID_SHOP_STAND_TYPE.get().replace("%values%", String.join(",", StandType.getSupported())));
               return;
            }

            if (!this.type.getType().isSupported()) {
               SendMessage.sendMessage(sender, Lang.STAND_TYPE_NOT_SUPPORTED.get().replace("%type%", this.type.name()));
            } else if (args.length > 3) {
               this.section = this.methods.getSection(sender, args[3]);
               if (this.section != null) {
                  if (args.length > 4) {
                     this.itemLoc = this.methods.getShopItemLoc(sender, this.section, args[4]);
                     if (this.itemLoc != null) {
                        String sectionId = this.section + "." + this.itemLoc;
                        ItemBuilder itemBuilder = new ItemBuilder(this.type.getType().parseItem());
                        itemBuilder.setDisplayName(Lang.DEFAULT_SHOP_STAND_ITEM_NAME.get());
                        itemBuilder.withLore(Lang.DEFAULT_SHOP_STAND_ITEM_LORE.get().replace("%item%", sectionId));
                        ItemStack itemStack = this.plugin.versionHandler.setNBTString(itemBuilder.build(), "shopstand_item", sectionId);
                        Player player = (Player)sender;
                        if (player.getInventory().firstEmpty() == -1) {
                           SendMessage.chatToPlayer(player, Lang.NOT_ENOUGH_SPACE_INSIDE_INVENTORY.get());
                        } else {
                           player.getInventory().addItem(new ItemStack[]{itemStack});
                           SendMessage.chatToPlayer(player, Lang.SHOP_STAND_ITEM_RECEIVED.get().replace("%amount%", String.valueOf(1)).replace("%item%", sectionId));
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
   }

   private boolean isSection(String sectionId) {
      if (this.plugin.getShopSections().contains(sectionId)) {
         this.section = sectionId;
         return true;
      } else {
         return false;
      }
   }

   @Override
   public List<String> getTabCompletion(String[] args) {
      switch (args.length) {
         case 3:
            if (!args[2].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[2], StandType.getSupported(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return StandType.getSupported();
         case 4:
            if (!args[3].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[3], this.plugin.getShopSections(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getShopSections();
         case 5:
            if (!this.isSection(args[3])) {
               return null;
            } else {
               if (!args[2].isEmpty()) {
                  ArrayList suggestions = new ArrayList();
                  StringUtil.copyPartialMatches(args[4], this.plugin.getSection(args[3]).getItemLocs(), suggestions);
                  Collections.sort(suggestions);
                  return suggestions;
               }

               return this.plugin.getSection(args[1]).getShopItemLocs();
            }
         default:
            return null;
      }
   }
}
