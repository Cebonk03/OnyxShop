package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

/** Inserts one transaction-log row into the audit table. */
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
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         TransactionQuery transactionQuery = (TransactionQuery)other;
         return this.date == transactionQuery.date
            && this.playerUUID.equals(transactionQuery.playerUUID)
            && this.dataJson.equals(transactionQuery.dataJson);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.date, this.playerUUID, this.dataJson);
   }
}
