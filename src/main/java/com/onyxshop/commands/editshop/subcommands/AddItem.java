package com.onyxshop.commands.editshop.subcommands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.files.config.Config;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop additem <section> <material> <buyPrice> <sellPrice> [<displayName...>]} —
 * appends a material item to the named section at the next free slot/page position.
 */
public class AddItem extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;
   String section;
   String material;
   String displayname;
   Double buyPrice;
   Double sellPrice;

   public AddItem(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "additem";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_ADD_ITEM_SUBCOMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_ADD_ITEM_SUBCOMMAND_SYNTAX.get().getLegacy();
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
               this.material = this.methods.getMaterial(sender, args[2]);
               if (this.material != null) {
                  if (args.length > 3) {
                     this.buyPrice = this.methods.getPrice(sender, args[3]);
                     if (this.buyPrice != null) {
                        if (args.length > 4) {
                           this.sellPrice = this.methods.getPrice(sender, args[4]);
                           if (this.sellPrice != null) {
                              if (args.length > 5) {
                                 StringBuilder builder = new StringBuilder();

                                 for (int index = 5; index < args.length; index++) {
                                    builder.append(args[index]).append(" ");
                                 }

                                 this.displayname = builder.substring(0, builder.length() - 1);
                              }

                              this.addItemToShopsConfig(sender);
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
            if (!args[2].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[2], this.plugin.getSupportedMatNames(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getSupportedMatNames();
         case 4:
         case 5:
            String lastArg = args[args.length - 1];
            if (!lastArg.isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(lastArg, this.plugin.getExamplePrices(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getExamplePrices();
         case 6:
            if (!args[5].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[0], this.methods.getExampleItemNames(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.methods.getExampleItemNames();
         default:
            return null;
      }
   }

   private void addItemToShopsConfig(Object sender) {
      SendMessage.sendMessage(sender, Lang.EDITSHOP_ADDING_ITEM.get().replace("%shop%", this.section));
      String nextAvailablePosition = this.getNextAvailablePosition();
      ConfigManager.getShop(this.section).set(nextAvailablePosition + ".material", this.material);
      if (this.displayname != null) {
         ConfigManager.getShop(this.section).set(nextAvailablePosition + ".displayname", this.displayname);
      }

      ConfigManager.getShop(this.section).set(nextAvailablePosition + ".buy", this.buyPrice);
      ConfigManager.getShop(this.section).set(nextAvailablePosition + ".sell", this.sellPrice);
      ConfigManager.saveShop(this.section);
      SendMessage.sendMessage(sender, Lang.EDITSHOP_ADD_ITEM_SUCCESSFUL.get().replace("%shop%", this.section).replace("%itemPath%", nextAvailablePosition));
      SendMessage.sendMessage(sender, Lang.EDITSHOP_RELOAD_SHOP_TO_SEE_CHANGES.get());
   }

   private String getNextAvailablePosition() {
      Config config = ConfigManager.getShop(this.section);
      if (this.plugin.getShopType(this.section) == ShopType.CATEGORY) {
         ConfigurationSection pages = config.getConfigurationSection("pages");
         if (pages == null || pages.getKeys(false).isEmpty()) {
            return "pages.page1.items.1";
         }

         LinkedList sectionIds = new LinkedList(pages.getKeys(false));
         String lastShopId = (String)sectionIds.get(sectionIds.size() - 1);
         int pageSlots = CalculateAmount.getPageContentSlots(config.getInt("pages." + lastShopId + ".gui-rows", 6), this.plugin.navBar.isEnabled(this.section));
         ConfigurationSection pageItems = config.getConfigurationSection("pages." + lastShopId + ".items");
         if (pageItems == null) {
            return "pages." + lastShopId + ".items.1";
         }

         if (pageItems.getKeys(false).size() >= pageSlots) {
            return "pages.page" + Methods.getNextPageNumber(pages) + ".items.1";
         } else {
            Set keys = pageItems.getKeys(false);
            int nextSlot = keys.size() + 1;

            while (keys.contains(String.valueOf(nextSlot))) {
               nextSlot++;
            }

            return "pages." + lastShopId + ".items." + nextSlot;
         }
      } else if (this.plugin.getShopType(this.section) != ShopType.ROTATING) {
         return null;
      } else {
         ConfigurationSection items = config.getConfigurationSection("items");
         if (items == null) {
            return "items.1";
         }

         Set keys = items.getKeys(false);
         int nextSlot = keys.size() + 1;

         while (keys.contains(String.valueOf(nextSlot))) {
            nextSlot++;
         }

         return "items." + nextSlot;
      }
   }
}
