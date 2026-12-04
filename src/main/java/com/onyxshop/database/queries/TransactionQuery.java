package com.onyxshop.database.queries;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import com.onyxshop.database.SQLQueries;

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
   public String format(String text) {
      return SQLQueries.SAVE_TRANSACTION.init(text);
   }

   @Override
   public String formatPostgres(String text) {
      return SQLQueries.SAVE_TRANSACTION_PG.init(text);
   }

   @Override
   public List<Object> getValues() {
      return Arrays.asList(this.date, this.playerUUID, this.dataJson, this.amount, this.action, this.type, this.method);
   }

   @Override
   public boolean equals(Object value) {
      if (this == value) {
         return true;
      } else if (value != null && this.getClass() == value.getClass()) {
         TransactionQuery transactionQuery = (TransactionQuery)value;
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
