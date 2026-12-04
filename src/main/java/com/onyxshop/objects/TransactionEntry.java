package com.onyxshop.objects;

/**
* One persisted transaction log record. Fields are plain values so entries can be written to
* and read from the database without extra mapping.
*/
public final class TransactionEntry {
   public final long date;
   public final String playerUUID;
   public final String dataJson;
   public final int amount;
   public final String action;
   public final String type;
   public final String method;

   public TransactionEntry(long date, String playerUUID, String dataJson, int amount, String action, String type, String method) {
      this.date = date;
      this.playerUUID = playerUUID;
      this.dataJson = dataJson;
      this.amount = amount;
      this.action = action;
      this.type = type;
      this.method = method;
   }
}
