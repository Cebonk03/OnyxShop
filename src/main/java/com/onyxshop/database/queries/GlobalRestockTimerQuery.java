package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

/** Upserts the next global restock time for a single shop item. */
public class GlobalRestockTimerQuery implements Query {
   private final String itemPath;
   private final long timer;

   public GlobalRestockTimerQuery(String itemId, long restockTime) {
      this.itemPath = itemId;
      this.timer = restockTime;
   }

   @Override
   public String format(String table) {
      return SQLQueries.SAVE_ITEM_RESTOCK.init(table, SQLQueries.escape(this.itemPath), this.timer);
   }

   @Override
   public String formatPostgres(String table) {
      return SQLQueries.SAVE_ITEM_RESTOCK_PG.init(table, SQLQueries.escape(this.itemPath), this.timer);
   }

   @Override
   public List<Object> getValues() {
      // Bound as text for the same reason as {@link PlayerRestockTimerQuery}: the column is
      // VARCHAR and PostgreSQL rejects an int8 parameter without an explicit cast.
      return Arrays.asList(this.itemPath, String.valueOf(this.timer));
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         GlobalRestockTimerQuery globalRestockTimerQuery = (GlobalRestockTimerQuery)other;
         return this.itemPath.equals(globalRestockTimerQuery.itemPath);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.itemPath);
   }
}
