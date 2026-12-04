package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

/** Upserts the global stock amount for a single shop item. */
public class ItemStockQuery implements Query {
   private final String itemPath;
   private final int amount;

   public ItemStockQuery(String itemId, int stock) {
      this.itemPath = itemId;
      this.amount = stock;
   }

   @Override
   public String format(String table) {
      return SQLQueries.SAVE_ITEM_STOCK.init(table, SQLQueries.escape(this.itemPath), this.amount);
   }

   @Override
   public String formatPostgres(String table) {
      return SQLQueries.SAVE_ITEM_STOCK_PG.init(table, SQLQueries.escape(this.itemPath), this.amount);
   }

   @Override
   public List<Object> getValues() {
      return Arrays.asList(this.itemPath, this.amount);
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         ItemStockQuery itemStockQuery = (ItemStockQuery)other;
         return this.itemPath.equals(itemStockQuery.itemPath);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.itemPath);
   }
}
