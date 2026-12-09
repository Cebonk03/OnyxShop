package com.onyxshop.database.types;

import com.google.gson.Gson;
import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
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
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.PlayerPriceModifier;
import com.onyxshop.objects.TransactionEntry;
import com.onyxshop.providers.ScheduleManager;
import com.onyxshop.util.SimplePair;
import org.bukkit.Bukkit;

/**
 * SQLite {@link Database} using a single shared JDBC connection. Methods are synchronized because
 * the connection is not thread-safe; callers are expected to route writes through the batch queue
 * so the server thread does not block on file I/O.
 */
public class SQLite implements Database {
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
   private Connection conn;

   public SQLite() {
   }

   @Override
   public synchronized boolean connect() {
      try {
         Class.forName("org.sqlite.JDBC");
         this.conn = DriverManager.getConnection("jdbc:sqlite:" + OnyxShop.getInstance().getDataFolder() + File.separator + "database.db");
         this.createTables();
         return true;
      } catch (Exception exception) {
         SendMessage.errorMessage(Lang.ERROR_OCCURRED_WHILE_CONNECTING_TO_DATABASE.get());
         exception.printStackTrace();
         return false;
      }
   }

   @Override
   public synchronized int removeExpiredPlayerData(long expiryMillis) throws SQLException {
      HashSet<String> expiredPlayers = new HashSet<>();
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT DISTINCT uuid FROM playerstock;");
      int retainedPlayers = 0;
      long time = new Date().getTime() - expiryMillis;
      SendMessage.logDebugMessage("Checking " + resultSet.getFetchSize() + " player stock entries...");

      while (resultSet.next()) {
         String playerUuid = resultSet.getString("uuid");
         if (Bukkit.getOfflinePlayer(UUID.fromString(playerUuid)).getLastPlayed() < time) {
            expiredPlayers.add(playerUuid);
         } else {
            retainedPlayers++;
         }
      }

      resultSet = statement.executeQuery("SELECT DISTINCT uuid FROM playerSellLimits;");
      SendMessage.logDebugMessage("Checking " + resultSet.getFetchSize() + " player sell limit entries...");

      while (resultSet.next()) {
         String playerUuid = resultSet.getString("uuid");
         if (Bukkit.getOfflinePlayer(UUID.fromString(playerUuid)).getLastPlayed() < time) {
            expiredPlayers.add(playerUuid);
         } else {
            retainedPlayers++;
         }
      }

      SendMessage.logDebugMessage("Found recent database entries for " + retainedPlayers + " players, skipping...");
      SendMessage.logDebugMessage("Deleting expired entries...");
      statement = this.conn.createStatement();

      for (String playerId : expiredPlayers) {
         statement.executeUpdate("DELETE FROM playerstock WHERE uuid = " + quote(playerId) + ";");
         statement.executeUpdate("DELETE FROM playerSellLimits WHERE uuid = " + quote(playerId) + ";");
      }

      SendMessage.logDebugMessage("Deleted " + expiredPlayers.size() + " expired unique player entries from database, vacuuming...");
      statement = this.conn.createStatement();
      statement.execute("VACUUM");
      SendMessage.logDebugMessage("Vacuum completed");
      resultSet.close();
      statement.close();
      return expiredPlayers.size();
   }

