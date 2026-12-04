package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import com.onyxshop.database.SQLQueries;

/**
 * Inserts one transaction-log row into the audit table. Rows are append-only: {@code SQLBatch}
 * deduplicates queries by equality, so two instances must never compare equal or two identical
 * transactions recorded in the same millisecond would collapse into one audit row.
 */
public class TransactionQuery implements Query {
   private final long date;
   private final String playerUUID;
   private final String dataJson;
   private final int amount;
   private final String action;
   private final String type;
   private final String method;

   public TransactionQuery(long date, String playerUUID, String dataJson, int amount, String action, String type, String method) {
      this.date = date;
      this.playerUUID = playerUUID;
      this.dataJson = dataJson;
      this.amount = amount;
      this.action = action;
      this.type = type;
      this.method = method;
   }

   @Override
   public String format(String table) {
      return SQLQueries.SAVE_TRANSACTION.init(table);
   }

   @Override
   public String formatPostgres(String table) {
      return SQLQueries.SAVE_TRANSACTION_PG.init(table);
   }

   @Override
   public List<Object> getValues() {
      return Arrays.asList(this.date, this.playerUUID, this.dataJson, this.amount, this.action, this.type, this.method);
   }

   @Override
   public boolean equals(Object other) {
      return this == other;
   }

   @Override
   public int hashCode() {
      return System.identityHashCode(this);
   }
}
