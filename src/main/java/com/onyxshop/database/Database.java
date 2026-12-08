package com.onyxshop.database;

import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.onyxshop.database.queries.Query;
import com.onyxshop.objects.PlayerPriceModifier;
import com.onyxshop.objects.TransactionEntry;
import com.onyxshop.providers.ScheduleManager;
import com.onyxshop.util.SimplePair;

/**
 * Storage contract behind the shop caches. Three dialects implement it: {@code SQLite} (single
 * connection, synchronous), and the pooled {@code MySQL}/{@code PostgreSQL} variants, which differ
 * in upsert and cleanup SQL. Implementations are called from both the server thread and async
 * tasks; the caches, not this interface, are authoritative for reads.
 */
public interface Database {
   boolean connect();

   void closeConnection();

   PlayerPriceModifier loadPlayerPriceModifiers(UUID playerId) throws SQLException;

   void savePlayerPriceModifiers(UUID playerId, PlayerPriceModifier playerPriceModifier) throws SQLException;

   /** Deletes stock rows whose owner was last seen before {@code now - expiryMillis}; returns the row count. */
   int removeExpiredPlayerData(long expiryMillis) throws SQLException;

   /**
    * Returns item paths that no longer exist in the shop configs, grouped as
    * {@code section -> itemPath -> tables} so the caller can delete only the stale rows.
    */
   Map<String, Map<String, Set<String>>> getExpiredItemData() throws SQLException;

   /** Deletes exactly the rows described by {@link #getExpiredItemData()}. */
   void removeExpiredItemData(Map<String, Map<String, Set<String>>> expiredItemData) throws SQLException;

   int getOriginalStock(String itemId);

   void setOriginalStock(String itemId, int stock);

   void setItemStock(String itemId, int stock);

   void setItemStock(Map<String, Integer> stocks) throws SQLException;

   void setItemRestockTimes(Map<String, Long> restockTimes) throws SQLException;

   Integer getItemStock(String itemId) throws SQLException;

   Map<String, Long> getItemRestockTime() throws SQLException;

   void setPlayerStockAmount(UUID playerId, String itemId, Integer amount);

   void setPlayerStockAmount(String playerName, Integer stock);

   void setPlayerStock(Map<String, Map<UUID, Integer>> map) throws SQLException;

   void setPlayerRestockTimes(Map<String, Map<UUID, Long>> map) throws SQLException;

   Integer getPlayerStockAmount(UUID playerId, String itemId) throws SQLException;

   Map<String, Map<UUID, Long>> getPlayerRestockTimes() throws SQLException;

   Map<String, Integer> getPlayersStock(String itemId) throws SQLException;

   void setItemStockSchedulers(Map<ScheduleManager.Item, Long> stocks) throws SQLException;

   Map<ScheduleManager.Item, Long> getItemStockSchedulers() throws SQLException;

   Map<String, Integer> getOriginalStocks() throws SQLException;

   Map<String, Integer> getItemStocks(Collection<String> itemIds) throws SQLException;

   Map<String, Integer> getPlayerStockAmounts(Collection<String> playerNames, UUID uniqueId) throws SQLException;

   Map<String, Integer> getAllItemStocks() throws SQLException;

   Map<String, Map<UUID, Integer>> getAllPlayerStocks() throws SQLException;

   Map<String, Integer> loadDynamicPricingStock() throws SQLException;

   Integer getDynamicStock(String itemId);

   Map<String, Integer> loadDynamicMaxStocks() throws SQLException;

   void setDynamicMaxStock(String itemId, int maxStock);

   void setDynamicStock(String itemId, int stock);

   void saveDynamicStock(Map<String, Integer> stocks);

   /** Drops and recreates the dynamic-pricing tables; returns whether the reset completed. */
   boolean resetDynamicPricing();

   Map<String, Integer> getDynamicStocks(Collection<String> itemIds) throws SQLException;

   int getOriginalLimit(String itemId);

   void setOriginalLimit(String itemId, int limit);

   void setSellLimit(String itemId, int limit);

   void setSellLimit(Map<String, Integer> limits) throws SQLException;

   void setSellLimitRestockTimes(Map<String, Long> limits) throws SQLException;

   Integer getSellLimit(String itemId) throws SQLException;

   Map<String, Long> getSellLimitRestockTimes() throws SQLException;

   void setPlayerSellLimit(UUID playerId, String itemId, Integer limit);

   void setPlayerSellLimit(String playerName, Integer limit);

   void setPlayerSellLimit(Map<String, Map<UUID, Integer>> map) throws SQLException;

   void setPlayerSellLimitRestockTimes(Map<String, Map<UUID, Long>> map) throws SQLException;

   Integer getPlayerSellLimit(UUID playerId, String itemId) throws SQLException;

   Map<String, Map<UUID, Long>> getPlayerSellLimitRestockTimes() throws SQLException;

   Map<String, Integer> getPlayerSellLimits(String playerName) throws SQLException;

   void setSellLimitSchedulers(Map<ScheduleManager.Item, Long> limits) throws SQLException;

   Map<ScheduleManager.Item, Long> getSellLimitSchedulers() throws SQLException;

   /**
    * Claims the cluster-wide cron leader lease for {@code owner} until {@code expires} (epoch
    * millis) when it is free, already expired, or still held by {@code owner}. Returns whether the
    * lease is now held.
    */
   boolean acquireCronLease(String owner, long now, long expires) throws SQLException;

   /** Extends the lease held by {@code owner} to {@code expires}; returns whether it was still held. */
   boolean renewCronLease(String owner, long expires) throws SQLException;

   /** Gives up the lease held by {@code owner} so another server can take over immediately. */
   void releaseCronLease(String owner) throws SQLException;

   Map<String, Integer> getOriginalLimits() throws SQLException;

   /** Loads transactions with {@code from <= date <= to} (epoch millis). */
   List<TransactionEntry> loadTransactions(long from, long to) throws SQLException;

   /** Deletes transaction rows older than {@code olderThan} (epoch millis); returns the row count. */
   int removeExpiredTransactions(long olderThan) throws SQLException;

   Map<String, Integer> getSellLimits(Collection<String> itemIds) throws SQLException;

   Map<String, Integer> getPlayerSellLimitAmounts(Collection<String> playerNames, UUID uniqueId) throws SQLException;

   Map<String, Integer> getAllSellLimits() throws SQLException;

   Map<String, Map<UUID, Integer>> getAllPlayerSellLimits() throws SQLException;

   /**
    * Applies queued statements synchronously in one go. Used by the shutdown/flush path; normal
    * writes go through {@link SQLBatchQueue} so no server-thread caller waits on the database.
    */
   void executeBatch(SQLBatch.Type type, Set<Query> queries) throws SQLException;

   void executeQuery(SQLBatch.Type type, Query... queries);

   void setRotatingShopItems(String shopId, List<String> itemIds, long nextRotation);

   SimplePair<List<String>, Long> getRotatingShopItems(String shopId) throws SQLException;
}
