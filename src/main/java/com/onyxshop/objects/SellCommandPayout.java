package com.onyxshop.objects;

/**
* Helper for computing the payout of a sell command. Kept separate so command handlers and
* the sell GUI share the same calculation.
*/
public final class SellCommandPayout {
   private SellCommandPayout() {
   }

   public static double get(ShopItem shopItem, int amount) {
      return shopItem.getSellPrice(amount);
   }
}
