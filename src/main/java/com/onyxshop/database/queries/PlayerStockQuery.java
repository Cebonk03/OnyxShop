package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

/** Upserts a player stock amount for a single shop item. */
public class PlayerStockQuery implements Query {
   private final String itemPath;
   private final String playerUUID;
   private final int amount;

   public PlayerStockQuery(String itemId, String playerId, int amount) {
      this.itemPath = itemId;
      this.playerUUID = playerId;
      this.amount = amount;
   }

   @Override
   public String format(String table) {
      return SQLQueries.SAVE_PLAYER_STOCK.init(table, SQLQueries.escape(this.itemPath), SQLQueries.escape(this.playerUUID), this.amount);
   }

   @Override
   public String formatPostgres(String table) {
      return SQLQueries.SAVE_PLAYER_STOCK_PG.init(table, SQLQueries.escape(this.itemPath), SQLQueries.escape(this.playerUUID), this.amount);
   }

   @Override
   public List<Object> getValues() {
      return Arrays.asList(this.itemPath, this.playerUUID, this.amount);
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         PlayerStockQuery playerStockQuery = (PlayerStockQuery)other;
         return this.itemPath.equals(playerStockQuery.itemPath) && this.playerUUID.equals(playerStockQuery.playerUUID);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.itemPath, this.playerUUID);
   }
}
