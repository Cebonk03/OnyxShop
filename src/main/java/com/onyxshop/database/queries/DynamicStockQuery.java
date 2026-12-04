package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

public class DynamicStockQuery implements Query {
   private final String itemPath;
   private final int amount;

   public DynamicStockQuery(String itemId, int stock) {
      this.itemPath = itemId;
      this.amount = stock;
   }

   @Override
   public String format(String text) {
      return SQLQueries.SAVE_DYNAMIC_STOCK.init(text, SQLQueries.escape(this.itemPath), this.amount);
   }

   @Override
   public String formatPostgres(String text) {
      return SQLQueries.SAVE_DYNAMIC_STOCK_PG.init(text, SQLQueries.escape(this.itemPath), this.amount);
   }

   @Override
   public List<Object> getValues() {
      return Arrays.asList(this.itemPath, this.amount);
   }

   @Override
   public boolean equals(Object value) {
      if (this == value) {
         return true;
      } else if (value != null && this.getClass() == value.getClass()) {
         DynamicStockQuery dynamicStockQuery = (DynamicStockQuery)value;
         return this.itemPath.equals(dynamicStockQuery.itemPath);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.itemPath);
   }
}
