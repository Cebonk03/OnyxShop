package com.onyxshop.util;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.exceptions.ItemLoadException;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

public class NBTUtils {
   public NBTUtils() {
   }

   public static String getNBT(ItemStack itemStack, ConfigurationSection section, ConfigManager.CFile cFile, String itemId) throws ItemLoadException {
      return getNBT(itemStack, section, cFile, itemId, false);
   }

   public static String getNBT(ItemStack itemStack, ConfigurationSection section, ConfigManager.CFile cFile, String itemId, boolean flag) throws ItemLoadException {
      if (section.contains("components") && ServerInfo.supportsComponents()) {
         return section.getString("components");
      } else if (section.contains("NBTData")) {
         if (ServerInfo.supportsComponents()) {
            if (flag) {
               SendMessage.logDebugMessage(
                  "Found NBTData option at %path% in ".replace("%path%", itemId) + cFile.getName() + ", automatically converting to components format..."
               );
               return convert(itemStack, section, cFile, section.getString("NBTData"));
            } else {
               throw new ItemLoadException("Server version does not support the NBTData item option, should be components option");
            }
         } else {
            return section.getString("NBTData");
         }
      } else {
         return null;
      }
   }

   public static String getNBT(ItemStack itemStack, Map<String, String> itemIds, String text, int value, boolean flag) throws ItemLoadException {
      if (itemIds.containsKey("components") && ServerInfo.supportsComponents()) {
         return (String)itemIds.get("components");
      } else if (itemIds.containsKey("NBTData")) {
         if (ServerInfo.supportsComponents()) {
            if (flag) {
               ConfigManager.CFile cFile = getFileFromPath(text);
               SendMessage.logDebugMessage(
                  "Found NBTData option at %path% in ".replace("%path%", text) + cFile.getName() + ", automatically converting to components format..."
               );
               return convert(itemStack, itemIds, cFile, text, value, (String)itemIds.get("NBTData"));
            } else {
               throw new ItemLoadException("Server version does not support the NBTData item option, should be components option");
            }
         } else {
            return (String)itemIds.get("NBTData");
         }
      } else {
         return null;
      }
   }

   private static String convert(ItemStack itemStack, ConfigurationSection section, ConfigManager.CFile cFile, String itemId) throws ItemLoadException {
      try {
         String shopId = OnyxShop.getInstance().versionHandler.getClass().getName();
         String text = (String)ReflectUtil.invokeLegacyVersionMethod("convert", shopId + "$NBTSerializer", itemStack, itemId);
         section.set("components", text);
         if (cFile.type != ConfigManager.CFile.Type.SHOP) {
            cFile.save();
         } else {
            SaveTask.addSaveTask(cFile);
         }

         return text;
      } catch (Exception exception) {
         exception.printStackTrace();
         throw new ItemLoadException("Failed to convert NBT to components data for " + section.getCurrentPath() + " at " + cFile.getName() + ".yml");
      }
   }

   private static String convert(ItemStack itemStack, Map<String, String> itemIds, ConfigManager.CFile cFile, String text, int value, String text2) throws ItemLoadException {
      try {
         String shopId = OnyxShop.getInstance().versionHandler.getClass().getName();
         String text3 = (String)ReflectUtil.invokeLegacyVersionMethod("convert", shopId + "$NBTSerializer", itemStack, text2);
         itemIds.put("components", text3);
         saveData(
            cFile,
            text.contains(".") ? text.split("\\.", 2)[1] : text,
            value,
            "ITEM:" + itemIds.entrySet().stream().map(entry -> (String)entry.getKey() + ":" + (String)entry.getValue()).collect(Collectors.joining(" "))
         );
         if (cFile.type != ConfigManager.CFile.Type.SHOP) {
            cFile.save();
         } else {
            SaveTask.addSaveTask(cFile);
         }

         return text3;
      } catch (Exception exception) {
         exception.printStackTrace();
         throw new ItemLoadException(
            "Failed to convert NBT to components data for " + text + " at " + (text.contains(".") ? text.split("\\.") : "config") + ".yml"
         );
      }
   }

   private static void saveData(ConfigManager.CFile cFile, String text, int value, String text2) {
      switch (cFile.type) {
         case CONFIG:
            cFile.get().set("economy-provider", text2);
         case SECTION:
            cFile.get().set(text, text2);
            break;
         case SHOP:
            if (text.endsWith("economy")) {
               cFile.get().set(text, text2);
            } else if (text.endsWith("prices")) {
               ConfigUtil.createBackup(cFile.getName(), true);
               List stringList = cFile.get().getStringList(text);
               String text3 = (String)stringList.get(value);
               stringList.set(value, text2 + "::" + text3.split("::")[1]);
               cFile.get().set(text, stringList);
            }
      }
   }

   private static ConfigManager.CFile getFileFromPath(String path) throws ItemLoadException {
      String text = path.contains(".") ? path.split("\\.", 2)[1] : path;
      switch (text) {
         case "economy-provider":
            return new ConfigManager.CFile(ConfigManager.CFile.Type.CONFIG, "config");
         case "economy":
            String text2 = path.split("\\.")[0];
            if (ConfigManager.getSection(text2) != null) {
               return new ConfigManager.CFile(ConfigManager.CFile.Type.SECTION, text2);
            }
            break;
         default:
            if (path.endsWith("economy") || path.endsWith("prices")) {
               String text3 = path.split("\\.")[0];
               if (ConfigManager.getShop(text3) != null) {
                  return new ConfigManager.CFile(ConfigManager.CFile.Type.SHOP, text3);
               }
            }
      }

      throw new ItemLoadException("Cannot find config file for path " + path);
   }

}
