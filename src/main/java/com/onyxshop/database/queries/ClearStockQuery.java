package com.onyxshop.database.queries;

import com.onyxshop.database.SQLQueries;

/** Removes all stock rows from an item or similar stock table during a reset. */
public class ClearStockQuery implements Query {
   public ClearStockQuery() {
   }

   @Override
   public String format(String table) {
      return SQLQueries.CLEAR_TABLE.init(table);
   }

   @Override
   public boolean equals(Object other) {
      return this == other ? true : other != null && this.getClass() == other.getClass();
   }
}
