package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

/** Deletes one player's stock rows whose item path falls inside the given section. */
public class RemovePlayerStockQuery implements Query {
   private final String playerUUID;
   private final String section;

   public RemovePlayerStockQuery(String playerId, String itemId) {
      this.playerUUID = playerId;
      this.section = SQLQueries.sectionPattern(itemId);
   }

   @Override
   public String format(String table) {
      return SQLQueries.REMOVE_PLAYER_STOCK.init(table, SQLQueries.escape(this.section), SQLQueries.escape(this.playerUUID));
   }

   @Override
   public List<Object> getValues() {
      return Arrays.asList(this.section, this.playerUUID);
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         RemovePlayerStockQuery removePlayerStockQuery = (RemovePlayerStockQuery)other;
         return this.section.equals(removePlayerStockQuery.section) && this.playerUUID.equals(removePlayerStockQuery.playerUUID);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.section, this.playerUUID);
   }
}
