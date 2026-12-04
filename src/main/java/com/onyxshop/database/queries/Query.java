package com.onyxshop.database.queries;

import java.util.Collections;
import java.util.List;

/**
 * A parameterized SQL write used by the batch queue. Implementations supply the formatted
 * statement (with the table name injected) and the ordered values bound to its placeholders.
 */
public interface Query {
   /** Renders the statement for SQLite/MySQL; {@code table} is the already-prefixed table name. */
   String format(String table);

   /** Renders the PostgreSQL variant; defaults to the shared statement when the SQL is identical. */
   default String formatPostgres(String table) {
      return this.format(table);
   }

   /** Values bound to the statement placeholders, in order; empty for statements without values. */
   default List<Object> getValues() {
      return Collections.emptyList();
   }

   @Override
   boolean equals(Object other);

   @Override
   int hashCode();
}
