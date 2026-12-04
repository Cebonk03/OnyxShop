package com.onyxshop.database.queries;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

public class RemovePlayerStocksQuery implements Query {
   private final String section;

   public RemovePlayerStocksQuery(String section) {
      this.section = SQLQueries.sectionPattern(section);
   }

   @Override
   public String format(String text) {
      return SQLQueries.REMOVE_STOCK.init(text, SQLQueries.escape(this.section));
   }

   @Override
   public List<Object> getValues() {
      return Collections.singletonList(this.section);
   }

   @Override
   public boolean equals(Object value) {
      if (this == value) {
         return true;
      } else if (value != null && this.getClass() == value.getClass()) {
         RemovePlayerStocksQuery removePlayerStocksQuery = (RemovePlayerStocksQuery)value;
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
