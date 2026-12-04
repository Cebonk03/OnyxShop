package com.onyxshop.objects;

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
