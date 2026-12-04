package com.onyxshop.util;

import java.util.stream.Collectors;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.serializer.MessageSerializer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Converts item display names/lore between the plugin's configured serializer
 * ({@link SerializerType}) and Adventure JSON components. Used when a shop item
 * must be re-serialized for the running server version.
 *
 * <p>Stateless; item-meta mutation happens in place on the passed stack and is
 * only performed when {@code shopItem.needsUpdate()} is true.</p>
 */
public class StringSerializer {
   private static final MessageSerializer serializer = new MessageSerializer();
   private static final String[] formats = new String[]{"k", "l", "n", "m", "o"};

   public StringSerializer() {
   }

   /**
    * Rewrites the stack's display name and lore into the serializer's component
    * form when an update is needed. Returns the same stack.
    */
   public static ItemStack updateItem(ShopItem shopItem, ItemStack itemStack) {
      if (shopItem.needsUpdate() && itemStack.hasItemMeta()) {
         if (shopItem.getSerializer().isBukkit()) {
            ItemMeta itemMeta = itemStack.getItemMeta();
            if (itemMeta.hasDisplayName()) {
               itemMeta.setDisplayName(fromBukkitSerializer(shopItem, "§f" + itemMeta.getDisplayName()));
            }

            if (itemMeta.hasLore()) {
               itemMeta.setLore(itemMeta.getLore().stream().map(element -> fromBukkitSerializer(shopItem, element)).collect(Collectors.toList()));
            }

            itemStack.setItemMeta(itemMeta);
         } else {
            try {
               ItemMeta itemMeta = itemStack.getItemMeta();
               if (itemMeta.hasDisplayName()) {
                  ReflectUtil.setMetaValue("displayName", itemMeta, serializeString(shopItem, itemMeta.getDisplayName()));
               }

               if (itemMeta.hasLore()) {
                  ReflectUtil.setMetaValue("lore", itemMeta, itemMeta.getLore().stream().map(element -> serializeString(shopItem, element)).collect(Collectors.toList()));
               }

               itemStack.setItemMeta(itemMeta);
            } catch (Exception exception) {
               SendMessage.warnMessage("Failed to update item with reason: " + exception.getMessage());
               exception.printStackTrace();
               return itemStack;
            }
         }

         return itemStack;
      } else {
         return itemStack;
      }
   }

   public static String fromBukkitSerializer(ShopItem shopItem, String rawText) {
      if (rawText.isEmpty()) {
         return rawText;
      } else {
         switch (shopItem.getSerializer()) {
            case BUKKIT:
               return rawText;
            case BUKKIT_V2:
               if (rawText.startsWith("§f")) {
                  return removeRedundant(rawText, "§f");
               }

               return "§f" + rawText;
            default:
               return rawText;
         }
      }
   }

   private static String removeRedundant(String rawText, String formatCode) {
      for (String styleCode : formats) {
         rawText = rawText.replaceAll("(?<!^)" + formatCode + "§" + styleCode, "§" + styleCode);
      }

      return rawText;
   }

   /**
    * Serializes one legacy/plain string according to the shop item's configured
    * serializer.
    *
    * @return JSON component text, or null when the serializer is unsupported or
    *     the conversion fails
    */
   public static String serializeString(ShopItem shopItem, String rawText) {
      switch (shopItem.getSerializer()) {
         case BUKKIT:
            return serializeBukkitMSGToJson(rawText);
         case BUKKIT_V2:
            return serializeBukkitMSGToJson("§f" + rawText);
         case CUSTOM_V1:
            return serializer.serializeToJson(rawText);
         case CUSTOM_V2:
            return serializer.serializeToJson("§f" + rawText);
         default:
            return null;
      }
   }

   private static String serializeBukkitMSGToJson(String message) {
      try {
         return (String)ReflectUtil.invokeStaticLegacyVersionMethod("fromStringToJSON", ".util.CraftChatMessage", true, message);
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to update item with reason: " + exception.getMessage());
         exception.printStackTrace();
         return null;
      }
   }
}
