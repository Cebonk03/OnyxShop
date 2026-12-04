package com.onyxshop.providers.priceModifiers.seasons;

import java.util.Objects;
import com.onyxshop.providers.priceModifiers.PriceModifier;
import org.bukkit.entity.Player;

/**
 * Percentage price modifier active while the player is in a configured world.
 */
public class SeasonModifier extends PriceModifier {
   private final int modifier;
   private final String world;

   public SeasonModifier(String world, int percentage) {
      this.world = world;
      this.modifier = percentage;
   }

   public String getWorld() {
      return this.world;
   }

   @Override
   public double modify(Player player, double amount) {
      return !player.getWorld().getName().equals(this.world) ? amount : amount + amount / 100.0 * this.modifier;
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         SeasonModifier seasonModifier = (SeasonModifier)other;
         return this.modifier == seasonModifier.modifier && this.world.equals(seasonModifier.world);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.modifier, this.world);
   }
}
