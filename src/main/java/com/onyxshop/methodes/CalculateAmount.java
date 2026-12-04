package com.onyxshop.methodes;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.objects.User;
import com.onyxshop.util.ItemLayout;
import com.onyxshop.util.PermissionsCache;
import org.apache.commons.lang.StringUtils;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

/**
 * Shared pricing and inventory-size helpers: applies the player's best permission-bound
 * discount/multiplier, and converts configured layout strings into slot indices.
 * All methods are stateless apart from the static plugin reference; only the {@link #plugin}
 * field needs to be set before pricing helpers run.
 */
public class CalculateAmount {
   private static OnyxShop plugin;
   private static final DecimalFormat f = new DecimalFormat("0.00");

   public CalculateAmount(OnyxShop plugin) {
      CalculateAmount.plugin = plugin;
   }

   /**
    * Places every configured shop item of a page into the layout, honouring explicit slots,
    * then builds the page content.
    *
    * @param shopSection section whose item definitions are read
    * @param pageId page key used to build the {@code pages.<id>.items} path
    * @param requestedSize inventory size requested by the caller, or {@code null} for automatic sizing
    * @param maxSize upper bound applied to the automatic sizing
    */
   public List<String> loadItemsInOrder(ItemLayout itemLayout, String shopSection, String pageId, Integer requestedSize, int maxSize) {
      LinkedList<String> unslottedItems = new LinkedList<>();
      String itemsPath = "pages." + pageId + ".items";

      for (String shopId : ConfigManager.getShop(shopSection).getConfigurationSection(itemsPath).getKeys(false)) {
         if (!ConfigManager.getShop(shopSection).getBoolean(itemsPath + "." + shopId + ".hidden")) {
            try {
               String slotSpec = ConfigManager.getShop(shopSection).getString(itemsPath + "." + shopId + ".slot");
               ArrayList<Integer> slots = this.getSlots(slotSpec);
               if (slots != null && slots.stream().allMatch(slot -> slot >= 0)) {
                  for (int slot : slots) {
                     while (itemLayout.containsKey(slot)) {
                        slot++;
                     }

                     itemLayout.set(slot, pageId + ".items." + shopId);
                  }
               } else {
                  unslottedItems.add(pageId + ".items." + shopId);
               }
            } catch (NumberFormatException exception) {
               SendMessage.warnMessage(
                  "Invalid slot index for format '"
                     + ConfigManager.getShop(shopSection).getString(itemsPath + "." + shopId + ".slot")
                     + "' for item '"
                     + shopSection
                     + "."
                     + shopId
                     + "'"
               );
            }
         }
      }

      for (String unslottedItem : unslottedItems) {
         itemLayout.add(unslottedItem);
      }

      return itemLayout.build(requestedSize, maxSize);
   }

   /**
    * Parses a configured slot expression into zero-based slot indices. Accepts a single index,
    * comma-separated indices, and {@code from-to} ranges (inclusive, one-based in config).
    *
    * @return parsed slots, or {@code null} when the expression is absent
    * @throws NumberFormatException when the expression yields no usable slot
    */
   public ArrayList<Integer> getSlots(String slotSpec) {
      if (slotSpec == null) {
         return null;
      } else {
         try {
            return new ArrayList<>(Collections.singletonList(Integer.parseInt(slotSpec) - 1));
         } catch (NumberFormatException exception) {
            ArrayList<Integer> slots = new ArrayList<>();
            slotSpec = StringUtils.deleteWhitespace(slotSpec);

            for (String part : slotSpec.split(",")) {
               String[] bounds = part.split("-");
               if (bounds.length == 2) {
                  for (int index = Integer.parseInt(bounds[0]) - 1; index < Integer.parseInt(bounds[1]); index++) {
                     slots.add(index);
                  }
               } else if (bounds.length == 1) {
                  slots.add(Integer.parseInt(bounds[0]) - 1);
               }
            }

            if (!slots.isEmpty()) {
               return slots;
            } else {
               throw new NumberFormatException();
            }
         }
      }
   }

