package com.onyxshop.providers.priceModifiers;

import java.util.concurrent.CopyOnWriteArrayList;
import com.onyxshop.providers.priceModifiers.seasons.SeasonModifier;

/**
 * Thread-safe list of active price modifiers with class-based lookup by {@link ModifierType}.
 */
public class Modifiers extends CopyOnWriteArrayList<PriceModifier> {
   public Modifiers() {
   }

   public PriceModifier getByType(ModifierType modifierType) {
      for (PriceModifier priceModifier : this) {
         if (priceModifier.getClass() == modifierType.getClazz()) {
            return priceModifier;
         }
      }

      return null;
   }

   public PriceModifier putIfAbsent(ModifierType modifierType, PriceModifier priceModifier) {
      for (PriceModifier candidateModifier : this) {
         if (candidateModifier.getClass() == modifierType.getClazz()) {
            return candidateModifier;
         }
      }

      this.add(priceModifier);
      return priceModifier;
   }

   public boolean hasType(ModifierType modifierType) {
      for (PriceModifier priceModifier : this) {
         if (priceModifier.getClass() == modifierType.getClazz()) {
            return true;
         }
      }

      return false;
   }

   public boolean removeType(ModifierType modifierType) {
      for (PriceModifier priceModifier : this) {
         if (priceModifier.getClass() == modifierType.getClazz()) {
            return super.remove(priceModifier);
         }
      }

      return false;
   }

   public boolean hasSeasonModifier(String worldName) {
      for (PriceModifier priceModifier : this) {
         if (priceModifier instanceof SeasonModifier && ((SeasonModifier)priceModifier).getWorld().equals(worldName)) {
            return true;
         }
      }

      return false;
   }
}
