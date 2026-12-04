package com.onyxshop.database.queries;

import java.util.Collections;
import java.util.List;

public interface Query {
   String format(String text);

   default String formatPostgres(String table) {
      return this.format(table);
   }

   default List<Object> getValues() {
      return Collections.emptyList();
   }

   @Override
   boolean equals(Object value);

   @Override
   int hashCode();
}