   @Override
   public synchronized Map<String, Map<String, Set<String>>> getExpiredItemData() throws SQLException {
      Statement statement = this.conn.createStatement();
      SendMessage.logDebugMessage("Retrieving item indexes from database...");
      HashMap<String, Set<String>> map = new HashMap<>();

      for (String table : new String[]{
         "dynamicStock",
         "maxStocks",
         "original_stocks",
         "playerstock",
         "itemstock",
         "item_stock_schedules",
         "original_limits",
         "playerSellLimits",
         "sellLimits",
         "sell_limit_schedules"
      }) {
         ResultSet resultSet = statement.executeQuery("SELECT DISTINCT item FROM " + table + ";");

         while (resultSet.next()) {
            map.computeIfAbsent(resultSet.getString("item"), key -> new HashSet<>()).add(table);
         }
      }

      HashMap<String, Map<String, Set<String>>> expiredBySection = new HashMap<>();

      for (Entry<String, Set<String>> entry : map.entrySet()) {
         expiredBySection.computeIfAbsent(entry.getKey().split("\\.")[0], key -> new HashMap<>())
            .put(entry.getKey().split("\\.", 2)[1], entry.getValue());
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
   public synchronized void removeExpiredItemData(Map<String, Map<String, Set<String>>> map) throws SQLException {
      SendMessage.logDebugMessage("Removing loaded expired item data from database...");
      Statement statement = this.conn.createStatement();

      for (String itemId : map.keySet()) {
         List<String> configuredItemIds = new ArrayList<>();
         if (ConfigManager.getShops().contains(itemId)) {
            configuredItemIds = OnyxShop.getInstance().getConfigManager().getItemsRaw(itemId);
         }

         for (Entry<String, Set<String>> entry : map.get(itemId).entrySet()) {
            if (!configuredItemIds.contains(entry.getKey())) {
               SendMessage.logDebugMessage(
                  "Removing data for item '"
                     + itemId
                     + "."
                     + (String)entry.getKey()
                     + "' from "
                     + Arrays.toString(((Set)entry.getValue()).toArray())
                     + " tables..."
               );

               for (String tableName : entry.getValue()) {
                  statement.executeUpdate("DELETE FROM " + tableName + " WHERE item = " + quote(itemId + "." + (String)entry.getKey()) + ";");
               }
            }
         }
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
      SendMessage.logDebugMessage("Resizing file...");
      statement = this.conn.createStatement();
      statement.execute("VACUUM");
      statement.close();
      SendMessage.logDebugMessage("Vacuum completed, database successfully cleaned from expired item entries");
   }

   @Override
   public synchronized void closeConnection() {
      try {
         this.conn.close();
      } catch (SQLException exception) {
         SendMessage.errorMessage("A error occurred while closing the connection with the database");
         exception.printStackTrace();
      }
   }

   private synchronized void createTables() {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("CREATE TABLE IF NOT EXISTS dynamicStock (item TEXT NOT NULL UNIQUE,stock INTEGER NOT NULL);");
         statement.executeUpdate("CREATE TABLE IF NOT EXISTS maxStocks (item TEXT NOT NULL UNIQUE,maxStock INTEGER NOT NULL);");
         statement.executeUpdate("CREATE TABLE IF NOT EXISTS original_stocks (item TEXT NOT NULL UNIQUE,amount INTEGER NOT NULL);");
         statement.executeUpdate(
            "CREATE TABLE IF NOT EXISTS playerstock (item TEXT NOT NULL,uuid TEXT NOT NULL,amount INTEGER NOT NULL,restock TEXT,UNIQUE(item,uuid));"
         );
         statement.executeUpdate("CREATE TABLE IF NOT EXISTS itemstock (item TEXT NOT NULL UNIQUE,amount INTEGER NOT NULL,restock TEXT);");
         statement.executeUpdate(
            "CREATE TABLE IF NOT EXISTS item_stock_schedules(item TEXT NOT NULL,mode INTEGER NOT NULL,restock TEXT NOT NULL,UNIQUE(item,mode));"
         );
         statement.executeUpdate("CREATE TABLE IF NOT EXISTS original_limits (item TEXT NOT NULL UNIQUE,amount INTEGER NOT NULL);");
         statement.executeUpdate(
            "CREATE TABLE IF NOT EXISTS playerSellLimits (item TEXT NOT NULL,uuid TEXT NOT NULL,amount INTEGER NOT NULL,restock TEXT,UNIQUE(item,uuid));"
         );
         statement.executeUpdate("CREATE TABLE IF NOT EXISTS sellLimits (item TEXT NOT NULL UNIQUE,amount INTEGER NOT NULL,restock TEXT);");
         statement.executeUpdate(
            "CREATE TABLE IF NOT EXISTS sell_limit_schedules(item TEXT NOT NULL,mode INTEGER NOT NULL,restock TEXT NOT NULL,UNIQUE(item,mode));"
         );
         statement.executeUpdate("CREATE TABLE IF NOT EXISTS player_price_modifiers (uuid TEXT NOT NULL UNIQUE, data TEXT NOT NULL);");
         statement.executeUpdate("CREATE TABLE IF NOT EXISTS cron_leader (id INTEGER PRIMARY KEY,owner TEXT NOT NULL,expires INTEGER NOT NULL);");
         statement.executeUpdate(
               "CREATE TABLE IF NOT EXISTS transaction_log (id INTEGER PRIMARY KEY AUTOINCREMENT, date INTEGER NOT NULL, uuid TEXT NOT NULL, data TEXT NOT NULL, amount INTEGER NOT NULL, action TEXT NOT NULL, type TEXT NOT NULL, method TEXT NOT NULL);"
            );
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized Map<String, Integer> loadDynamicPricingStock() throws SQLException {
      HashMap itemIds = new HashMap();
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM dynamicStock;");

      while (resultSet.next()) {
         itemIds.put(resultSet.getString("item"), resultSet.getInt("stock"));
      }

      resultSet.close();
      statement.close();
      return itemIds;
   }

   @Override
   public synchronized Integer getDynamicStock(String itemId) {
      int stock;
      try {
         Statement statement = this.conn.createStatement();
         ResultSet resultSet = statement.executeQuery("SELECT stock FROM dynamicStock WHERE item = " + quote(itemId) + ";");
         stock = resultSet.getInt("stock");
         resultSet.close();
         statement.close();
      } catch (SQLException exception) {
         return null;
      }

      return stock;
   }

   @Override
   public synchronized Map<String, Integer> getDynamicStocks(Collection<String> itemIds) throws SQLException {
      HashMap map = new HashMap();
      if (itemIds.isEmpty()) {
         return map;
      } else {
         Statement statement = this.conn.createStatement();
         ResultSet resultSet = statement.executeQuery("SELECT item,stock FROM dynamicStock WHERE item IN ('" + String.join("','", itemIds) + "');");

         while (resultSet.next()) {
            map.put(resultSet.getString("item"), resultSet.getInt("stock"));
         }

         resultSet.close();
         statement.close();
         return map;
      }
   }

   @Override
   public synchronized Map<String, Integer> loadDynamicMaxStocks() throws SQLException {
      HashMap map = new HashMap();
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM maxStocks;");

      while (resultSet.next()) {
         map.put(resultSet.getString("item"), resultSet.getInt("maxStock"));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   @Override
   public synchronized void setDynamicMaxStock(String itemId, int maxStock) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("REPLACE INTO maxStocks VALUES(" + quote(itemId) + "," + maxStock + ");");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void saveDynamicStock(Map<String, Integer> stocks) {
      try {
         PreparedStatement statement = this.conn.prepareStatement("REPLACE INTO dynamicStock VALUES(?,?);");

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
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void setDynamicStock(String itemId, int stock) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("REPLACE INTO dynamicStock VALUES(" + quote(itemId) + "," + stock + ");");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized int getOriginalStock(String itemId) {
      try {
         Statement statement = this.conn.createStatement();
         ResultSet resultSet = statement.executeQuery("SELECT * FROM original_stocks WHERE item = " + quote(itemId) + ";");
         int amount = resultSet.getInt("amount");
         resultSet.close();
         statement.close();
         return amount;
      } catch (SQLException exception) {
         return 0;
      }
   }

   @Override
   public synchronized void setOriginalStock(String itemId, int stock) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("REPLACE INTO original_stocks VALUES(" + quote(itemId) + "," + stock + ");");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void setItemStock(String itemId, int stock) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("REPLACE INTO itemstock(item, amount) VALUES(" + quote(itemId) + ", '" + stock + "');");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void setItemStock(Map<String, Integer> stocks) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (String itemId : stocks.keySet()) {
         statement.executeUpdate("REPLACE INTO itemstock(item, amount) VALUES(" + quote(itemId) + ", " + stocks.get(itemId) + ");");
      }

      statement.close();
   }

   @Override
   public synchronized void setItemRestockTimes(Map<String, Long> restockTimes) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (String itemId : restockTimes.keySet()) {
         statement.executeUpdate("REPLACE INTO itemstock VALUES(" + quote(itemId) + ", 0, '" + restockTimes.get(itemId) + "');");
      }

      statement.close();
   }

   @Override
   public synchronized Integer getItemStock(String itemId) throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT amount FROM itemstock WHERE item = " + quote(itemId) + ";");
      if (!resultSet.next()) {
         resultSet.close();
         statement.close();
         return null;
      } else {
         int stock = resultSet.getInt("amount");
         resultSet.close();
         statement.close();
         return stock;
      }
   }

   @Override
   public synchronized Map<String, Integer> getItemStocks(Collection<String> itemIds) throws SQLException {
      HashMap map = new HashMap();
      if (itemIds.isEmpty()) {
         return map;
      } else {
         Statement statement = this.conn.createStatement();
         ResultSet resultSet = statement.executeQuery("SELECT item,amount FROM itemstock WHERE item IN ('" + quoteList(itemIds) + "');");

         while (resultSet.next()) {
            map.put(resultSet.getString("item"), resultSet.getInt("amount"));
         }

         resultSet.close();
         statement.close();
         return map;
      }
   }

   @Override
   public synchronized Map<String, Integer> getAllItemStocks() throws SQLException {
      HashMap itemIds = new HashMap();
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT item,amount FROM itemstock;");

      while (resultSet.next()) {
         itemIds.put(resultSet.getString("item"), resultSet.getInt("amount"));
      }

      resultSet.close();
      statement.close();
      return itemIds;
   }

   @Override
   public synchronized Map<String, Integer> getOriginalStocks() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM original_stocks;");
      HashMap map = new HashMap();

      while (resultSet.next()) {
         map.put(resultSet.getString("item"), resultSet.getInt("amount"));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   private synchronized void setOriginalStocks(Map<String, Integer> map) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (Entry entry : map.entrySet()) {
         statement.executeUpdate("REPLACE INTO original_stocks VALUES('" + (String)entry.getKey() + "', " + entry.getValue() + ");");
      }

      statement.close();
   }

   private synchronized Map<String, SimplePair<Integer, Long>> getGlobalStock() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM itemstock;");
      HashMap itemIds = new HashMap();

      while (resultSet.next()) {
         itemIds.put(resultSet.getString("item"), new SimplePair<>(resultSet.getInt("amount"), resultSet.getLong("restock")));
      }

      resultSet.close();
      statement.close();
      return itemIds;
   }

   private synchronized void setGlobalStock(String itemId, SimplePair<Integer, Long> simplePair) throws SQLException {
      Statement statement = this.conn.createStatement();
      statement.executeUpdate("REPLACE INTO itemstock VALUES(" + quote(itemId) + ", " + simplePair.key + ", " + simplePair.value + ");");
      statement.close();
   }

   private synchronized Map<String, Map<String, SimplePair<Integer, Long>>> getPlayerStock() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM playerstock;");
      HashMap<String, Map<String, SimplePair<Integer, Long>>> map = new HashMap<>();

      while (resultSet.next()) {
         String itemId = resultSet.getString("item");
         Map<String, SimplePair<Integer, Long>> orDefault = map.getOrDefault(itemId, new HashMap<>());
         orDefault.put(resultSet.getString("uuid"), new SimplePair<>(resultSet.getInt("amount"), resultSet.getLong("restock")));
         map.put(itemId, orDefault);
      }

      resultSet.close();
      statement.close();
      return map;
   }

   private synchronized void setPlayerStock(String itemId, Map<String, SimplePair<Integer, Long>> map) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (Entry entry : map.entrySet()) {
         statement.executeUpdate(
            "REPLACE INTO playerstock VALUES('"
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

      statement.close();
   }

   @Override
   public synchronized void executeQuery(SQLBatch.Type type, Query... types) {
      try {
         for (Query query : types) {
            try (PreparedStatement statement = prepare(this.conn, query.format(this.getTable(type, query)), query.getValues())) {
               statement.executeUpdate();
            }
         }
      } catch (SQLException exception) {
         SendMessage.errorMessage("SQLite query batch failed: " + exception.getMessage());
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void executeBatch(SQLBatch.Type type, Set<Query> queries) throws SQLException {
      // A previous batch may have died between rollback and autocommit restore. Discard that
      // abandoned transaction first, or this batch's commit would persist it as well.
      if (!this.conn.getAutoCommit()) {
         try {
            this.conn.rollback();
            this.conn.setAutoCommit(true);
         } catch (SQLException recoveryException) {
            this.reconnect();
         }
      }

      this.conn.setAutoCommit(false);
      boolean settled = false;

      try {
         for (Query query : queries) {
            try (PreparedStatement statement = prepare(this.conn, query.format(this.getTable(type, query)), query.getValues())) {
               statement.executeUpdate();
            }
         }

         this.conn.commit();
         settled = true;
      } catch (SQLException | RuntimeException exception) {
         try {
            this.conn.rollback();
            settled = true;
         } catch (SQLException rollbackException) {
            exception.addSuppressed(rollbackException);
            // Never let the retry commit a half-applied transaction, and never leave this shared
            // connection in manual-commit mode for the non-batch SQLite writes that follow.
            this.reconnect();
         }

         throw exception;
      } finally {
         if (settled) {
            try {
               this.conn.setAutoCommit(true);
            } catch (SQLException restoreException) {
               this.reconnect();
            }
         }
      }
   }

   /** Replaces the shared connection after a batch left an unrecoverable transaction behind. */
   private void reconnect() {
      try {
         if (this.conn != null) {
            this.conn.close();
         }
      } catch (SQLException ignored) {
      }

      // connect() re-creates the schema and logs its own failure; if it fails the connection
      // stays closed so later calls fail visibly instead of silently discarding writes.
      this.connect();
   }

   private static PreparedStatement prepare(Connection connection, String sql, List<Object> parameters) throws SQLException {
      PreparedStatement statement = connection.prepareStatement(sql);

      for (int index = 0; index < parameters.size(); index++) {
         statement.setObject(index + 1, parameters.get(index));
      }

      return statement;
   }

   @Override
   public synchronized List<TransactionEntry> loadTransactions(long from, long to) throws SQLException {
      ArrayList<TransactionEntry> transactions = new ArrayList<>();

      try (PreparedStatement statement = this.conn.prepareStatement(
         "SELECT date,uuid,data,amount,action,type,method FROM transaction_log WHERE date >= ? AND date <= ? ORDER BY date DESC;"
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
   public synchronized int removeExpiredTransactions(long olderThan) throws SQLException {
      try (PreparedStatement statement = this.conn.prepareStatement("DELETE FROM transaction_log WHERE date < ?;")) {
         statement.setLong(1, olderThan);
         return statement.executeUpdate();
      }
   }

   private synchronized String getTable(SQLBatch.Type type, Query query) {
      switch (type) {
         case STOCK:
            if (query instanceof ItemStockQuery
               || query instanceof GlobalRestockTimerQuery
               || query instanceof RemoveStockQuery
               || query instanceof ClearStockQuery) {
               return "itemstock";
            } else if (query instanceof PlayerStockQuery
               || query instanceof UpdatePlayerStockQuery
               || query instanceof PlayerRestockTimerQuery
               || query instanceof RemovePlayerStockQuery
               || query instanceof RemovePlayerStocksQuery
               || query instanceof ClearPlayerStockQuery) {
               return "playerstock";
            } else if (query instanceof RestockScheduleQuery) {
               return "item_stock_schedules";
            } else if (query instanceof DynamicStockQuery) {
               return "dynamicStock";
            }
         case SELL_LIMIT:
            if (query instanceof ItemStockQuery
               || query instanceof GlobalRestockTimerQuery
               || query instanceof RemoveStockQuery
               || query instanceof ClearStockQuery) {
               return "sellLimits";
            } else if (query instanceof PlayerStockQuery
               || query instanceof UpdatePlayerStockQuery
               || query instanceof PlayerRestockTimerQuery
               || query instanceof RemovePlayerStockQuery
               || query instanceof RemovePlayerStocksQuery
               || query instanceof ClearPlayerStockQuery) {
               return "playerSellLimits";
            } else if (query instanceof RestockScheduleQuery) {
               return "sell_limit_schedules";
            }
         case TRANSACTION:
            return "transaction_log";
         default:
            return null;
      }
   }

   @Override
   public synchronized PlayerPriceModifier loadPlayerPriceModifiers(UUID playerId) throws SQLException {
      PreparedStatement statement = this.conn.prepareStatement("SELECT data FROM player_price_modifiers WHERE uuid=?");

      PlayerPriceModifier playerPriceModifier;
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

      return playerPriceModifier;
   }

   @Override
   public synchronized void savePlayerPriceModifiers(UUID playerId, PlayerPriceModifier playerPriceModifier) throws SQLException {
      if (playerPriceModifier.getSectionModifiers().isEmpty() && playerPriceModifier.getItemModifiers().isEmpty()) {
         PreparedStatement statement = this.conn.prepareStatement("DELETE FROM player_price_modifiers WHERE uuid = ?;");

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
      } else {
         PreparedStatement statement = this.conn.prepareStatement("REPLACE INTO player_price_modifiers VALUES(?,?);");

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
      }
   }

   @Override
   public synchronized Map<String, Long> getItemRestockTime() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT item,restock FROM itemstock WHERE restock IS NOT NULL;");
      HashMap itemIds = new HashMap();

      while (resultSet.next()) {
         itemIds.put(resultSet.getString("item"), resultSet.getLong("restock"));
      }

      resultSet.close();
      statement.close();
      return itemIds;
   }

   @Override
   public synchronized void setPlayerStockAmount(UUID playerId, String itemId, Integer amount) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("REPLACE INTO playerstock(item,uuid,amount) VALUES(" + quote(itemId) + ", " + quote(playerId) + ", " + amount + ");");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void setPlayerStockAmount(String itemId, Integer stock) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("UPDATE playerstock SET amount = " + stock + " WHERE item = " + quote(itemId) + ";");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void setPlayerStock(Map<String, Map<UUID, Integer>> map) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (String itemId : map.keySet()) {
         Map<UUID, Integer> stocks = map.get(itemId);

         for (UUID uniqueId : stocks.keySet()) {
            statement.executeUpdate("REPLACE INTO playerstock(item,uuid,amount) VALUES(" + quote(itemId) + ", " + quote(uniqueId) + ", " + stocks.get(uniqueId) + ");");
         }
      }

      statement.close();
   }

   @Override
   public synchronized void setPlayerRestockTimes(Map<String, Map<UUID, Long>> map) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (String itemId : map.keySet()) {
         Map<UUID, Long> restockTimes = map.get(itemId);

         for (UUID uniqueId : restockTimes.keySet()) {
            statement.executeUpdate("REPLACE INTO playerstock VALUES(" + quote(itemId) + ", " + quote(uniqueId) + ", 0, '" + restockTimes.get(uniqueId) + "');");
         }
      }

      statement.close();
   }

   @Override
   public synchronized Integer getPlayerStockAmount(UUID playerId, String itemId) throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT amount FROM playerstock WHERE item = " + quote(itemId) + " AND uuid = " + quote(playerId) + ";");
      if (!resultSet.next()) {
         resultSet.close();
         statement.close();
         return null;
      } else {
         int amount = resultSet.getInt("amount");
         resultSet.close();
         statement.close();
         return amount;
      }
   }

   @Override
   public synchronized Map<String, Integer> getPlayerStockAmounts(Collection<String> itemIds, UUID uniqueId) throws SQLException {
      HashMap amounts = new HashMap();
      if (itemIds.isEmpty()) {
         return amounts;
      } else {
         Statement statement = this.conn.createStatement();
         ResultSet resultSet = statement.executeQuery("SELECT item,amount FROM playerstock WHERE item IN ('" + quoteList(itemIds) + "') AND uuid = " + quote(uniqueId) + ";");

         while (resultSet.next()) {
            amounts.put(resultSet.getString("item"), resultSet.getInt("amount"));
         }

         resultSet.close();
         statement.close();
         return amounts;
      }
   }

   @Override
   public synchronized Map<String, Map<UUID, Integer>> getAllPlayerStocks() throws SQLException {
      HashMap<String, Map<UUID, Integer>> map = new HashMap<>();
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT item,uuid,amount FROM playerstock;");

      while (resultSet.next()) {
         map.computeIfAbsent(resultSet.getString("item"), key -> new HashMap<>()).put(UUID.fromString(resultSet.getString("uuid")), resultSet.getInt("amount"));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   @Override
   public synchronized Map<String, Map<UUID, Long>> getPlayerRestockTimes() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT item,restock FROM playerstock WHERE restock IS NOT NULL;");
      HashMap<String, Map<UUID, Long>> map = new HashMap<>();

      while (resultSet.next()) {
         Statement stockStatement = this.conn.createStatement();
         ResultSet stockResults = stockStatement.executeQuery("SELECT item,uuid,restock FROM playerstock WHERE restock IS NOT NULL AND item = '" + resultSet.getString("item") + "';");
         HashMap<UUID, Long> playerStocks = new HashMap<>();

         while (stockResults.next()) {
            playerStocks.put(UUID.fromString(stockResults.getString("uuid")), stockResults.getLong("restock"));
         }

         stockResults.close();
         stockStatement.close();
         map.put(resultSet.getString("item"), playerStocks);
      }

      resultSet.close();
      statement.close();
      return map;
   }

   @Override
   public synchronized Map<String, Integer> getPlayersStock(String itemId) throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT uuid,amount FROM playerstock WHERE item = " + quote(itemId) + ";");
      HashMap map = new HashMap();

      while (resultSet.next()) {
         String playerUuid = resultSet.getString("uuid");
         map.put(playerUuid, resultSet.getInt("amount"));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   @Override
   public synchronized boolean resetDynamicPricing() {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("DROP TABLE dynamicStock;");
         statement.executeUpdate("DROP TABLE maxStocks;");
         statement.close();
         this.createTables();
         return true;
      } catch (SQLException exception) {
         SendMessage.warnMessage("Failed to delete table from database");
         exception.printStackTrace();
         return false;
      }
   }

   @Override
   public synchronized int getOriginalLimit(String itemId) {
      try {
         Statement statement = this.conn.createStatement();
         ResultSet resultSet = statement.executeQuery("SELECT * FROM original_limits WHERE item = " + quote(itemId) + ";");
         int limit = resultSet.getInt("amount");
         resultSet.close();
         statement.close();
         return limit;
      } catch (SQLException exception) {
         return 0;
      }
   }

   @Override
   public synchronized void setOriginalLimit(String itemId, int limit) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("REPLACE INTO original_limits VALUES(" + quote(itemId) + "," + limit + ");");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void setSellLimit(String itemId, int limit) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("REPLACE INTO sellLimits(item, amount) VALUES(" + quote(itemId) + ", '" + limit + "');");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void setSellLimit(Map<String, Integer> limits) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (String key : limits.keySet()) {
         statement.executeUpdate("REPLACE INTO sellLimits(item, amount) VALUES('" + key + "', " + limits.get(key) + ");");
      }

      statement.close();
   }

   @Override
   public synchronized void setSellLimitRestockTimes(Map<String, Long> limits) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (String key : limits.keySet()) {
         statement.executeUpdate("REPLACE INTO sellLimits VALUES('" + key + "', 0, '" + limits.get(key) + "');");
      }

      statement.close();
   }

   @Override
   public synchronized Integer getSellLimit(String itemId) throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT amount FROM sellLimits WHERE item = " + quote(itemId) + ";");
      if (!resultSet.next()) {
         resultSet.close();
         statement.close();
         return null;
      } else {
         int limit = resultSet.getInt("amount");
         resultSet.close();
         statement.close();
         return limit;
      }
   }

   @Override
   public synchronized Map<String, Integer> getSellLimits(Collection<String> itemIds) throws SQLException {
      HashMap map = new HashMap();
      if (itemIds.isEmpty()) {
         return map;
      } else {
         Statement statement = this.conn.createStatement();
         ResultSet resultSet = statement.executeQuery("SELECT item,amount FROM sellLimits WHERE item IN ('" + String.join("','", itemIds) + "');");

         while (resultSet.next()) {
            map.put(resultSet.getString("item"), resultSet.getInt("amount"));
         }

         resultSet.close();
         statement.close();
         return map;
      }
   }

   @Override
   public synchronized Map<String, Integer> getAllSellLimits() throws SQLException {
      HashMap map = new HashMap();
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT item,amount FROM sellLimits;");

      while (resultSet.next()) {
         map.put(resultSet.getString("item"), resultSet.getInt("amount"));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   @Override
   public synchronized Map<String, Long> getSellLimitRestockTimes() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT item,restock FROM sellLimits WHERE restock IS NOT NULL;");
      HashMap map = new HashMap();

      while (resultSet.next()) {
         map.put(resultSet.getString("item"), resultSet.getLong("restock"));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   @Override
   public synchronized void setPlayerSellLimit(UUID playerId, String itemId, Integer limit) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("REPLACE INTO playerSellLimits(item,uuid,amount) VALUES(" + quote(itemId) + ", " + quote(playerId) + ", " + limit + ");");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void setPlayerSellLimit(String itemId, Integer limit) {
      try {
         Statement statement = this.conn.createStatement();
         statement.executeUpdate("UPDATE playerSellLimits SET amount = " + limit + " WHERE item = " + quote(itemId) + ";");
         statement.close();
      } catch (SQLException exception) {
         exception.printStackTrace();
      }
   }

   @Override
   public synchronized void setPlayerSellLimit(Map<String, Map<UUID, Integer>> map) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (String itemId : map.keySet()) {
         Map<UUID, Integer> limits = map.get(itemId);

         for (UUID uniqueId : limits.keySet()) {
            statement.executeUpdate("REPLACE INTO playerSellLimits(item,uuid,amount) VALUES(" + quote(itemId) + ", " + quote(uniqueId) + ", " + limits.get(uniqueId) + ");");
         }
      }

      statement.close();
   }

   @Override
   public synchronized void setPlayerSellLimitRestockTimes(Map<String, Map<UUID, Long>> map) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (String itemId : map.keySet()) {
         Map<UUID, Long> limits = map.get(itemId);

         for (UUID uniqueId : limits.keySet()) {
            statement.executeUpdate("REPLACE INTO playerSellLimits VALUES(" + quote(itemId) + ", " + quote(uniqueId) + ", 0, '" + limits.get(uniqueId) + "');");
         }
      }

      statement.close();
   }

   @Override
   public synchronized Integer getPlayerSellLimit(UUID playerId, String itemId) throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT amount FROM playerSellLimits WHERE item = " + quote(itemId) + " AND uuid = " + quote(playerId) + ";");
      if (!resultSet.next()) {
         resultSet.close();
         statement.close();
         return null;
      } else {
         int limit = resultSet.getInt("amount");
         resultSet.close();
         statement.close();
         return limit;
      }
   }

   @Override
   public synchronized Map<String, Integer> getPlayerSellLimitAmounts(Collection<String> itemIds, UUID uniqueId) throws SQLException {
      HashMap map = new HashMap();
      if (itemIds.isEmpty()) {
         return map;
      } else {
         Statement statement = this.conn.createStatement();
         ResultSet resultSet = statement.executeQuery(
            "SELECT item,amount FROM playerSellLimits WHERE item IN ('" + quoteList(itemIds) + "') AND uuid = " + quote(uniqueId) + ";"
         );

         while (resultSet.next()) {
            map.put(resultSet.getString("item"), resultSet.getInt("amount"));
         }

         resultSet.close();
         statement.close();
         return map;
      }
   }

   @Override
   public synchronized Map<String, Map<UUID, Long>> getPlayerSellLimitRestockTimes() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT item,restock FROM playerSellLimits WHERE restock IS NOT NULL;");
      HashMap itemPaths = new HashMap();

      while (resultSet.next()) {
         Statement stockStatement = this.conn.createStatement();
         ResultSet stockResults = stockStatement.executeQuery(
            "SELECT item,uuid,restock FROM playerSellLimits WHERE restock IS NOT NULL AND item = '" + resultSet.getString("item") + "';"
         );
         HashMap map = new HashMap();

         while (stockResults.next()) {
            map.put(UUID.fromString(stockResults.getString("uuid")), stockResults.getLong("restock"));
         }

         stockResults.close();
         stockStatement.close();
         itemPaths.put(resultSet.getString("item"), map);
      }

      resultSet.close();
      statement.close();
      return itemPaths;
   }

   @Override
   public synchronized Map<String, Integer> getPlayerSellLimits(String itemId) throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT uuid,amount FROM playerSellLimits WHERE item = " + quote(itemId) + ";");
      HashMap map = new HashMap();

      while (resultSet.next()) {
         String playerUuid = resultSet.getString("uuid");
         map.put(playerUuid, resultSet.getInt("amount"));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   @Override
   public synchronized Map<String, Map<UUID, Integer>> getAllPlayerSellLimits() throws SQLException {
      HashMap<String, Map<UUID, Integer>> map = new HashMap<>();
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT item,uuid,amount FROM playerSellLimits;");

      while (resultSet.next()) {
         map.computeIfAbsent(resultSet.getString("item"), key -> new HashMap<>()).put(UUID.fromString(resultSet.getString("uuid")), resultSet.getInt("amount"));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   @Override
   public synchronized void setItemStockSchedulers(Map<ScheduleManager.Item, Long> stocks) throws SQLException {
      PreparedStatement statement = this.conn.prepareStatement("REPLACE INTO item_stock_schedules VALUES(?,?,?);");

      for (Entry entry : stocks.entrySet()) {
         statement.setString(1, ((ScheduleManager.Item)entry.getKey()).getItemPath());
         statement.setInt(2, ((ScheduleManager.Item)entry.getKey()).mode);
         statement.setString(3, ((Long)entry.getValue()).toString());
         statement.execute();
      }
   }

   @Override
   public synchronized Map<ScheduleManager.Item, Long> getItemStockSchedulers() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM item_stock_schedules;");
      HashMap itemIds = new HashMap();

      while (resultSet.next()) {
         itemIds.put(new ScheduleManager.Item(resultSet.getString("item"), resultSet.getInt("mode")), Long.parseLong(resultSet.getString("restock")));
      }

      resultSet.close();
      statement.close();
      return itemIds;
   }

   @Override
   public synchronized void setSellLimitSchedulers(Map<ScheduleManager.Item, Long> limits) throws SQLException {
      PreparedStatement statement = this.conn.prepareStatement("REPLACE INTO sell_limit_schedules VALUES(?,?,?);");

      for (Entry entry : limits.entrySet()) {
         statement.setString(1, ((ScheduleManager.Item)entry.getKey()).getItemPath());
         statement.setInt(2, ((ScheduleManager.Item)entry.getKey()).mode);
         statement.setString(3, ((Long)entry.getValue()).toString());
         statement.execute();
      }
   }

   @Override
   public synchronized Map<ScheduleManager.Item, Long> getSellLimitSchedulers() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM sell_limit_schedules;");
      HashMap map = new HashMap();

      while (resultSet.next()) {
         map.put(new ScheduleManager.Item(resultSet.getString("item"), resultSet.getInt("mode")), Long.parseLong(resultSet.getString("restock")));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   @Override
   public synchronized Map<String, Integer> getOriginalLimits() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM original_limits;");
      HashMap map = new HashMap();

      while (resultSet.next()) {
         map.put(resultSet.getString("item"), resultSet.getInt("amount"));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   private synchronized Map<String, SimplePair<Integer, Long>> getGlobalSellLimits() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM sellLimits;");
      HashMap map = new HashMap();

      while (resultSet.next()) {
         map.put(resultSet.getString("item"), new SimplePair<>(resultSet.getInt("amount"), resultSet.getLong("restock")));
      }

      resultSet.close();
      statement.close();
      return map;
   }

   private synchronized void setGlobalLimit(String itemId, SimplePair<Integer, Long> simplePair) throws SQLException {
      Statement statement = this.conn.createStatement();
      statement.executeUpdate("REPLACE INTO sellLimits VALUES(" + quote(itemId) + ", " + simplePair.key + ", " + simplePair.value + ");");
      statement.close();
   }

   private synchronized Map<String, Map<String, SimplePair<Integer, Long>>> getPlayerSellLimits() throws SQLException {
      Statement statement = this.conn.createStatement();
      ResultSet resultSet = statement.executeQuery("SELECT * FROM playerSellLimits;");
      HashMap<String, Map<String, SimplePair<Integer, Long>>> map = new HashMap<>();

      while (resultSet.next()) {
         String itemId = resultSet.getString("item");
         Map<String, SimplePair<Integer, Long>> orDefault = map.getOrDefault(itemId, new HashMap<>());
         orDefault.put(resultSet.getString("uuid"), new SimplePair<>(resultSet.getInt("amount"), resultSet.getLong("restock")));
         map.put(itemId, orDefault);
      }

      resultSet.close();
      statement.close();
      return map;
   }

   private synchronized void setPlayerLimit(String itemId, Map<String, SimplePair<Integer, Long>> map) throws SQLException {
      Statement statement = this.conn.createStatement();

      for (Entry entry : map.entrySet()) {
         statement.executeUpdate(
            "REPLACE INTO playerSellLimits VALUES('"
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

      statement.close();
   }

   @Override
   public synchronized void setRotatingShopItems(String shopId, List<String> rotatingItemIds, long nextRotation) {
   }

   @Override
   public synchronized SimplePair<List<String>, Long> getRotatingShopItems(String shopId) {
      return null;
   }

   @Override
   public synchronized boolean acquireCronLease(String owner, long now, long expires) throws SQLException {
      PreparedStatement insert = this.conn.prepareStatement("INSERT OR IGNORE INTO cron_leader (id,owner,expires) VALUES(1,?,?);");

      boolean granted;
      try {
         insert.setString(1, owner);
         insert.setLong(2, expires);
         granted = insert.executeUpdate() == 1;
      } finally {
         insert.close();
      }

      if (granted) {
         return true;
      }

      PreparedStatement update = this.conn.prepareStatement("UPDATE cron_leader SET owner=?,expires=? WHERE id=1 AND (expires<? OR owner=?);");

      try {
         update.setString(1, owner);
         update.setLong(2, expires);
         update.setLong(3, now);
         update.setString(4, owner);
         return update.executeUpdate() == 1;
      } finally {
         update.close();
      }
   }

   @Override
   public synchronized boolean renewCronLease(String owner, long expires) throws SQLException {
      PreparedStatement statement = this.conn.prepareStatement("UPDATE cron_leader SET expires=? WHERE id=1 AND owner=?;");

      try {
         statement.setLong(1, expires);
         statement.setString(2, owner);
         return statement.executeUpdate() == 1;
      } finally {
         statement.close();
      }
   }

   @Override
   public synchronized void releaseCronLease(String owner) throws SQLException {
      PreparedStatement statement = this.conn.prepareStatement("UPDATE cron_leader SET expires=0 WHERE id=1 AND owner=?;");

      try {
         statement.setString(1, owner);
         statement.executeUpdate();
      } finally {
         statement.close();
      }
   }
}
