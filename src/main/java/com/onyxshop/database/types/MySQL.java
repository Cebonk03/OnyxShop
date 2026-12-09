package com.onyxshop.database.types;

import com.google.gson.Gson;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.Database;
import com.onyxshop.database.SQLBatch;
import com.onyxshop.database.SQLQueries;
import com.onyxshop.database.queries.ClearPlayerStockQuery;
import com.onyxshop.database.queries.ClearStockQuery;
import com.onyxshop.database.queries.DynamicStockQuery;
import com.onyxshop.database.queries.GlobalRestockTimerQuery;
import com.onyxshop.database.queries.ItemStockQuery;
import com.onyxshop.database.queries.PlayerRestockTimerQuery;
import com.onyxshop.database.queries.PlayerStockQuery;
import com.onyxshop.database.queries.Query;
import com.onyxshop.database.queries.RemovePlayerStockQuery;
import com.onyxshop.database.queries.RemovePlayerStocksQuery;
import com.onyxshop.database.queries.RemoveStockQuery;
import com.onyxshop.database.queries.RestockScheduleQuery;
import com.onyxshop.database.queries.UpdatePlayerStockQuery;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.PlayerPriceModifier;
import com.onyxshop.objects.TransactionEntry;
import com.onyxshop.providers.ScheduleManager;
import com.onyxshop.util.SimplePair;
import org.bukkit.Bukkit;

/**
 * MySQL/MariaDB {@link Database} backed by a HikariCP pool. Statements are borrowed and closed
 * per call; table names are prefixed from {@code mysql.table-prefix}. Methods may be called from
 * the server thread or the SQL batch queue.
 */
public class MySQL implements Database {
   private static String quote(String rawValue) {
      return "'" + SQLQueries.escape(rawValue) + "'";
   }

   private static String quote(UUID uniqueId) {
      return uniqueId == null ? "''" : quote(uniqueId.toString());
   }

   private static String quoteList(Iterable<String> rawValues) {
      StringBuilder builder = new StringBuilder();
      for (String rawValue : rawValues) {
         if (builder.length() > 0) {
            builder.append("','");
         }

         builder.append(SQLQueries.escape(rawValue));
      }

      return builder.toString();
   }
   private HikariDataSource pool;
   private final String tablePrefix = ConfigManager.getConfig().getString("storage.table-prefix");
   private final String dynamicStock = this.tablePrefix + "dynamicStock";
   private final String maxStocks = this.tablePrefix + "maxStocks";
   private final String originalStock = this.tablePrefix + "original_stocks";
   private final String playerstock = this.tablePrefix + "playerstock";
   private final String itemstock = this.tablePrefix + "itemstock";
   private final String item_stock_schedules = this.tablePrefix + "item_stock_schedules";
   private final String rotating_shop_sync = this.tablePrefix + "rotating_shop_sync";
   private final String originalLimits = this.tablePrefix + "original_limits";
   private final String sellLimits = this.tablePrefix + "sellLimits";
   private final String playerSellLimits = this.tablePrefix + "playerSellLimits";
   private final String sell_limit_schedules = this.tablePrefix + "sell_limit_schedules";
   private final String player_price_modifiers = this.tablePrefix + "player_price_modifiers";
   private final String transactionLog = this.tablePrefix + "transaction_log";
   private final String cron_leader = this.tablePrefix + "cron_leader";

   public MySQL() {
   }

   @Override
   public boolean connect() {
      try {
         HikariConfig hikariConfig = new HikariConfig();
         hikariConfig.setDriverClassName("com.mysql.cj.jdbc.Driver");
         hikariConfig.setJdbcUrl(
            "jdbc:mysql://"
               + ConfigManager.getConfig().getString("storage.mysql.host")
               + ":"
               + ConfigManager.getConfig().getString("storage.mysql.port")
               + "/"
               + ConfigManager.getConfig().getString("storage.mysql.database")
         );
         hikariConfig.setUsername(ConfigManager.getConfig().getString("storage.mysql.username"));
         hikariConfig.setPassword(ConfigManager.getConfig().getString("storage.mysql.password"));
         hikariConfig.addDataSourceProperty("userServerPrepStmts", "true");
         hikariConfig.addDataSourceProperty("cachePrepStmts", "true");
         hikariConfig.addDataSourceProperty("prepStmtCacheSize", "250");
         hikariConfig.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
         if (ConfigManager.getConfig().contains("storage.mysql.use-ssl")) {
            hikariConfig.addDataSourceProperty("useSSL", ConfigManager.getConfig().getBoolean("storage.mysql.use-ssl"));
         }

         if (ConfigManager.getConfig().contains("storage.mysql.verify-server-certificate")) {
            hikariConfig.addDataSourceProperty("verifyServerCertificate", ConfigManager.getConfig().getBoolean("storage.mysql.verify-server-certificate"));
         }

         this.pool = new HikariDataSource(hikariConfig);
         this.pool.setMaxLifetime(ConfigManager.getConfig().getLong("storage.pool.maximum-lifetime-millis"));
         this.pool.setIdleTimeout(ConfigManager.getConfig().getLong("storage.pool.idle-timeout-millis"));
         this.pool.setMaximumPoolSize(ConfigManager.getConfig().getInt("storage.pool.maximum-pool-size"));
         this.pool.setMinimumIdle(ConfigManager.getConfig().getInt("storage.pool.minimum-idle"));
         this.createTables();
         return true;
      } catch (Exception exception) {
         SendMessage.warnMessage("Failed to create a connection to the MySQL database");
         exception.printStackTrace();
         return false;
      }
   }

