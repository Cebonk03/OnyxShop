package com.onyxshop.objects;

import com.onyxshop.util.exceptions.EnchantCostLoadException;
import org.bukkit.configuration.ConfigurationSection;

/**
* Immutable pricing rule for enchantment bonuses applied on top of an item's base price.
* A rule is either percentage-based or a flat cost plus optional per-level scaling; instances
* are created once from config by {@link #load} and are read-only afterwards.
*/
public class EnchantCost {
   private final double cost;
   private final double percent;
   private final double additionalCost;
   private final double levelMultiplier;
   private final double levelCost;
   private final boolean percentBased;
   private final boolean staticLevelCost;

   private EnchantCost(double cost, double percent, double additionalCostPercent, double levelMultiplier, double levelCost, boolean percentBased, boolean staticLevelCost) {
      this.cost = cost;
      this.percent = percent;
      this.additionalCost = additionalCostPercent;
      this.levelMultiplier = levelMultiplier;
      this.levelCost = levelCost;
      this.percentBased = percentBased;
      this.staticLevelCost = staticLevelCost;
   }

   public static EnchantCost load(ConfigurationSection section) throws EnchantCostLoadException {
      if (section == null) {
         return null;
      } else {
         boolean percentBased = section.contains("percent");
         if (!percentBased && !section.contains("cost")) {
            throw new EnchantCostLoadException("Failed to load cost, needs either the 'cost' or 'percent' option");
         } else {
            double percent = section.getDouble("percent", -1.0);
            double cost = section.getDouble("cost", -1.0);
            if (percentBased ? !(percent < 0.0) : !(cost < 0.0)) {
               double additionalCostPercent = Math.max(0.0, section.getDouble("additional-cost-percent", 0.0));
               boolean staticLevelCost = section.contains("level-cost");
               double levelCost = Math.max(0.0, section.getDouble("level-cost", 0.0));
               double levelMultiplier = Math.max(0.0, section.getDouble("level-multiplier", 1.0));
               return new EnchantCost(cost, percent, additionalCostPercent, levelMultiplier, levelCost, percentBased, staticLevelCost);
            } else {
               throw new EnchantCostLoadException("Cost/percent for enchantment needs to be a positive number");
            }
         }
      }
   }

   public double getCost(double basePrice, int level) {
      double baseCost;
      if (this.percentBased) {
         baseCost = basePrice * (this.percent / 100.0);
      } else {
         baseCost = this.cost + (this.additionalCost > 0.0 ? basePrice * (this.additionalCost / 100.0) : 0.0);
      }

      if (level <= 1) {
         return baseCost;
      } else {
         return this.staticLevelCost ? baseCost + this.levelCost * (level - 1) : baseCost * (1.0 + (level - 1) * this.levelMultiplier);
      }
   }

   public double getCost(double basePrice, int level, int fromLevel) {
      if (fromLevel >= level) {
         return 0.0;
      } else {
         double cost = this.getCost(basePrice, level);
         if (fromLevel >= 1) {
            cost -= this.getCost(basePrice, fromLevel);
         }

         return Math.max(0.0, cost);
      }
   }
}