   /**
    * Applies the highest discount percentage the player is permitted to use. Discounts are
    * percentages of the price (100 means free); the returned price is clamped at zero, while a
    * negative configured discount increases the price, so nothing clamps {@code -1} to "free".
    */
   public static double calculateDiscount(Player player, String playerName, double price) {
      double bestDiscount = 0.0;

      for (String key : plugin.getDiscounts(playerName).keySet()) {
         if (PermissionsCache.hasPermission(player, "OnyxShop.discounts." + key)) {
            double discount = plugin.getDiscounts(playerName).get(key);
            if (bestDiscount == 0.0 || bestDiscount < discount) {
               bestDiscount = discount;
            }
         }
      }

      return Math.max(0.0, price - price / 100.0 * bestDiscount);
   }

   /**
    * Applies the highest sell multiplier percentage the player is permitted to use.
    */
   public static double calculateMultiplier(Player player, String playerName, double price) {
      double bestMultiplier = 0.0;

      for (String key : plugin.getMultipliers(playerName).keySet()) {
         if (PermissionsCache.hasPermission(player, "OnyxShop.sell-multipliers." + key)) {
            double multiplier = plugin.getMultipliers(playerName).get(key);
            if (bestMultiplier == 0.0 || bestMultiplier < multiplier) {
               bestMultiplier = multiplier;
            }
         }
      }

      return Math.max(0.0, price + price / 100.0 * bestMultiplier);
   }

   /**
    * Resolves the main-menu slot of every top-level, non-hidden shop section. Sections without a
    * usable explicit slot are appended to the first free slot and a warning is logged; the returned
    * map keys are zero-based slot indices.
    */
   public Map<Integer, String> getMainMenuItemSlots() {
      int availableSlots = plugin.mainMenuSize;
      if (plugin.navBar.isEnableMainNav()) {
         availableSlots -= 9;
      }

      ArrayList<Integer> usedSlots = new ArrayList<>();
      ArrayList<String> fallbackSections = new ArrayList<>();
      HashMap<Integer, String> slotToSection = new HashMap<>();

      for (String sectionId : plugin.getShopSections()) {
         if (!ConfigManager.getSection(sectionId).getBoolean("hidden") && !ConfigManager.getSection(sectionId).getBoolean("sub-section")) {
            String slotSpec = ConfigManager.getSection(sectionId).getString("slot");
            if (slotSpec == null) {
               fallbackSections.add(sectionId);
            } else {
               ArrayList<Integer> slots;
               try {
                  slots = this.getSlots(slotSpec);
               } catch (NumberFormatException exception) {
                  fallbackSections.add(sectionId);
                  continue;
               }

               ArrayList<Integer> placedSlots = new ArrayList<>();

               for (Integer slot : slots) {
                  if (slot >= 0 && slot < availableSlots) {
                     if (usedSlots.contains(slot)) {
                        if (slots.size() != 1 && !placedSlots.isEmpty()) {
                           SendMessage.errorMessage(
                              "Slot '%slot%' for shop %section% is already used, skipping slot..."
                                 .replace("%section%", sectionId)
                                 .replace("%slot%", String.valueOf(slot))
                           );
                        } else {
                           fallbackSections.add(sectionId);
                        }
                     } else {
                        usedSlots.add(slot);
                        slotToSection.put(slot, sectionId);
                        placedSlots.add(slot);
                     }
                  } else if (slots.size() != 1 && !placedSlots.isEmpty()) {
                     SendMessage.errorMessage(
                        "Slot '%slot%' for shop %section% out of bounds for 0-%maxInvSize%, skipping slot..."
                           .replace("%section%", sectionId)
                           .replace("%slot%", String.valueOf(slot))
                           .replace("%maxInvSize%", String.valueOf(availableSlots))
                     );
                  } else {
                     SendMessage.errorMessage(
                        Lang.CANNOT_DISPLAY_SHOPSECTION.get().replace("%shopsection%", sectionId).replace("%maxInvSize%", String.valueOf(availableSlots))
                     );
                     fallbackSections.add(sectionId);
                  }
               }
            }
         }
      }

      for (String sectionId : fallbackSections) {
         int freeSlot = 0;

         while (usedSlots.contains(freeSlot)) {
            freeSlot++;
         }

         if (freeSlot >= availableSlots) {
            SendMessage.errorMessage(Lang.CANNOT_DISPLAY_SHOPSECTION.get().replace("%shopsection%", sectionId).replace("%maxInvSize%", String.valueOf(availableSlots)));
         } else {
            slotToSection.put(freeSlot, sectionId);
            usedSlots.add(freeSlot);
            SendMessage.errorMessage(
               "The place of shop "
                  + sectionId
                  + " in the main shop-inventory has automatically been changed to '"
                  + freeSlot
                  + "' because it was already used or could not be found."
            );
         }
      }

      return slotToSection;
   }

