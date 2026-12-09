package com.onyxshop.files;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;
import com.onyxshop.OnyxShop;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.stands.Stand;
import com.onyxshop.objects.stands.StandSettings;
import com.onyxshop.objects.stands.StandType;
import com.onyxshop.util.JsonUtil;
import com.onyxshop.util.SimpleLocation;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;

/**
 * JSON persistence for placed shop stands ({@code stands.json}). Loading silently skips corrupt
 * entries but reports them; saving overwrites the file atomically through a temp file. Only the
 * server thread manages stands, so no locking is needed here.
 */
public class StandStorage {
   private final File file;

   public StandStorage(OnyxShop plugin) {
      this.file = new File(plugin.getDataFolder() + File.separator + "stands.json");

      try {
         if (!this.file.getParentFile().exists()) {
            this.file.getParentFile().mkdirs();
         }

         if (!this.file.exists()) {
            this.file.createNewFile();
         }

         if (this.file.length() == 0L) {
            FileOutputStream fileOutputStream = new FileOutputStream(this.file);
            fileOutputStream.write("[]".getBytes());
            fileOutputStream.close();
         }
      } catch (IOException exception) {
         SendMessage.warnMessage(Lang.ERROR_CREATING_STANDS_STORAGE.get());
         exception.printStackTrace();
      }
   }

   public Set<Stand> getStoredStands() {
      HashSet storedStands = new HashSet();

      try {
         FileReader fileReader = new FileReader(this.file);

         try {
            for (Object rawStand : JsonUtil.parseArray(fileReader)) {
               try {
                  JSONObject jsonObject = (JSONObject)rawStand;
                  int id = JsonUtil.getLong(jsonObject, "stand_id").intValue();
                  SimpleLocation simpleLocation = new SimpleLocation(JsonUtil.getString(jsonObject, "location"), id);
                  StandType standType = StandType.fromName(JsonUtil.getString(jsonObject, "type"));
                  String itemPath = JsonUtil.getString(jsonObject, "item");
                  StandSettings standSettings = new StandSettings(JsonUtil.getString(jsonObject, "settings"));
                  storedStands.add(new Stand(id, simpleLocation, itemPath, standType, standSettings));
               } catch (Exception exception) {
                  SendMessage.errorMessage(Lang.ERROR_LOADING_SHOP_STAND.get().replace("%stand%", rawStand.toString()).replace("%reason%", exception.getMessage()));
               }
            }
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
         SendMessage.warnMessage(Lang.ERROR_LOADING_SHOP_STANDS.get());
         exception.printStackTrace();
         this.preserveUnreadableFile();
      }

      return storedStands;
   }

   /**
    * Keeps a file that could not be parsed (half-written or hand-edited JSON) as
    * {@code stands.json.corrupt}, so the next save cannot replace the only recoverable copy with
    * an empty array.
    */
   private void preserveUnreadableFile() {
      if (!this.file.exists()) {
         return;
      }

      File corruptFile = new File(this.file.getParentFile(), this.file.getName() + ".corrupt");

      try {
         Files.move(this.file.toPath(), corruptFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException exception) {
         exception.printStackTrace();
      }
   }

   /** Persists every stand in the set, replacing the previous file contents. */
   public void save(Set<Stand> stands) {
      this.saveToFile(stands);
   }

   private void saveToFile(Set<Stand> stands) {
      // An empty set must still be written: skipping it would leave the previous stands.json in
      // place and resurrect every removed stand on the next start.
      JSONArray jsonArray = this.toJSON(stands);
      String contents = jsonArray == null ? "[]" : jsonArray.toJSONString();
      SendMessage.logDebugMessage(Lang.SAVING_SHOP_STANDS.get().replace("%count%", String.valueOf(stands.size())));
      File tempFile = new File(this.file.getParentFile(), this.file.getName() + ".tmp");

      try {
         FileWriter fileWriter = new FileWriter(tempFile);

         try {
            fileWriter.write(contents);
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

         try {
            Files.move(tempFile.toPath(), this.file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException exception) {
            Files.move(tempFile.toPath(), this.file.toPath(), StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException exception) {
         try {
            Files.deleteIfExists(tempFile.toPath());
         } catch (IOException deleteException) {
            exception.addSuppressed(deleteException);
         }

         SendMessage.warnMessage(Lang.ERROR_SAVING_SHOP_STANDS.get());
         exception.printStackTrace();
      }
   }

   private JSONArray toJSON(Set<Stand> stands) {
      if (stands.isEmpty()) {
         return null;
      } else {
         JSONArray jsonArray = new JSONArray();

         for (Stand stand : stands) {
            jsonArray.add(stand.serialize());
         }

         return jsonArray;
      }
   }
}
