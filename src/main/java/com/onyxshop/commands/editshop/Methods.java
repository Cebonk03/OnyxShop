package com.onyxshop.commands.editshop;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.ItemEditorInput;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.XMaterial;
import org.bukkit.ChatColor;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

/**
 * Shared argument parsers and tab-completion helpers for {@code /editshop} sub-commands.
 * Each method either returns the validated value or sends the matching error/usage message
 * to the sender and returns {@code null}, so callers can chain checks with plain null tests.
 *
 * <p>Argument objects are typed as {@link Object} because they may be a player or a
 * console/command-block sender; the helpers only pass them back to message utilities.</p>
 */
public class Methods {
   private final OnyxShop plugin;

   public Methods(OnyxShop plugin) {
      this.plugin = plugin;
   }

   public static int getNextPageNumber(@Nullable ConfigurationSection pages) {
      int page = 1;
      while (pages != null && pages.contains("page" + page)) {
         page++;
      }

      return page;
   }

   public String getSection(Object sender, String sectionId) {
      if (this.plugin.getShopSections().contains(sectionId)) {
         return sectionId;
      } else {
         SendMessage.sendMessage(sender, Lang.NO_SHOP_FOUND.get());
         return null;
      }
   }

   public String getMaterial(Object sender, String materialName) {
      Optional optional = XMaterial.matchXMaterial((String)materialName);
      if (optional.isPresent()) {
         if (((XMaterial)optional.get()).parseItem() != null) {
            return (String)materialName;
         }

         SendMessage.warnMessage(sender, Lang.MATERIAL_NOT_SUPPORTED.get());
      } else {
         SendMessage.warnMessage(sender, Lang.ITEM_MATERIAL_NULL.get().replace("%material%", ChatColor.DARK_RED + materialName));
      }

      return null;
   }

   public Double getPrice(Object sender, Object priceInput) {
      Double amount = ItemEditorInput.parsePrice(priceInput == null ? null : priceInput.toString());
      if (amount == null) {
         SendMessage.sendMessage(sender, Lang.NO_VALID_AMOUNT.get());
      }

      return amount;
   }

   public String getShopItemLoc(Object sender, String shopId, String itemId) {
      if (this.plugin.getSection(shopId).getItemLocs().contains(itemId)) {
         if (this.plugin.getSection(shopId).isActionItem(shopId, itemId)) {
            SendMessage.sendMessage(sender, Lang.CANNOT_DO_THAT_ACTION_ITEM.get());
            return null;
         } else {
            return itemId;
         }
      } else {
         SendMessage.sendMessage(sender, Lang.SECTION_DOES_NOT_CONTAIN_ITEM.get().replace("%shopsection%", shopId).replace("%itemLoc%", itemId));
         return null;
      }
   }

   public String getItemLoc(Object sender, String shopId, String itemLoc) {
      if (this.plugin.getSection(shopId).getItemLocs().contains(itemLoc)) {
         return itemLoc;
      } else {
         SendMessage.sendMessage(sender, Lang.SECTION_DOES_NOT_CONTAIN_ITEM.get().replace("%shopsection%", shopId).replace("%itemLoc%", itemLoc));
         return null;
      }
   }

   public final List<String> getExampleRGBColors() {
      return Arrays.asList("0x0000FF", "0x008000", "0xFF0000", "0xFFFF00");
   }

   public final List<String> getExampleItemNames() {
      return Arrays.asList("&aGreen carpet", "&bDiamond", "&c&lRedstone dust", "&0Bedrock", "#979797Gunpowder", "&aRed flower");
   }

   public Integer getMainMenuSlot(Object sender, String slotText) {
      try {
         int slot = Integer.parseInt(slotText);
         if (this.plugin.getMainMenuItemSlots().containsKey(slot)) {
            SendMessage.sendMessage(
               sender, Lang.SLOT_ALREADY_IN_USE.get().replace("%available-slots%", Arrays.toString(this.getAvailableMainMenuSlots().toArray()))
            );
            return null;
         } else {
            return slot;
         }
      } catch (NumberFormatException exception) {
         SendMessage.sendMessage(sender, Lang.SLOT_NEEDS_TO_BE_NUMBER.get());
         return null;
      }
   }

   public List<String> getAvailableMainMenuSlots() {
      ArrayList availableSlots = new ArrayList();

      for (int index = 1; index < 46; index++) {
         availableSlots.add(String.valueOf(index));
      }

      this.plugin.getMainMenuItemSlots().keySet().forEach(entry -> availableSlots.remove(String.valueOf(entry)));
      return availableSlots;
   }
}