   /**
    * Returns a usable screen size. A navbar occupies a full row, so a one-row screen would
    * have every content slot overwritten by the navbar and show no goods at all.
    */
   public static int getScreenSlots(int rows, boolean navbarEnabled) {
      return ensureNavbarContent(Math.max(1, Math.min(6, rows)) * 9, navbarEnabled);
   }

   public static int ensureNavbarContent(int slots, boolean navbarEnabled) {
      return navbarEnabled ? Math.max(18, slots) : slots;
   }

   public static int getPageContentSlots(int rows, boolean navbarEnabled) {
      return getScreenSlots(rows, navbarEnabled) - (navbarEnabled ? 9 : 0);
   }

   /**
    * Maps a configured row count onto the nearest supported GUI size (1-6 rows), expressed in
    * slots. Values outside the supported range are snapped to the closest row count.
    */
   public static int getInvSlots(int rows) {
      int[] supportedRows = new int[]{1, 2, 3, 4, 5, 6};
      if (rows != 1 && rows != 2 && rows != 3 && rows != 4 && rows != 5 && rows != 6) {
         int closestIndex = 0;
         int closestDistance = Math.abs(supportedRows[0] - rows);

         for (int index = 1; index < supportedRows.length; index++) {
            int distance = Math.abs(supportedRows[index] - rows);
            if (distance < closestDistance) {
               closestIndex = index;
               closestDistance = distance;
            }
         }

         rows = supportedRows[closestIndex];
      }

      return rows * 9;
   }

   public static int getMainInvSlots(User user) {
      return plugin.resizeGUI && user.isBedrock() ? 54 : plugin.mainMenuSize;
   }

   public static int getInvSlots(User user, int rows) {
      return plugin.resizeGUI && user.isBedrock() ? 54 : getSlots(rows);
   }

   public static int getInvSlotsDef(User user, int rows) {
      return plugin.resizeGUI && user.isBedrock() ? 54 : rows;
   }

   /**
    * Wraps a coloured chat string at roughly 46 visible characters per line, keeping the
    * active colour codes alive across line breaks. Explicit newlines are preserved as breaks.
    *
    * @return one entry per output line
    */
   public static List<String> splitLongString(String message) {
      ArrayList lines = new ArrayList();
      String[] rawWords = message.split(" ");
      String[] plainWords = ChatColor.stripColor(message).split(" ");
      int lineWidth = 0;
      StringBuilder currentLine = new StringBuilder();

      for (int wordIndex = 0; wordIndex < plainWords.length; wordIndex++) {
         String plainWord = plainWords[wordIndex];
         lineWidth += plainWord.length() + 1;
         if (lineWidth < 46 && !plainWord.contains("\n")) {
            if (currentLine.length() != 0) {
               currentLine.append(" ");
            }

            currentLine.append(rawWords[wordIndex]);
         } else {
            String completedLine = currentLine.toString();
            lines.add(completedLine);
            lineWidth = plainWord.length();
            currentLine = new StringBuilder();
            if (!plainWord.contains("\n")) {
               currentLine.append(ChatColor.getLastColors(completedLine)).append(rawWords[wordIndex]);
            }
         }
      }

      lines.add(currentLine.toString());
      return lines;
   }

   /**
    * Converts a configured slot count into a valid chest-inventory size (a multiple of nine).
    */
   public static int getSlots(int slotCount) {
      byte chestSize = 54;
      if (slotCount <= 9 && slotCount > 0) {
         chestSize = 18;
      } else if (slotCount <= 18 && slotCount > 9) {
         chestSize = 27;
      } else if (slotCount <= 27 && slotCount > 18) {
         chestSize = 36;
      } else if (slotCount <= 36 && slotCount > 27) {
         chestSize = 45;
      }

      return chestSize;
   }
}
