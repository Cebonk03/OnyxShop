package com.onyxshop.database.queries;

import com.onyxshop.database.SQLQueries;

/** Removes all stock rows from a player-stock table, e.g. when player data is reset. */
public class ClearPlayerStockQuery implements Query {
   public ClearPlayerStockQuery() {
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
