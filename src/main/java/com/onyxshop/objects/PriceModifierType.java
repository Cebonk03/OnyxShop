package com.onyxshop.objects;

/**
* Selects which side of a price a modifier applies to: buying, selling, or both.
*/
public enum PriceModifierType {
   BOTH,
   BUY,
   SELL;

   private PriceModifierType() {
   }
}
