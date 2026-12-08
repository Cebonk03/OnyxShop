package com.onyxshop.files;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import com.onyxshop.OnyxShop;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.JsonUtil;
import org.json.simple.JSONObject;

/**
 * Persistent cache of the dynamic-pricing baseline: the highest price and stock limits seen per
 * item. Backed by {@code cache/dp_cache.json}; mutations only touch the in-memory JSON and need
 * an explicit {@link #write()} to reach disk. Accessed on the server thread.
 */
public class DynamicPricingCache {
   private final OnyxShop plugin;
   private final File file;
   private JSONObject settins;

   public DynamicPricingCache(OnyxShop plugin) {
      this.file = new File(plugin.getDataFolder() + File.separator + "cache" + File.separator + "dp_cache.json");
      this.plugin = plugin;

      try {
         if (!this.file.getParentFile().exists()) {
            this.file.getParentFile().mkdirs();
         }

         if (!this.file.exists()) {
            this.file.createNewFile();
         }

         if (this.file.length() == 0L) {
            FileOutputStream fileOutputStream = new FileOutputStream(this.file);
            fileOutputStream.write("{}".getBytes());
            fileOutputStream.close();
         }
      } catch (IOException exception) {
         SendMessage.warnMessage("Failed to create 'dp_cache.json' cache file");
         exception.printStackTrace();
      }

      this.loadSettings();
   }

   private void loadSettings() {
      try {
         FileReader fileReader = new FileReader(this.file);

         try {
            this.settins = JsonUtil.parseJson(fileReader);
         } catch (Throwable exception) {
            try {
               fileReader.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }

            throw exception;
         }

         fileReader.close();
      } catch (Exception exception) {
         SendMessage.warnMessage("Failed to load DynamicPricing cache from 'dp_cache.json'");
         exception.printStackTrace();
      }
   }

   /** Highest price recorded for the item, or {@code null} when it has no cache entry. */
   public Integer getCachedMaxPrice(String itemId) {
      try {
         Object cachedPrices = this.settins.get("cachedMaxPrices");
         if (cachedPrices == null) {
            return null;
         } else {
            JSONObject jsonObject = (JSONObject)cachedPrices;
            Object cachedPrice = jsonObject.get(itemId);
            return cachedPrice == null ? null : ((Long)cachedPrice).intValue();
         }
      } catch (Exception exception) {
         return null;
      }
   }

   /**
    * Highest stock limit recorded for an item; a {@code null} item id selects the global limit.
    * Falls back to the configured default when the cache is unreadable.
    */
   public Integer getCachedMaxStock(String itemId) {
      try {
         if (itemId == null) {
            Object cachedStockLimits = this.settins.get("cachedGlobalMaxStock");
            return cachedStockLimits == null ? null : ((Long)cachedStockLimits).intValue();
         } else {
            Object cachedStockLimits = this.settins.get("cachedSectionsMaxStock");
            if (cachedStockLimits == null) {
               return null;
            } else {
               JSONObject jsonObject = (JSONObject)cachedStockLimits;
               Object sectionMaxStock = jsonObject.get(itemId);
               return sectionMaxStock == null ? null : ((Long)sectionMaxStock).intValue();
            }
         }
      } catch (Exception exception) {
         return ConfigManager.getModules().getInt("dynamic-pricing.max-stock", 250);
      }
   }

   /** Records a new highest price for the item in memory. */
   public void saveCachedMaxPrice(String itemId, int amount) {
      Object cachedPrices = this.settins.get("cachedMaxPrices");
      if (cachedPrices == null) {
         cachedPrices = new JSONObject();
      }

      JSONObject jsonObject = (JSONObject)cachedPrices;
      jsonObject.put(itemId, (long)amount);
      this.settins.put("cachedMaxPrices", jsonObject);
   }

   /** Records a new highest stock limit; a {@code null} item id updates the global limit. */
   public void saveCachedMaxStock(String itemId, int maxStock) {
      if (itemId == null) {
         this.settins.put("cachedGlobalMaxStock", (long)maxStock);
      } else {
         Object sectionLimits = this.settins.get("cachedSectionsMaxStock");
         if (sectionLimits == null) {
            sectionLimits = new JSONObject();
         }

         JSONObject jsonObject = (JSONObject)sectionLimits;
         jsonObject.put(itemId, (long)maxStock);
         this.settins.put("cachedSectionsMaxStock", jsonObject);
      }
   }

   /** Drops the cached price baseline for the item. */
   public void removeCachedMaxPrice(String itemId) {
      Object cachedPrices = this.settins.get("cachedMaxPrices");
      if (cachedPrices == null) {
         cachedPrices = new JSONObject();
      }

      JSONObject jsonObject = (JSONObject)cachedPrices;
      if (jsonObject.containsKey(itemId)) {
         jsonObject.remove(itemId);
      }

      this.settins.put("cachedMaxPrices", jsonObject);
   }

   /** Drops the cached stock-limit baseline for the item. */
   public void removeCachedMaxStock(String itemId) {
      Object sectionLimits = this.settins.get("cachedSectionsMaxStock");
      if (sectionLimits == null) {
         sectionLimits = new JSONObject();
      }

      JSONObject jsonObject = (JSONObject)sectionLimits;
      if (jsonObject.containsKey(itemId)) {
         jsonObject.remove(itemId);
      }

      this.settins.put("cachedSectionsMaxStock", jsonObject);
   }

   /** Flushes the in-memory JSON to {@code dp_cache.json}. */
   public void write() {
      try {
         FileWriter fileWriter = new FileWriter(this.file);

         try {
            fileWriter.write(this.settins.toJSONString());
            fileWriter.flush();
         } catch (Throwable exception) {
            try {
               fileWriter.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }

            throw exception;
         }

         fileWriter.close();
      } catch (IOException exception) {
         SendMessage.warnMessage("Failed to save DynamicPricing cache to 'dp_cache.json'");
         exception.printStackTrace();
      }
   }
}
