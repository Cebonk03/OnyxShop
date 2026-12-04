package com.onyxshop.database.queries;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

/** Deletes every stock row whose item path falls inside the given section. */
public class RemovePlayerStocksQuery implements Query {
   private final String section;

   public RemovePlayerStocksQuery(String section) {
      this.section = SQLQueries.sectionPattern(section);
   }

   @Override
   public String format(String table) {
      return SQLQueries.REMOVE_STOCK.init(table, SQLQueries.escape(this.section));
   }

   @Override
   public List<Object> getValues() {
      return Collections.singletonList(this.section);
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         RemovePlayerStocksQuery removePlayerStocksQuery = (RemovePlayerStocksQuery)other;
         return this.section.equals(removePlayerStocksQuery.section);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.section);
   }
}
