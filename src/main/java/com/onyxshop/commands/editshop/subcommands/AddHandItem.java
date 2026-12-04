package com.onyxshop.commands.editshop.subcommands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.files.config.Config;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop addhanditem <section> <buyPrice> <sellPrice>} — appends the item currently
 * held by the player to the named section, placing it at the next free slot/page position.
 * Unlike {@code additem} there is no display-name argument; extra arguments are ignored.
 * Passing {@code -unsafe} in the arguments skips the safety checks performed when serialising
 * the item.
 */
public class AddHandItem extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;
   String section;
   Double buyPrice;
   Double sellPrice;

   public AddHandItem(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "addhanditem";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_ADD_HAND_ITEM_SUBCOMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_ADD_HAND_ITEM_SUBCOMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (sender instanceof Player) {
         Player player = (Player)sender;
         if (args.length > 1) {
            this.section = this.methods.getSection(player, args[1]);
            if (this.section != null) {
               if (args.length > 2) {
                  this.buyPrice = this.methods.getPrice(player, args[2]);
                  if (this.buyPrice != null) {
                     if (args.length > 3) {
                        this.sellPrice = this.methods.getPrice(player, args[3]);
                        if (this.sellPrice != null) {
                           this.addItemToShopsConfig(player, this.plugin.versionHandler.getItemInHand(player), Arrays.asList(args).contains("-unsafe"));
                        }
                     } else {
                        SendMessage.sendMessage(player, this.getSyntax());
                     }
                  }
               } else {
                  SendMessage.sendMessage(player, this.getSyntax());
               }
            }
         } else {
            SendMessage.sendMessage(player, this.getSyntax());
         }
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
         case 4:
            String lastShopId = args[args.length - 1];
            if (!lastShopId.isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(lastShopId, this.plugin.getExamplePrices(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getExamplePrices();
         default:
            return null;
      }
   }

   private void addItemToShopsConfig(Player player, ItemStack itemStack, boolean unsafe) {
      SendMessage.chatToPlayer(player, Lang.EDITSHOP_ADDING_ITEM.get().replace("%shop%", this.section));
      String itemId = "pages." + this.getNextAvailablePosition();
      Map<String, Object> shopItem = this.plugin.createItem.getShopItem(itemStack, this.buyPrice, this.sellPrice, unsafe);

      for (String key : shopItem.keySet()) {
         ConfigManager.getShop(this.section).set(itemId + "." + key, shopItem.get(key));
      }

      ConfigManager.saveShop(this.section);
      SendMessage.chatToPlayer(player, Lang.EDITSHOP_ADD_ITEM_SUCCESSFUL.get().replace("%shop%", this.section).replace("%itemPath%", itemId));
      SendMessage.chatToPlayer(player, Lang.EDITSHOP_RELOAD_SHOP_TO_SEE_CHANGES.get());
   }

   private String getNextAvailablePosition() {
      Config config = ConfigManager.getShop(this.section);
      ConfigurationSection pages = config.getConfigurationSection("pages");
      if (pages == null) {
         return "page1.items.1";
      } else {
         int size = pages.getKeys(false).size();
         if (size == 0) {
            return "page1.items.1";
         } else {
            LinkedList sectionIds = new LinkedList(pages.getKeys(false));
            String lastShopId = (String)sectionIds.get(size - 1);
            int pageSlots = CalculateAmount.getPageContentSlots(config.getInt("pages." + lastShopId + ".gui-rows", 6), this.plugin.navBar.isEnabled(this.section));
            List stringList = ConfigManager.getSection(this.section).getStringList("item-layout");
            if (!stringList.isEmpty()) {
               ArrayList<Boolean> slotFilled = new ArrayList<>();

               for (int index = 0; index < pageSlots / 9; index++) {
                  String[] rowSymbols = ((String)stringList.get(index)).split(" ");
                  if (rowSymbols.length != 9) {
                     SendMessage.errorMessage(
                        "Invalid item layout for " + this.section + " page '" + size + "': Row " + (index + 1) + " contains less or more symbols, expected 9"
                     );
                     return this.getNextAvailablePositionFromShop(config, lastShopId, pageSlots);
                  }

                  if (Arrays.stream(rowSymbols).anyMatch(symbol -> !symbol.equals("0") && !symbol.equals("1"))) {
                     SendMessage.errorMessage(
                        "Invalid item layout for "
                           + this.section
                           + " page '"
                           + size
                           + "': Items from row "
                           + (index + 1)
                           + " does not match expected values, expected 0 or 1"
                     );
                     return this.getNextAvailablePositionFromShop(config, lastShopId, pageSlots);
                  }

                  Arrays.stream(rowSymbols).forEach(symbol -> slotFilled.add(symbol.equals("1")));
               }

               return this.getNextAvailablePositionFromShop(config, lastShopId, (int)slotFilled.stream().filter(Boolean::booleanValue).count());
            } else {
               return this.getNextAvailablePositionFromShop(config, lastShopId, pageSlots);
            }
         }
      }
   }

   private String getNextAvailablePositionFromShop(Config config, String shopId, int pageSlots) {
      ConfigurationSection section = config.getConfigurationSection("pages." + shopId + ".items");
      if (section == null) {
         // addItemToShopsConfig prepends "pages." to this result.
         return shopId + ".items.1";
      } else if (section.getKeys(false).size() >= pageSlots) {
         return "page" + Methods.getNextPageNumber(config.getConfigurationSection("pages")) + ".items.1";
      } else {
         Set keys = section.getKeys(false);
         int size = keys.size() + 1;

         while (keys.contains(String.valueOf(size))) {
            size++;
         }

         return shopId + ".items." + size;
      }
   }
}
