package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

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
   public String format(String text) {
      return SQLQueries.SAVE_PLAYER_RESTOCK.init(text, SQLQueries.escape(this.itemPath), SQLQueries.escape(this.playerUUID), this.timer);
   }

   @Override
   public String formatPostgres(String text) {
      return SQLQueries.SAVE_PLAYER_RESTOCK_PG.init(text, SQLQueries.escape(this.itemPath), SQLQueries.escape(this.playerUUID), this.timer);
   }

   @Override
   public List<Object> getValues() {
      return Arrays.asList(this.itemPath, this.playerUUID, this.timer);
   }

   @Override
   public boolean equals(Object value) {
      if (this == value) {
         return true;
      } else if (value != null && this.getClass() == value.getClass()) {
         PlayerRestockTimerQuery playerRestockTimerQuery = (PlayerRestockTimerQuery)value;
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
