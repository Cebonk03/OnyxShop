package com.onyxshop.objects;

public final class SellCommandPayout {
   private SellCommandPayout() {
   }

   public static double get(ShopItem shopItem, int value) {
      return shopItem.getSellPrice(value);
   }
}
