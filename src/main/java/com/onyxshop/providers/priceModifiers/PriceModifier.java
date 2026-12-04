package com.onyxshop.providers.priceModifiers;

import org.bukkit.entity.Player;

/**
 * Base price modifier. Subclasses transform a price for a player; returning the input unchanged
 * means "no modifier applies".
 */
public class PriceModifier {
   public PriceModifier() {
   }

   public double modify(Player player, double amount) {
      return 0.0;
   }
}
