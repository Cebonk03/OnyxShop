package com.onyxshop.objects;

import org.bukkit.entity.Player;

/**
* Helper for computing the payout of a sell command. Kept separate so command handlers and
* the sell GUI share the same calculation: both must price through the player-aware overload so
* modifiers and section multipliers are applied exactly once.
*/
public final class SellCommandPayout {
   private SellCommandPayout() {
   }

   public static double get(Player player, ShopItem shopItem, int amount) {
      return shopItem.getSellPrice(player, amount);
   }
}
