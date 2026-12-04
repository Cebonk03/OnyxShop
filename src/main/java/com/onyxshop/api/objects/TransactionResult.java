package com.onyxshop.api.objects;

import java.util.Map;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.Transaction;

/**
 * Outcome of an API buy/sell call. The amount and price map are populated only when the result
 * was constructed with them, so check {@link #getResult()} before reading either.
 */
public class TransactionResult {
   private final Transaction.Result result;
   private final Map<EcoType, Double> prices;
   private final int amount;

   public TransactionResult(Transaction.Result result) {
      this.result = result;
      this.prices = null;
      this.amount = 0;
   }

   public TransactionResult(Transaction.Result result, Map<EcoType, Double> prices, int amount) {
      this.result = result;
      this.prices = prices;
      this.amount = amount;
   }

   public Transaction.Result getResult() {
      return this.result;
   }

   public Map<EcoType, Double> getPrices() {
      return this.prices;
   }

   public int getAmount() {
      return this.amount;
   }
}
