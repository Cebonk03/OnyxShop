package com.onyxshop.files;

import com.google.gson.Gson;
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
 * In-memory cache of resolved player-head textures, persisted to {@code cache/skullcache.json}.
 * Reads are synchronized because texture lookups may happen from async menu/task code; callers
 * that mutate must still call {@link #write()} to persist.
 */
public class SkullCache {
   private final File file;
   private JSONObject skullCache;

   public SkullCache(OnyxShop plugin) {
      this.file = new File(plugin.getDataFolder() + File.separator + "cache" + File.separator + "skullcache.json");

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
         SendMessage.warnMessage("Failed to create 'skullcache.json' cache file");
         exception.printStackTrace();
      }

      try {
         FileReader fileReader = new FileReader(this.file);

         try {
            this.skullCache = JsonUtil.parseJson(fileReader);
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
         SendMessage.warnMessage("Failed to load skullcache from 'skullcache.json'");
         exception.printStackTrace();
      }
   }

   public synchronized String getSkull(String itemId) {
      return (String)this.skullCache.get(itemId);
   }

   public synchronized SkullCache.PlayerTexture getTexture(String itemId) {
      Object cachedTexture = this.skullCache.get(itemId);
      return cachedTexture == null ? null : new SkullCache.PlayerTexture((String)cachedTexture);
   }

   public synchronized SkullCache.PlayerTexture cacheSkull(String itemId, SkullCache.PlayerTexture playerTexture) {
      this.skullCache.put(itemId, new Gson().toJson(playerTexture.getTexture()));
      return playerTexture;
   }

   public synchronized String cacheSkull(String itemId, String texture) {
      this.skullCache.put(itemId, texture);
      return texture;
   }

   public synchronized void write() {
      try {
         FileWriter fileWriter = new FileWriter(this.file);

         try {
            fileWriter.write(this.skullCache.toJSONString());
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
         SendMessage.warnMessage("Failed to save skull cache to 'skullcache.json'");
         exception.printStackTrace();
      }
   }

   /** Wrapper holding the raw texture value of a cached player head. */
   public static class PlayerTexture {
      private final String texture;

      public PlayerTexture(String texture) {
         this.texture = texture;
      }

      public String getTexture() {
         return this.texture;
      }
   }
}