   private void createTables() {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + this.dynamicStock + " (item VARCHAR(100) NOT NULL, stock INT NOT NULL, UNIQUE(item)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;");
               statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + this.maxStocks + " (item VARCHAR(100) NOT NULL, maxStock INT NOT NULL, UNIQUE(item)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;");
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS "
                     + this.playerstock
                     + " (item VARCHAR(100) NOT NULL, uuid VARCHAR(50) NOT NULL, amount INTEGER NOT NULL, restock TEXT, UNIQUE(item,uuid)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS " + this.itemstock + " (item VARCHAR(100) NOT NULL, amount INT NOT NULL, restock VARCHAR(50), UNIQUE(item)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
               statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + this.originalStock + " (item VARCHAR(100) NOT NULL,amount INT NOT NULL, UNIQUE(item)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;");
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS "
                     + this.item_stock_schedules
                     + "(item VARCHAR(100) NOT NULL,mode INT NOT NULL,restock TEXT NOT NULL,UNIQUE(item,mode)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS "
                     + this.rotating_shop_sync
                     + "(shop VARCHAR(100) NOT NULL,items TEXT NOT NULL,nextRotation BIGINT NOT NULL,UNIQUE(shop)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS "
                     + this.playerSellLimits
                     + " (item VARCHAR(100) NOT NULL, uuid VARCHAR(50) NOT NULL, amount INTEGER NOT NULL, restock TEXT, UNIQUE(item,uuid)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS " + this.sellLimits + " (item VARCHAR(100) NOT NULL, amount INT NOT NULL, restock VARCHAR(50), UNIQUE(item)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
               statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + this.originalLimits + " (item VARCHAR(100) NOT NULL,amount INT NOT NULL, UNIQUE(item)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;");
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS "
                     + this.sell_limit_schedules
                     + "(item VARCHAR(100) NOT NULL,mode INT NOT NULL,restock TEXT NOT NULL,UNIQUE(item,mode)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS " + this.player_price_modifiers + " (uuid VARCHAR(36) NOT NULL, data VARCHAR(15360) NOT NULL,UNIQUE(uuid)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS " + this.transactionLog + " (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, date BIGINT NOT NULL, uuid VARCHAR(36) NOT NULL, data TEXT NOT NULL, amount INT NOT NULL, action VARCHAR(20) NOT NULL, type VARCHAR(20) NOT NULL, method VARCHAR(20) NOT NULL) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
               statement.executeUpdate(
                  "CREATE TABLE IF NOT EXISTS " + this.cron_leader + " (id INT PRIMARY KEY, owner VARCHAR(64) NOT NULL, expires BIGINT NOT NULL) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;"
               );
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public int removeExpiredPlayerData(long expiryMillis) throws SQLException {
      HashSet<String> expiredPlayers = new HashSet<>();
      int retainedPlayers = 0;
      long time = new Date().getTime() - expiryMillis;
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT DISTINCT uuid FROM " + this.playerstock + ";");

            try {
               SendMessage.logDebugMessage("Checking " + resultSet.getFetchSize() + " player stock entries...");

               while (resultSet.next()) {
                  String playerUuid = resultSet.getString("uuid");
                  if (Bukkit.getOfflinePlayer(UUID.fromString(playerUuid)).getLastPlayed() < time) {
                     expiredPlayers.add(playerUuid);
                  } else {
                     retainedPlayers++;
                  }
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }

            resultSet = statement.executeQuery("SELECT DISTINCT uuid FROM " + this.playerSellLimits + ";");

            try {
               SendMessage.logDebugMessage("Checking " + resultSet.getFetchSize() + " player sell limit entries...");

               while (resultSet.next()) {
                  String playerUuid = resultSet.getString("uuid");
                  if (Bukkit.getOfflinePlayer(UUID.fromString(playerUuid)).getLastPlayed() < time) {
                     expiredPlayers.add(playerUuid);
                  } else {
                     retainedPlayers++;
                  }
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      SendMessage.logDebugMessage("Found recent database entries for " + retainedPlayers + " players, skipping...");
      SendMessage.logDebugMessage("Deleting expired entries...");
      connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String playerId : expiredPlayers) {
               statement.executeUpdate("DELETE FROM " + this.playerstock + " WHERE uuid = " + quote(playerId) + ";");
               statement.executeUpdate("DELETE FROM " + this.playerSellLimits + " WHERE uuid = " + quote(playerId) + ";");
               SendMessage.logDebugMessage("Deleted expired player data for " + playerId);
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      SendMessage.logDebugMessage("Deleted " + expiredPlayers.size() + " expired unique player entries from database");
      return expiredPlayers.size();
   }

   @Override
   public Map<String, Map<String, Set<String>>> getExpiredItemData() throws SQLException {
      SendMessage.logDebugMessage("Retrieving item indexes from database...");
      HashMap<String, Set<String>> map = new HashMap<>();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String table : new String[]{
               this.dynamicStock,
               this.maxStocks,
               this.originalStock,
               this.playerstock,
               this.itemstock,
               this.item_stock_schedules,
               this.originalLimits,
               this.playerSellLimits,
               this.sellLimits,
               this.sell_limit_schedules
            }) {
               ResultSet resultSet = statement.executeQuery("SELECT DISTINCT item FROM " + table + ";");

               try {
                  while (resultSet.next()) {
                     map.computeIfAbsent(resultSet.getString("item"), key -> new HashSet<>()).add(table);
                  }
               } catch (Throwable exception) {
                  if (resultSet != null) {
                     try {
                        resultSet.close();
                     } catch (Throwable closeException) {
                        exception.addSuppressed(closeException);
                     }
                  }

                  throw exception;
               }

               if (resultSet != null) {
                  resultSet.close();
               }
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      HashMap<String, Map<String, Set<String>>> expiredBySection = new HashMap<>();

      for (Entry entry : map.entrySet()) {
         expiredBySection.computeIfAbsent(((String)entry.getKey()).split("\\.")[0], key -> new HashMap<>())
            .put(((String)entry.getKey()).split("\\.", 2)[1], (Set)entry.getValue());
      }

      SendMessage.logDebugMessage("Checking if items still exist...");

      for (String key : expiredBySection.keySet()) {
         if (ConfigManager.getShops().contains(key)) {
            List<String> itemsRaw = OnyxShop.getInstance().getConfigManager().getItemsRaw(key);
            HashMap<String, Set<String>> expiredItems = new HashMap<>();

            for (String itemId : expiredBySection.get(key).keySet()) {
               if (!itemsRaw.contains(itemId)) {
                  expiredItems.put(itemId, expiredBySection.get(key).get(itemId));
               }
            }

            expiredBySection.put(key, expiredItems);
         }
      }

      return expiredBySection;
   }

   @Override
   public void removeExpiredItemData(Map<String, Map<String, Set<String>>> map) throws SQLException {
      SendMessage.logDebugMessage("Removing loaded expired item data from database...");
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String itemId : map.keySet()) {
               List<String> configuredItemIds = new ArrayList<>();
               if (ConfigManager.getShops().contains(itemId)) {
                  configuredItemIds = OnyxShop.getInstance().getConfigManager().getItemsRaw(itemId);
               }

               for (Entry entry : map.get(itemId).entrySet()) {
                  if (!configuredItemIds.contains(entry.getKey())) {
                     SendMessage.logDebugMessage(
                        "Removing data for item '" + itemId + "." + (String)entry.getKey() + "' from " + ((Set)entry.getValue()).size() + " tables..."
                     );

                     for (String tableName : (Set<String>)entry.getValue()) {
                        statement.executeUpdate(
                           "DELETE FROM " + tableName + " WHERE item = " + quote(itemId + "." + (String)entry.getKey()) + ";"
                        );
                     }
                  }
               }
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      SendMessage.logDebugMessage(
         "Successfully removed "
            + map.entrySet()
               .stream()
               .flatMap(entry -> ((Map)entry.getValue()).keySet().stream().map(element -> (String)entry.getKey() + "." + element))
               .distinct()
               .count()
            + " non existing item entries from database"
      );
      SendMessage.logDebugMessage("Database successfully cleaned from expired item entries");
   }

   @Override
   public void closeConnection() {
      this.pool.close();
   }

   @Override
   public void executeQuery(SQLBatch.Type type, Query... types) {
      try (Connection connection = this.pool.getConnection()) {
         for (Query query : types) {
            try (PreparedStatement statement = prepare(connection, query.format(this.getTable(type, query)), query.getValues())) {
               statement.executeUpdate();
            }
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void executeBatch(SQLBatch.Type type, Set<Query> queries) throws SQLException {
      try (Connection connection = this.pool.getConnection()) {
         // One transaction per batch: retries of a partially applied batch would duplicate rows.
         boolean autoCommit = connection.getAutoCommit();
         connection.setAutoCommit(false);

         boolean settled = false;

         try {
            for (Query query : queries) {
               try (PreparedStatement statement = prepare(connection, query.format(this.getTable(type, query)), query.getValues())) {
                  statement.executeUpdate();
               }
            }

            connection.commit();
            settled = true;
         } catch (SQLException | RuntimeException exception) {
            try {
               connection.rollback();
               settled = true;
            } catch (SQLException rollbackException) {
               exception.addSuppressed(rollbackException);
            }

            throw exception;
         } finally {
            if (settled) {
               try {
                  connection.setAutoCommit(autoCommit);
               } catch (SQLException ignored) {
                  // Never turn a committed batch into a reported failure that the queue retries.
               }
            }
         }
      }
   }

   private static PreparedStatement prepare(Connection connection, String sql, List<Object> parameters) throws SQLException {
      PreparedStatement statement = connection.prepareStatement(sql);

      for (int index = 0; index < parameters.size(); index++) {
         statement.setObject(index + 1, parameters.get(index));
      }

      return statement;
   }

   @Override
   public List<TransactionEntry> loadTransactions(long from, long to) throws SQLException {
      ArrayList<TransactionEntry> transactions = new ArrayList<>();

      try (Connection connection = this.pool.getConnection();
           PreparedStatement statement = connection.prepareStatement(
              "SELECT date,uuid,data,amount,action,type,method FROM " + this.transactionLog + " WHERE date >= ? AND date <= ? ORDER BY date DESC;"
           )) {
         statement.setLong(1, from);
         statement.setLong(2, to);

         try (ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
               transactions.add(
                  new TransactionEntry(
                     resultSet.getLong(1),
                     resultSet.getString(2),
                     resultSet.getString(3),
                     resultSet.getInt(4),
                     resultSet.getString(5),
                     resultSet.getString(6),
                     resultSet.getString(7)
                  )
               );
            }
         }
      }

      return transactions;
   }

   @Override
   public int removeExpiredTransactions(long olderThan) throws SQLException {
      try (Connection connection = this.pool.getConnection();
           PreparedStatement statement = connection.prepareStatement("DELETE FROM " + this.transactionLog + " WHERE date < ?;")) {
         statement.setLong(1, olderThan);
         return statement.executeUpdate();
      }
   }

   private String getTable(SQLBatch.Type type, Query query) {
      switch (type) {
         case STOCK:
            if (query instanceof ItemStockQuery
               || query instanceof GlobalRestockTimerQuery
               || query instanceof RemoveStockQuery
               || query instanceof ClearStockQuery) {
               return this.itemstock;
            } else if (query instanceof PlayerStockQuery
               || query instanceof UpdatePlayerStockQuery
               || query instanceof PlayerRestockTimerQuery
               || query instanceof RemovePlayerStockQuery
               || query instanceof RemovePlayerStocksQuery
               || query instanceof ClearPlayerStockQuery) {
               return this.playerstock;
            } else if (query instanceof RestockScheduleQuery) {
               return this.item_stock_schedules;
            } else if (query instanceof DynamicStockQuery) {
               return this.dynamicStock;
            }
         case SELL_LIMIT:
            if (query instanceof ItemStockQuery
               || query instanceof GlobalRestockTimerQuery
               || query instanceof RemoveStockQuery
               || query instanceof ClearStockQuery) {
               return this.sellLimits;
            } else if (query instanceof PlayerStockQuery
               || query instanceof UpdatePlayerStockQuery
               || query instanceof PlayerRestockTimerQuery
               || query instanceof RemovePlayerStockQuery
               || query instanceof RemovePlayerStocksQuery
               || query instanceof ClearPlayerStockQuery) {
               return this.playerSellLimits;
            } else if (query instanceof RestockScheduleQuery) {
               return this.sell_limit_schedules;
            }
         case TRANSACTION:
            return this.transactionLog;
         default:
            return null;
      }
   }

   @Override
   public PlayerPriceModifier loadPlayerPriceModifiers(UUID playerId) throws SQLException {
      Connection connection = this.pool.getConnection();

      PlayerPriceModifier playerPriceModifier;
      try {
         PreparedStatement statement = connection.prepareStatement("SELECT data FROM " + this.player_price_modifiers + " WHERE uuid=?");

         try {
            statement.setString(1, playerId.toString());
            ResultSet resultSet = statement.executeQuery();

            try {
               playerPriceModifier = resultSet.next() ? (PlayerPriceModifier)new Gson().fromJson(resultSet.getString(1), PlayerPriceModifier.class) : null;
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return playerPriceModifier;
   }

   @Override
   public void savePlayerPriceModifiers(UUID playerId, PlayerPriceModifier playerPriceModifier) throws SQLException {
      if (playerPriceModifier.getSectionModifiers().isEmpty() && playerPriceModifier.getItemModifiers().isEmpty()) {
         Connection connection = this.pool.getConnection();

         try {
            PreparedStatement statement = connection.prepareStatement("DELETE FROM " + this.player_price_modifiers + " WHERE uuid = ?;");

            try {
               statement.setString(1, playerId.toString());
               statement.execute();
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } else {
         Connection connection = this.pool.getConnection();

         try {
            PreparedStatement statement = connection.prepareStatement("REPLACE INTO " + this.player_price_modifiers + " VALUES(?,?);");

            try {
               statement.setString(1, playerId.toString());
               statement.setString(2, new Gson().toJson(playerPriceModifier));
               statement.execute();
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      }
   }

   @Override
   public Map<String, Integer> loadDynamicPricingStock() throws SQLException {
      HashMap itemIds = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.dynamicStock + ";");

            try {
               while (resultSet.next()) {
                  itemIds.put(resultSet.getString("item"), resultSet.getInt("stock"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return itemIds;
   }

   @Override
   public Integer getDynamicStock(String itemId) {
      int stock;
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               ResultSet resultSet = statement.executeQuery("SELECT stock FROM " + this.dynamicStock + " WHERE item = " + quote(itemId) + ";");
               resultSet.next();
               stock = resultSet.getInt("stock");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         return null;
      }

      return stock;
   }

   @Override
   public Map<String, Integer> getDynamicStocks(Collection<String> itemIds) throws SQLException {
      HashMap map = new HashMap();
      if (itemIds.isEmpty()) {
         return map;
      } else {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               ResultSet resultSet = statement.executeQuery("SELECT item,stock FROM " + this.dynamicStock + " WHERE item IN ('" + String.join("','", itemIds) + "');");

               try {
                  while (resultSet.next()) {
                     map.put(resultSet.getString("item"), resultSet.getInt("stock"));
                  }
               } catch (Throwable exception) {
                  if (resultSet != null) {
                     try {
                        resultSet.close();
                     } catch (Throwable closeException) {
                        exception.addSuppressed(closeException);
                     }
                  }

                  throw exception;
               }

               if (resultSet != null) {
                  resultSet.close();
               }
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }

         return map;
      }
   }

   @Override
   public Map<String, Integer> loadDynamicMaxStocks() throws SQLException {
      HashMap map = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.maxStocks + ";");

            try {
               while (resultSet.next()) {
                  map.put(resultSet.getString("item"), resultSet.getInt("maxStock"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public void setDynamicMaxStock(String itemId, int maxStock) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("REPLACE INTO " + this.maxStocks + " VALUES(" + quote(itemId) + "," + maxStock + ");");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void saveDynamicStock(Map<String, Integer> stocks) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            PreparedStatement statement = connection.prepareStatement("REPLACE INTO " + this.dynamicStock + " VALUES(?,?);");

            try {
               for (Entry entry : stocks.entrySet()) {
                  statement.setString(1, (String)entry.getKey());
                  statement.setInt(2, (Integer)entry.getValue());
                  statement.execute();
               }
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void setDynamicStock(String itemId, int stock) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("REPLACE INTO " + this.dynamicStock + " VALUES(" + quote(itemId) + "," + stock + ");");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public Map<String, Integer> getOriginalStocks() throws SQLException {
      HashMap map = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.originalStock + ";");

            try {
               while (resultSet.next()) {
                  map.put(resultSet.getString("item"), resultSet.getInt("amount"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public int getOriginalStock(String itemId) {
      try {
         Connection connection = this.pool.getConnection();

         int originalStockAmount;
         try {
            Statement statement = connection.createStatement();

            try {
               ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.originalStock + " WHERE item = " + quote(itemId) + ";");
               originalStockAmount = resultSet.getInt("amount");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }

         return originalStockAmount;
      } catch (SQLException exception) {
         return 0;
      }
   }

   @Override
   public void setOriginalStock(String itemId, int stock) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("REPLACE INTO " + this.originalStock + " VALUES(" + quote(itemId) + "," + stock + ");");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void setItemStock(String itemId, int stock) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("REPLACE INTO " + this.itemstock + "(item, amount) VALUES(" + quote(itemId) + ", '" + stock + "');");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void setItemStock(Map<String, Integer> stocks) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String itemId : stocks.keySet()) {
               statement.executeUpdate("REPLACE INTO " + this.itemstock + "(item, amount) VALUES(" + quote(itemId) + ", " + stocks.get(itemId) + ");");
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public void setItemRestockTimes(Map<String, Long> restockTimes) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String itemId : restockTimes.keySet()) {
               statement.executeUpdate("REPLACE INTO " + this.itemstock + " VALUES(" + quote(itemId) + ", 0, '" + restockTimes.get(itemId) + "');");
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public Integer getItemStock(String itemId) throws SQLException {
      Connection connection = this.pool.getConnection();

      Integer stock = null;
      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT amount FROM " + this.itemstock + " WHERE item = " + quote(itemId) + ";");
            if (resultSet.next()) {
               stock = resultSet.getInt("amount");
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return stock;
   }

   @Override
   public Map<String, Integer> getItemStocks(Collection<String> itemIds) throws SQLException {
      HashMap map = new HashMap();
      if (itemIds.isEmpty()) {
         return map;
      } else {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               ResultSet resultSet = statement.executeQuery("SELECT item,amount FROM " + this.itemstock + " WHERE item IN ('" + quoteList(itemIds) + "');");

               try {
                  while (resultSet.next()) {
                     map.put(resultSet.getString("item"), resultSet.getInt("amount"));
                  }
               } catch (Throwable exception) {
                  if (resultSet != null) {
                     try {
                        resultSet.close();
                     } catch (Throwable closeException) {
                        exception.addSuppressed(closeException);
                     }
                  }

                  throw exception;
               }

               if (resultSet != null) {
                  resultSet.close();
               }
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }

         return map;
      }
   }

   @Override
   public Map<String, Integer> getAllItemStocks() throws SQLException {
      HashMap itemIds = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT item,amount FROM " + this.itemstock + ";");

            try {
               while (resultSet.next()) {
                  itemIds.put(resultSet.getString("item"), resultSet.getInt("amount"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return itemIds;
   }

   private void setOriginalStocks(Map<String, Integer> map) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (Entry entry : map.entrySet()) {
               statement.executeUpdate("REPLACE INTO " + this.originalStock + " VALUES('" + (String)entry.getKey() + "', " + entry.getValue() + ");");
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   private Map<String, SimplePair<Integer, Long>> getGlobalStock() throws SQLException {
      HashMap itemIds = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.itemstock + ";");

            try {
               while (resultSet.next()) {
                  itemIds.put(resultSet.getString("item"), new SimplePair<>(resultSet.getInt("amount"), resultSet.getLong("restock")));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return itemIds;
   }

   private void setGlobalStock(String itemId, SimplePair<Integer, Long> simplePair) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            statement.executeUpdate("REPLACE INTO " + this.itemstock + " VALUES(" + quote(itemId) + ", " + simplePair.key + ", " + simplePair.value + ");");
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   private Map<String, Map<String, SimplePair<Integer, Long>>> getPlayerStock() throws SQLException {
      HashMap<String, Map<String, SimplePair<Integer, Long>>> map = new HashMap<>();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.playerstock + ";");

            try {
               while (resultSet.next()) {
                  String itemId = resultSet.getString("item");
                  Map orDefault = map.getOrDefault(itemId, new HashMap());
                  orDefault.put(resultSet.getString("uuid"), new SimplePair<>(resultSet.getInt("amount"), resultSet.getLong("restock")));
                  map.put(itemId, orDefault);
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   private void setPlayerStock(String itemId, Map<String, SimplePair<Integer, Long>> map) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (Entry entry : map.entrySet()) {
               statement.executeUpdate(
                  "REPLACE INTO "
                     + this.playerstock
                     + " VALUES('"
                     + itemId
                     + "', '"
                     + (String)entry.getKey()
                     + "', "
                     + ((SimplePair)entry.getValue()).key
                     + ", "
                     + ((SimplePair)entry.getValue()).value
                     + ");"
               );
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public Map<String, Long> getItemRestockTime() throws SQLException {
      HashMap itemIds = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT item,restock FROM " + this.itemstock + " WHERE restock IS NOT NULL;");

            try {
               while (resultSet.next()) {
                  itemIds.put(resultSet.getString("item"), resultSet.getLong("restock"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return itemIds;
   }

   @Override
   public void setPlayerStockAmount(UUID playerId, String itemId, Integer amount) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("REPLACE INTO " + this.playerstock + "(item,uuid,amount) VALUES(" + quote(itemId) + ", " + quote(playerId) + ", " + amount + ");");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void setPlayerStockAmount(String itemId, Integer stock) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("UPDATE " + this.playerstock + " SET amount = " + stock + " WHERE item = " + quote(itemId) + ";");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void setPlayerStock(Map<String, Map<UUID, Integer>> map) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String itemId : map.keySet()) {
               Map<UUID, Integer> stocks = map.get(itemId);

               for (UUID uniqueId : stocks.keySet()) {
                  statement.executeUpdate("REPLACE INTO " + this.playerstock + "(item,uuid,amount) VALUES(" + quote(itemId) + ", " + quote(uniqueId) + ", " + stocks.get(uniqueId) + ");");
               }
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public void setPlayerRestockTimes(Map<String, Map<UUID, Long>> map) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String itemId : map.keySet()) {
               Map<UUID, Long> restockTimes = map.get(itemId);

               for (UUID uniqueId : restockTimes.keySet()) {
                  statement.executeUpdate("REPLACE INTO " + this.playerstock + " VALUES(" + quote(itemId) + ", " + quote(uniqueId) + ", 0, '" + restockTimes.get(uniqueId) + "');");
               }
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public Integer getPlayerStockAmount(UUID playerId, String itemId) throws SQLException {
      Connection connection = this.pool.getConnection();

      Integer amount = null;
      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT amount FROM " + this.playerstock + " WHERE item = " + quote(itemId) + " AND uuid = " + quote(playerId) + ";");
            if (resultSet.next()) {
               amount = resultSet.getInt("amount");
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return amount;
   }

   @Override
   public Map<String, Map<UUID, Long>> getPlayerRestockTimes() throws SQLException {
      HashMap itemPaths = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT item,restock FROM " + this.playerstock + " WHERE restock IS NOT NULL;");

            try {
               while (resultSet.next()) {
                  HashMap map = new HashMap();
                  Statement itemStatement = connection.createStatement();

                  try {
                     ResultSet itemResultSet = itemStatement.executeQuery(
                        "SELECT item,uuid,restock FROM " + this.playerstock + " WHERE restock IS NOT NULL AND item = '" + resultSet.getString("item") + "';"
                     );

                     try {
                        while (itemResultSet.next()) {
                           map.put(UUID.fromString(itemResultSet.getString("uuid")), itemResultSet.getLong("restock"));
                        }
                     } catch (Throwable exception) {
                        if (itemResultSet != null) {
                           try {
                              itemResultSet.close();
                           } catch (Throwable closeException) {
                              exception.addSuppressed(closeException);
                           }
                        }

                        throw exception;
                     }

                     if (itemResultSet != null) {
                        itemResultSet.close();
                     }
                  } catch (Throwable exception) {
                     if (itemStatement != null) {
                        try {
                           itemStatement.close();
                        } catch (Throwable closeException) {
                           exception.addSuppressed(closeException);
                        }
                     }

                     throw exception;
                  }

                  if (itemStatement != null) {
                     itemStatement.close();
                  }

                  itemPaths.put(resultSet.getString("item"), map);
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return itemPaths;
   }

   @Override
   public Map<String, Integer> getPlayersStock(String itemId) throws SQLException {
      HashMap map = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT uuid,amount FROM " + this.playerstock + " WHERE item = " + quote(itemId) + ";");

            try {
               while (resultSet.next()) {
                  String playerUuid = resultSet.getString("uuid");
                  map.put(playerUuid, resultSet.getInt("amount"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public Map<String, Integer> getPlayerStockAmounts(Collection<String> itemIds, UUID uniqueId) throws SQLException {
      HashMap amounts = new HashMap();
      if (itemIds.isEmpty()) {
         return amounts;
      } else {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               ResultSet resultSet = statement.executeQuery(
                  "SELECT item,amount FROM " + this.playerstock + " WHERE item IN ('" + quoteList(itemIds) + "') AND uuid = " + quote(uniqueId) + ";"
               );

               try {
                  while (resultSet.next()) {
                     amounts.put(resultSet.getString("item"), resultSet.getInt("amount"));
                  }
               } catch (Throwable exception) {
                  if (resultSet != null) {
                     try {
                        resultSet.close();
                     } catch (Throwable closeException) {
                        exception.addSuppressed(closeException);
                     }
                  }

                  throw exception;
               }

               if (resultSet != null) {
                  resultSet.close();
               }
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }

         return amounts;
      }
   }

   @Override
   public Map<String, Map<UUID, Integer>> getAllPlayerStocks() throws SQLException {
      HashMap<String, Map<UUID, Integer>> map = new HashMap<>();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT item,uuid,amount FROM " + this.playerstock + ";");

            try {
               while (resultSet.next()) {
                  map.computeIfAbsent(resultSet.getString("item"), key -> new HashMap<>()).put(UUID.fromString(resultSet.getString("uuid")), resultSet.getInt("amount"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public boolean resetDynamicPricing() {
      try {
         Connection connection = this.pool.getConnection();

         boolean cleared;
         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("DROP TABLE " + this.dynamicStock + ";");
               statement.executeUpdate("DROP TABLE " + this.maxStocks + ";");
               this.createTables();
               cleared = true;
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }

         return cleared;
      } catch (SQLException exception) {
         SendMessage.warnMessage("Failed to delete DynamicPricing tables from database");
         exception.printStackTrace();
         return false;
      }
   }

   @Override
   public int getOriginalLimit(String itemId) {
      try {
         Connection connection = this.pool.getConnection();

         int limit;
         try {
            Statement statement = connection.createStatement();

            try {
               ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.originalLimits + " WHERE item = " + quote(itemId) + ";");
               limit = resultSet.getInt("amount");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }

         return limit;
      } catch (SQLException exception) {
         return 0;
      }
   }

   @Override
   public void setOriginalLimit(String itemId, int limit) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("REPLACE INTO " + this.originalLimits + " VALUES(" + quote(itemId) + "," + limit + ");");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void setSellLimit(String itemId, int limit) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("REPLACE INTO " + this.sellLimits + "(item, amount) VALUES(" + quote(itemId) + ", '" + limit + "');");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void setSellLimit(Map<String, Integer> limits) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String key : limits.keySet()) {
               statement.executeUpdate("REPLACE INTO " + this.sellLimits + "(item, amount) VALUES('" + key + "', " + limits.get(key) + ");");
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public void setSellLimitRestockTimes(Map<String, Long> limits) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String key : limits.keySet()) {
               statement.executeUpdate("REPLACE INTO " + this.sellLimits + " VALUES('" + key + "', 0, '" + limits.get(key) + "');");
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public Integer getSellLimit(String itemId) throws SQLException {
      Connection connection = this.pool.getConnection();

      Integer limit = null;
      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT amount FROM " + this.sellLimits + " WHERE item = " + quote(itemId) + ";");
            if (resultSet.next()) {
               limit = resultSet.getInt("amount");
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return limit;
   }

   @Override
   public Map<String, Integer> getSellLimits(Collection<String> itemIds) throws SQLException {
      HashMap map = new HashMap();
      if (itemIds.isEmpty()) {
         return map;
      } else {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               ResultSet resultSet = statement.executeQuery("SELECT item,amount FROM " + this.sellLimits + " WHERE item IN ('" + String.join("','", itemIds) + "');");

               try {
                  while (resultSet.next()) {
                     map.put(resultSet.getString("item"), resultSet.getInt("amount"));
                  }
               } catch (Throwable exception) {
                  if (resultSet != null) {
                     try {
                        resultSet.close();
                     } catch (Throwable closeException) {
                        exception.addSuppressed(closeException);
                     }
                  }

                  throw exception;
               }

               if (resultSet != null) {
                  resultSet.close();
               }
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }

         return map;
      }
   }

   @Override
   public Map<String, Integer> getAllSellLimits() throws SQLException {
      HashMap map = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT item,amount FROM " + this.sellLimits + ";");

            try {
               while (resultSet.next()) {
                  map.put(resultSet.getString("item"), resultSet.getInt("amount"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public Map<String, Long> getSellLimitRestockTimes() throws SQLException {
      HashMap map = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT item,restock FROM " + this.sellLimits + " WHERE restock IS NOT NULL;");

            try {
               while (resultSet.next()) {
                  map.put(resultSet.getString("item"), resultSet.getLong("restock"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public void setPlayerSellLimit(UUID playerId, String itemId, Integer limit) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("REPLACE INTO " + this.playerSellLimits + "(item,uuid,amount) VALUES(" + quote(itemId) + ", " + quote(playerId) + ", " + limit + ");");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void setPlayerSellLimit(String itemId, Integer limit) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               statement.executeUpdate("UPDATE " + this.playerSellLimits + " SET amount = " + limit + " WHERE item = " + quote(itemId) + ";");
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public void setPlayerSellLimit(Map<String, Map<UUID, Integer>> map) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String itemId : map.keySet()) {
               Map<UUID, Integer> limits = map.get(itemId);

               for (UUID uniqueId : limits.keySet()) {
                  statement.executeUpdate(
                     "REPLACE INTO " + this.playerSellLimits + "(item,uuid,amount) VALUES(" + quote(itemId) + ", " + quote(uniqueId) + ", " + limits.get(uniqueId) + ");"
                  );
               }
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public void setPlayerSellLimitRestockTimes(Map<String, Map<UUID, Long>> map) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (String itemId : map.keySet()) {
               Map<UUID, Long> limits = map.get(itemId);

               for (UUID uniqueId : limits.keySet()) {
                  statement.executeUpdate("REPLACE INTO " + this.playerSellLimits + " VALUES(" + quote(itemId) + ", " + quote(uniqueId) + ", 0, '" + limits.get(uniqueId) + "');");
               }
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public Integer getPlayerSellLimit(UUID playerId, String itemId) throws SQLException {
      Connection connection = this.pool.getConnection();

      Integer limit = null;
      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT amount FROM " + this.playerSellLimits + " WHERE item = " + quote(itemId) + " AND uuid = " + quote(playerId) + ";");
            if (resultSet.next()) {
               limit = resultSet.getInt("amount");
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return limit;
   }

   @Override
   public Map<String, Map<UUID, Long>> getPlayerSellLimitRestockTimes() throws SQLException {
      HashMap itemPaths = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT item,restock FROM " + this.playerSellLimits + " WHERE restock IS NOT NULL;");

            try {
               while (resultSet.next()) {
                  HashMap map = new HashMap();
                  Statement itemStatement = connection.createStatement();

                  try {
                     ResultSet itemResultSet = itemStatement.executeQuery(
                        "SELECT item,uuid,restock FROM " + this.playerSellLimits + " WHERE restock IS NOT NULL AND item = '" + resultSet.getString("item") + "';"
                     );

                     try {
                        while (itemResultSet.next()) {
                           map.put(UUID.fromString(itemResultSet.getString("uuid")), itemResultSet.getLong("restock"));
                        }
                     } catch (Throwable exception) {
                        if (itemResultSet != null) {
                           try {
                              itemResultSet.close();
                           } catch (Throwable closeException) {
                              exception.addSuppressed(closeException);
                           }
                        }

                        throw exception;
                     }

                     if (itemResultSet != null) {
                        itemResultSet.close();
                     }
                  } catch (Throwable exception) {
                     if (itemStatement != null) {
                        try {
                           itemStatement.close();
                        } catch (Throwable closeException) {
                           exception.addSuppressed(closeException);
                        }
                     }

                     throw exception;
                  }

                  if (itemStatement != null) {
                     itemStatement.close();
                  }

                  itemPaths.put(resultSet.getString("item"), map);
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return itemPaths;
   }

   @Override
   public Map<String, Integer> getPlayerSellLimits(String itemId) throws SQLException {
      HashMap map = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT uuid,amount FROM " + this.playerSellLimits + " WHERE item = " + quote(itemId) + ";");

            try {
               while (resultSet.next()) {
                  String playerUuid = resultSet.getString("uuid");
                  map.put(playerUuid, resultSet.getInt("amount"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public Map<String, Integer> getPlayerSellLimitAmounts(Collection<String> itemIds, UUID uniqueId) throws SQLException {
      HashMap map = new HashMap();
      if (itemIds.isEmpty()) {
         return map;
      } else {
         Connection connection = this.pool.getConnection();

         try {
            Statement statement = connection.createStatement();

            try {
               ResultSet resultSet = statement.executeQuery(
                  "SELECT item,amount FROM " + this.playerSellLimits + " WHERE item IN ('" + quoteList(itemIds) + "') AND uuid = " + quote(uniqueId) + ";"
               );

               try {
                  while (resultSet.next()) {
                     map.put(resultSet.getString("item"), resultSet.getInt("amount"));
                  }
               } catch (Throwable exception) {
                  if (resultSet != null) {
                     try {
                        resultSet.close();
                     } catch (Throwable closeException) {
                        exception.addSuppressed(closeException);
                     }
                  }

                  throw exception;
               }

               if (resultSet != null) {
                  resultSet.close();
               }
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }

         return map;
      }
   }

   @Override
   public Map<String, Map<UUID, Integer>> getAllPlayerSellLimits() throws SQLException {
      HashMap<String, Map<UUID, Integer>> map = new HashMap<>();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT item,uuid,amount FROM " + this.playerSellLimits + ";");

            try {
               while (resultSet.next()) {
                  map.computeIfAbsent(resultSet.getString("item"), key -> new HashMap<>()).put(UUID.fromString(resultSet.getString("uuid")), resultSet.getInt("amount"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public void setItemStockSchedulers(Map<ScheduleManager.Item, Long> stocks) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         PreparedStatement statement = connection.prepareStatement("REPLACE INTO " + this.item_stock_schedules + " VALUES(?,?,?);");

         try {
            for (Entry entry : stocks.entrySet()) {
               statement.setString(1, ((ScheduleManager.Item)entry.getKey()).getItemPath());
               statement.setInt(2, ((ScheduleManager.Item)entry.getKey()).mode);
               statement.setString(3, ((Long)entry.getValue()).toString());
               statement.execute();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public Map<ScheduleManager.Item, Long> getItemStockSchedulers() throws SQLException {
      HashMap itemIds = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.item_stock_schedules + ";");

            try {
               while (resultSet.next()) {
                  itemIds.put(new ScheduleManager.Item(resultSet.getString("item"), resultSet.getInt("mode")), Long.parseLong(resultSet.getString("restock")));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return itemIds;
   }

   @Override
   public void setSellLimitSchedulers(Map<ScheduleManager.Item, Long> limits) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         PreparedStatement statement = connection.prepareStatement("REPLACE INTO " + this.sell_limit_schedules + " VALUES(?,?,?);");

         try {
            for (Entry entry : limits.entrySet()) {
               statement.setString(1, ((ScheduleManager.Item)entry.getKey()).getItemPath());
               statement.setInt(2, ((ScheduleManager.Item)entry.getKey()).mode);
               statement.setString(3, ((Long)entry.getValue()).toString());
               statement.execute();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   @Override
   public Map<ScheduleManager.Item, Long> getSellLimitSchedulers() throws SQLException {
      HashMap map = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.sell_limit_schedules + ";");

            try {
               while (resultSet.next()) {
                  map.put(new ScheduleManager.Item(resultSet.getString("item"), resultSet.getInt("mode")), Long.parseLong(resultSet.getString("restock")));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public Map<String, Integer> getOriginalLimits() throws SQLException {
      HashMap map = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.originalLimits + ";");

            try {
               while (resultSet.next()) {
                  map.put(resultSet.getString("item"), resultSet.getInt("amount"));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   @Override
   public void setRotatingShopItems(String shopId, List<String> rotatingItemIds, long nextRotation) {
      try {
         Connection connection = this.pool.getConnection();

         try {
            PreparedStatement statement = connection.prepareStatement("REPLACE INTO " + this.rotating_shop_sync + " VALUES(?,?,?);");

            try {
               statement.setString(1, shopId);
               statement.setString(2, String.join(",", rotatingItemIds));
               statement.setLong(3, nextRotation);
               statement.execute();
            } catch (Throwable exception) {
               if (statement != null) {
                  try {
                     statement.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public boolean acquireCronLease(String owner, long now, long expires) throws SQLException {
      try (Connection connection = this.pool.getConnection()) {
         try (PreparedStatement insert = connection.prepareStatement("INSERT IGNORE INTO " + this.cron_leader + " (id,owner,expires) VALUES(1,?,?);")) {
            insert.setString(1, owner);
            insert.setLong(2, expires);
            if (insert.executeUpdate() == 1) {
               return true;
            }
         }

         try (PreparedStatement update = connection.prepareStatement("UPDATE " + this.cron_leader + " SET owner=?,expires=? WHERE id=1 AND (expires<? OR owner=?);")) {
            update.setString(1, owner);
            update.setLong(2, expires);
            update.setLong(3, now);
            update.setString(4, owner);
            return update.executeUpdate() == 1;
         }
      }
   }

   @Override
   public boolean renewCronLease(String owner, long expires) throws SQLException {
      try (Connection connection = this.pool.getConnection()) {
         try (PreparedStatement statement = connection.prepareStatement("UPDATE " + this.cron_leader + " SET expires=? WHERE id=1 AND owner=?;")) {
            statement.setLong(1, expires);
            statement.setString(2, owner);
            return statement.executeUpdate() == 1;
         }
      }
   }

   @Override
   public void releaseCronLease(String owner) throws SQLException {
      try (Connection connection = this.pool.getConnection()) {
         try (PreparedStatement statement = connection.prepareStatement("UPDATE " + this.cron_leader + " SET expires=0 WHERE id=1 AND owner=?;")) {
            statement.setString(1, owner);
            statement.executeUpdate();
         }
      }
   }

   @Override
   public SimplePair<List<String>, Long> getRotatingShopItems(String shopId) throws SQLException {
      Connection connection = this.pool.getConnection();

      SimplePair simplePair;
      label100: {
         try {
            PreparedStatement statement;
            label102: {
               statement = connection.prepareStatement("SELECT items,nextRotation FROM " + this.rotating_shop_sync + " WHERE shop = ?;");

               try {
                  statement.setString(1, shopId);
                  ResultSet resultSet = statement.executeQuery();

                  label85: {
                     try {
                        if (!resultSet.next()) {
                           simplePair = null;
                           break label85;
                        }

                        simplePair = new SimplePair<>(Arrays.asList(resultSet.getString("items").split(",")), resultSet.getLong("nextRotation"));
                     } catch (Throwable exception) {
                        if (resultSet != null) {
                           try {
                              resultSet.close();
                           } catch (Throwable closeException) {
                              exception.addSuppressed(closeException);
                           }
                        }

                        throw exception;
                     }

                     if (resultSet != null) {
                        resultSet.close();
                     }
                     break label102;
                  }

                  if (resultSet != null) {
                     resultSet.close();
                  }
               } catch (Throwable exception) {
                  if (statement != null) {
                     try {
                        statement.close();
                     } catch (Throwable closeException) {
                        exception.addSuppressed(closeException);
                     }
                  }

                  throw exception;
               }

               if (statement != null) {
                  statement.close();
               }
               break label100;
            }

            if (statement != null) {
               statement.close();
            }
         } catch (Throwable exception) {
            if (connection != null) {
               try {
                  connection.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (connection != null) {
            connection.close();
         }

         return simplePair;
      }

      if (connection != null) {
         connection.close();
      }

      return simplePair;
   }

   private Map<String, SimplePair<Integer, Long>> getGlobalSellLimits() throws SQLException {
      HashMap map = new HashMap();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.sellLimits + ";");

            try {
               while (resultSet.next()) {
                  map.put(resultSet.getString("item"), new SimplePair<>(resultSet.getInt("amount"), resultSet.getLong("restock")));
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   private void setGlobalLimit(String itemId, SimplePair<Integer, Long> simplePair) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            statement.executeUpdate("REPLACE INTO " + this.sellLimits + " VALUES(" + quote(itemId) + ", " + simplePair.key + ", " + simplePair.value + ");");
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }

   private Map<String, Map<String, SimplePair<Integer, Long>>> getPlayerSellLimits() throws SQLException {
      HashMap<String, Map<String, SimplePair<Integer, Long>>> map = new HashMap<>();
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            ResultSet resultSet = statement.executeQuery("SELECT * FROM " + this.playerSellLimits + ";");

            try {
               while (resultSet.next()) {
                  String itemId = resultSet.getString("item");
                  Map<String, SimplePair<Integer, Long>> orDefault = map.getOrDefault(itemId, new HashMap<>());
                  orDefault.put(resultSet.getString("uuid"), new SimplePair<>(resultSet.getInt("amount"), resultSet.getLong("restock")));
                  map.put(itemId, orDefault);
               }
            } catch (Throwable exception) {
               if (resultSet != null) {
                  try {
                     resultSet.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (resultSet != null) {
               resultSet.close();
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }

      return map;
   }

   private void setPlayerLimit(String itemId, Map<String, SimplePair<Integer, Long>> map) throws SQLException {
      Connection connection = this.pool.getConnection();

      try {
         Statement statement = connection.createStatement();

         try {
            for (Entry entry : map.entrySet()) {
               statement.executeUpdate(
                  "REPLACE INTO "
                     + this.playerSellLimits
                     + " VALUES('"
                     + itemId
                     + "', '"
                     + (String)entry.getKey()
                     + "', "
                     + ((SimplePair)entry.getValue()).key
                     + ", "
                     + ((SimplePair)entry.getValue()).value
                     + ");"
               );
            }
         } catch (Throwable exception) {
            if (statement != null) {
               try {
                  statement.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }
            }

            throw exception;
         }

         if (statement != null) {
            statement.close();
         }
      } catch (Throwable exception) {
         if (connection != null) {
            try {
               connection.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (connection != null) {
         connection.close();
      }
   }
}
