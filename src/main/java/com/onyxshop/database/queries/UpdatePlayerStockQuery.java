package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

/** Updates the stored stock amount of an existing item row. */
public class UpdatePlayerStockQuery implements Query {
   private final String itemPath;
   private final int amount;

   public UpdatePlayerStockQuery(String itemId, int amount) {
      this.itemPath = itemId;
      this.amount = amount;
   }

   @Override
   public String format(String table) {
      return SQLQueries.UPDATE_PLAYER_STOCK.init(table, SQLQueries.escape(this.itemPath), this.amount);
   }

   @Override
   public List<Object> getValues() {
      return Arrays.asList(this.amount, this.itemPath);
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         UpdatePlayerStockQuery updatePlayerStockQuery = (UpdatePlayerStockQuery)other;
         return this.itemPath.equals(updatePlayerStockQuery.itemPath);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.itemPath);
   }
}
