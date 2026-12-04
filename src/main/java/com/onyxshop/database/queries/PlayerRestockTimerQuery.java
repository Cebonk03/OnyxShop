package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

/** Upserts a player restock time for a single shop item. */
public class PlayerRestockTimerQuery implements Query {
   private final String itemPath;
   private final String playerUUID;
   private final long timer;

   public PlayerRestockTimerQuery(String itemId, String playerId, long restockTime) {
      this.itemPath = itemId;
      this.playerUUID = playerId;
      this.timer = restockTime;
   }

   @Override
   public String format(String table) {
      return SQLQueries.SAVE_PLAYER_RESTOCK.init(table, SQLQueries.escape(this.itemPath), SQLQueries.escape(this.playerUUID), this.timer);
   }

   @Override
   public String formatPostgres(String table) {
      return SQLQueries.SAVE_PLAYER_RESTOCK_PG.init(table, SQLQueries.escape(this.itemPath), SQLQueries.escape(this.playerUUID), this.timer);
   }

   @Override
   public List<Object> getValues() {
      // Bound as text: the restock column is TEXT/VARCHAR and PostgreSQL has no implicit
      // bigint -> text assignment cast for a prepared parameter.
      return Arrays.asList(this.itemPath, this.playerUUID, String.valueOf(this.timer));
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         PlayerRestockTimerQuery playerRestockTimerQuery = (PlayerRestockTimerQuery)other;
         return this.itemPath.equals(playerRestockTimerQuery.itemPath) && this.playerUUID.equals(playerRestockTimerQuery.playerUUID);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.itemPath, this.playerUUID);
   }
}
