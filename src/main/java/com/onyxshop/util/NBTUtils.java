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

/**
 * Bridges legacy {@code NBTData} item options to modern {@code components}
 * strings. Reads the value the running server can understand and, when the
 * caller allows it, converts and persists the old form through the active
 * version module.
 *
 * <p>Colorless helpers only: state lives in the config files, and any write is
 * performed through {@link ConfigManager} or {@link SaveTask}. The conversion
 * entry point is resolved by reflection in {@link ReflectUtil}.</p>
 */
public class NBTUtils {
   public NBTUtils() {
   }

   public static String getNBT(ItemStack itemStack, ConfigurationSection section, ConfigManager.CFile cFile, String itemId) throws ItemLoadException {
      return getNBT(itemStack, section, cFile, itemId, false);
   }

   /**
    * Returns the item's component/NBT string from a config section.
    *
    * @param convertLegacy when true a legacy {@code NBTData} value is converted
    *     to the components format and written back; when false such a value is
    *     rejected on component-capable servers
    * @return the raw option value, or null when the section declares neither
    * @throws ItemLoadException when a legacy value cannot be used or converted
    */
   public static String getNBT(ItemStack itemStack, ConfigurationSection section, ConfigManager.CFile cFile, String itemId, boolean convertLegacy) throws ItemLoadException {
      if (section.contains("components") && ServerInfo.supportsComponents()) {
         return section.getString("components");
      } else if (section.contains("NBTData")) {
         if (ServerInfo.supportsComponents()) {
            if (convertLegacy) {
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

   /**
    * Same as {@link #getNBT(ItemStack, ConfigurationSection, ConfigManager.CFile, String, boolean)}
    * but for item data stored in a path-to-value map; the {@code index} locates
    * the price entry when the change is persisted.
    */
   public static String getNBT(ItemStack itemStack, Map<String, String> itemIds, String path, int index, boolean convertLegacy) throws ItemLoadException {
      if (itemIds.containsKey("components") && ServerInfo.supportsComponents()) {
         return (String)itemIds.get("components");
      } else if (itemIds.containsKey("NBTData")) {
         if (ServerInfo.supportsComponents()) {
            if (convertLegacy) {
               ConfigManager.CFile cFile = getFileFromPath(path);
               SendMessage.logDebugMessage(
                  "Found NBTData option at %path% in ".replace("%path%", path) + cFile.getName() + ", automatically converting to components format..."
               );
               return convert(itemStack, itemIds, cFile, path, index, (String)itemIds.get("NBTData"));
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
         String versionHandlerClass = OnyxShop.getInstance().versionHandler.getClass().getName();
         String components = (String)ReflectUtil.invokeLegacyVersionMethod("convert", versionHandlerClass + "$NBTSerializer", itemStack, itemId);
         section.set("components", components);
         if (cFile.type != ConfigManager.CFile.Type.SHOP) {
            cFile.save();
         } else {
            SaveTask.addSaveTask(cFile);
         }

         return components;
      } catch (Exception exception) {
         exception.printStackTrace();
         throw new ItemLoadException("Failed to convert NBT to components data for " + section.getCurrentPath() + " at " + cFile.getName() + ".yml");
      }
   }

   private static String convert(ItemStack itemStack, Map<String, String> itemIds, ConfigManager.CFile cFile, String path, int index, String legacyData) throws ItemLoadException {
      try {
         String versionHandlerClass = OnyxShop.getInstance().versionHandler.getClass().getName();
         String componentsData = (String)ReflectUtil.invokeLegacyVersionMethod("convert", versionHandlerClass + "$NBTSerializer", itemStack, legacyData);
         itemIds.put("components", componentsData);
         saveData(
            cFile,
            path.contains(".") ? path.split("\\.", 2)[1] : path,
            index,
            "ITEM:" + itemIds.entrySet().stream().map(itemEntry -> (String)itemEntry.getKey() + ":" + (String)itemEntry.getValue()).collect(Collectors.joining(" "))
         );
         if (cFile.type != ConfigManager.CFile.Type.SHOP) {
            cFile.save();
         } else {
            SaveTask.addSaveTask(cFile);
         }

         return componentsData;
      } catch (Exception exception) {
         exception.printStackTrace();
         throw new ItemLoadException(
            "Failed to convert NBT to components data for " + path + " at " + (path.contains(".") ? path.split("\\.") : "config") + ".yml"
         );
      }
   }

   private static void saveData(ConfigManager.CFile cFile, String path, int index, String serializedData) {
      switch (cFile.type) {
         case CONFIG:
            cFile.get().set("economy-provider", serializedData);
         case SECTION:
            cFile.get().set(path, serializedData);
            break;
         case SHOP:
            if (path.endsWith("economy")) {
               cFile.get().set(path, serializedData);
            } else if (path.endsWith("prices")) {
               ConfigUtil.createBackup(cFile.getName(), true);
               List stringList = cFile.get().getStringList(path);
               String currentEntry = (String)stringList.get(index);
               stringList.set(index, serializedData + "::" + currentEntry.split("::")[1]);
               cFile.get().set(path, stringList);
            }
      }
   }

   private static ConfigManager.CFile getFileFromPath(String path) throws ItemLoadException {
      String sectionName = path.contains(".") ? path.split("\\.", 2)[1] : path;
      switch (sectionName) {
         case "economy-provider":
            return new ConfigManager.CFile(ConfigManager.CFile.Type.CONFIG, "config");
         case "economy":
            String sectionPrefix = path.split("\\.")[0];
            if (ConfigManager.getSection(sectionPrefix) != null) {
               return new ConfigManager.CFile(ConfigManager.CFile.Type.SECTION, sectionPrefix);
            }
            break;
         default:
            if (path.endsWith("economy") || path.endsWith("prices")) {
               String shopName = path.split("\\.")[0];
               if (ConfigManager.getShop(shopName) != null) {
                  return new ConfigManager.CFile(ConfigManager.CFile.Type.SHOP, shopName);
               }
            }
      }

      throw new ItemLoadException("Cannot find config file for path " + path);
   }

}
