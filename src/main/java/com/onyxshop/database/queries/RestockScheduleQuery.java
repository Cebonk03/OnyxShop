package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;
import com.onyxshop.providers.ScheduleManager;

/** Upserts a scheduled restock entry (restock mode plus next run timestamp) for an item. */
public class RestockScheduleQuery implements Query {
   private final ScheduleManager.Item item;
   private final long next;

   public RestockScheduleQuery(ScheduleManager.Item item, long restockTime) {
      this.item = item;
      this.next = restockTime;
   }

   @Override
   public String format(String table) {
      return SQLQueries.SAVE_RESTOCK_SCHEDULE.init(table, SQLQueries.escape(this.item.getItemPath()), this.item.mode, this.next);
   }

   @Override
   public String formatPostgres(String table) {
      return SQLQueries.SAVE_RESTOCK_SCHEDULE_PG.init(table, SQLQueries.escape(this.item.getItemPath()), this.item.mode, this.next);
   }

   @Override
   public List<Object> getValues() {
      // The schedule timestamp column is TEXT; binding a boxed long fails on PostgreSQL.
      return Arrays.asList(this.item.getItemPath(), this.item.mode, String.valueOf(this.next));
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         RestockScheduleQuery restockScheduleQuery = (RestockScheduleQuery)other;
         return this.item.equals(restockScheduleQuery.item);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.item);
   }
}
