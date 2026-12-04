package com.onyxshop.commands.editshop.subcommands.database;

import java.io.File;
import java.sql.SQLException;
import java.text.ParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.database.Database;
import com.onyxshop.database.types.MySQL;
import com.onyxshop.database.types.PostgreSQL;
import com.onyxshop.database.types.SQLite;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.ConfigUtil;
import com.onyxshop.util.ConfirmRequest;
import com.onyxshop.util.PermissionsCache;
import com.onyxshop.util.TimeUtils;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /editshop database cleanup <player/item/all>} — backs up the SQLite database (when
 * applicable) and deletes expired player and item data, after chat confirmation.
 */
public class Cleanup extends SubCommad {
   private final OnyxShop plugin;

   public Cleanup(OnyxShop plugin) {
      this.plugin = plugin;
   }

   @Override
   public String getName() {
      return "cleanup";
   }

   @Override
   public String getDescription() {
      return ChatColor.GREEN + "Cleanup old player/item data from the database which isn't used anymore";
   }

   @Override
   public String getSyntax() {
      return ChatColor.GREEN + "/editshop database cleanup <dataType>";
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.database." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (ConfigManager.getConfig().getString("storage-type", "SQLite").equals("SQLite") && !new File(this.plugin.getDataFolder(), "database.db").exists()) {
         SendMessage.errorMessage(sender, "Database file does not exist, no database to cleanup...");
      } else {
         if (args.length > 2) {
            Cleanup.DataType dataType = Cleanup.DataType.get(args[2]);
            if (dataType == null) {
               SendMessage.warnMessage(sender, "Invalid data type for '" + args[2] + "'");
               return;
            }

            new ConfirmRequest(
               this.plugin,
               ChatColor.RED
                  + "Are you sure you want to continue?\n"
                  + ChatColor.RED
                  + "This command will remove expired player/item data from the database.\n"
                  + ChatColor.RED
                  + (
                     ConfigManager.getConfig().getString("storage-type", "SQLite").equals("SQLite")
                        ? "A backup of the database file will be saved to /OnyxShop/backups/database-<time>.db, please make sure you know what you are doing."
                        : "Backups from your MySQL/PostgreSQL database won't be taken automatically, please make sure you know what you are doing."
                  )
                  + ChatColor.GREEN
                  + "\nEnter 'yes' or 'no' in chat to continue.",
               (Player)sender,
               confirmed -> {
                  if (confirmed) {
                     boolean usingExistingDatabase = true;
                     Database database;
                     if (this.plugin.getProviderManager().getDatabase() == null) {
                        SendMessage.logDebugMessage("Database driver not running, starting temporarily connection now...");
                        usingExistingDatabase = false;

                        try {
                           database = this.getTemporarilyDBConnection();
                        } catch (IllegalArgumentException exception) {
                           SendMessage.errorMessage(sender, "Failed to establish temporarily database connection");
                           SendMessage.errorMessage("Failed to establish temporarily database connection");
                           exception.printStackTrace();
                           return;
                        }
                     } else {
                        database = this.plugin.getProviderManager().getDatabase();
                     }

                     this.plugin.runTaskAsync(() -> this.cleanExpiredData((Player)sender, database, dataType));
                     if (!usingExistingDatabase) {
                        SendMessage.logDebugMessage("Closing temporarily database connection...");
                        database.closeConnection();
                     }
                  } else {
                     SendMessage.warnMessage(sender, "Action cancelled");
                  }
               }
            );
         } else {
            SendMessage.sendMessage(sender, this.getSyntax());
         }
      }
   }

   @Override
   public List<String> getTabCompletion(String[] args) {
      return args.length == 3 ? Arrays.stream(Cleanup.DataType.values()).map(Enum::name).collect(Collectors.toList()) : null;
   }

   private Database getTemporarilyDBConnection() {
      String storageType = ConfigManager.getConfig().getString("storage-type", "");
      Object database;
      switch (storageType) {
         case "MySQL":
            database = new MySQL();
            break;
         case "PostgreSQL":
            database = new PostgreSQL();
            break;
         case "SQLite":
            database = new SQLite();
            break;
         default:
            SendMessage.warnMessage(Lang.INVALID_STORAGE_TYPE.get().replace("%type%", storageType));
            database = new SQLite();
      }

      ((Database)database).connect();
      return (Database)database;
   }

   private void cleanExpiredData(Player player, Database database, Cleanup.DataType dataType) {
      ConfigUtil.createBackup("database.db", false);
      if (dataType == Cleanup.DataType.ALL || dataType == Cleanup.DataType.PLAYER) {
         SendMessage.infoMessage(player, "Starting cleanup of expired player data...");
         String expiryText = ConfigManager.getConfig().getString("database-cleanup.remove-player-data-after");

         try {
            long time = TimeUtils.getTime(expiryText);
            int removedPlayerCount = database.removeExpiredPlayerData(time);
            SendMessage.infoMessage(player, "Removed " + removedPlayerCount + " unique expired player entries from database");
         } catch (IllegalArgumentException exception) {
            SendMessage.errorMessage(player, "Failed to remove expired player data, failed to parse expire date for player data from config as '" + expiryText + "'");
            exception.printStackTrace();
            return;
         } catch (Exception exception) {
            SendMessage.warnMessage(player, "Error occurred while removing expired player data from database, see console for error.");
            SendMessage.errorMessage("Error occurred while removing expired player data from database with error:");
            exception.printStackTrace();
            return;
         }
      }

      if (dataType == Cleanup.DataType.ALL || dataType == Cleanup.DataType.ITEM) {
         SendMessage.infoMessage(player, "Starting cleanup of expired item data...");

         try {
            Map<String, Map<String, Set<String>>> expiredItemData = database.getExpiredItemData();
            long expiredItemCount = expiredItemData.entrySet()
               .stream()
               .flatMap(entry -> entry.getValue().keySet().stream().map(itemId -> entry.getKey() + "." + itemId))
               .distinct()
               .count();
            if (expiredItemCount < 1L) {
               SendMessage.warnMessage(player, "No expired item data found in database to remove");
               return;
            }

            new ConfirmRequest(
               this.plugin,
               ChatColor.RED
                  + "Found "
                  + expiredItemCount
                  + " unique shop items which aren't loaded and can be removed. Are you sure you want to remove this data from the database for limited stock, sell limits and/or dynamic pricing?"
                  + ChatColor.GREEN
                  + "\nEnter 'yes' or 'no' in chat to continue.",
               player,
               confirmed -> {
                  try {
                     if (confirmed) {
                        database.removeExpiredItemData(expiredItemData);
                        SendMessage.infoMessage(player, "Successfully removed " + expiredItemCount + " unique expired item entries from database");
                     } else {
                        SendMessage.warnMessage(player, "Action cancelled");
                     }
                  } catch (Exception exception) {
                     SendMessage.warnMessage(player, "Error occurred while removing expired item data from database, see console for error.");
                     SendMessage.errorMessage("Error occurred while removing expired player data from database with error:");
                     exception.printStackTrace();
                  }
               }
            );
         } catch (Exception exception) {
            SendMessage.warnMessage(player, "Error occurred while removing expired item data from database, see console for error.");
            SendMessage.errorMessage("Error occurred while removing expired player data from database with error:");
            exception.printStackTrace();
            return;
         }
      }
   }

   public static enum DataType {
      PLAYER,
      ITEM,
      ALL;

      private DataType() {
      }

      public static Cleanup.DataType get(String type) {
         try {
            return valueOf(type.toUpperCase());
         } catch (IllegalArgumentException exception) {
            return null;
         }
      }
   }
}
