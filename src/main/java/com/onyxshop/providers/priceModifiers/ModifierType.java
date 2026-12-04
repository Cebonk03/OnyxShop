package com.onyxshop.providers.priceModifiers;

import com.onyxshop.providers.priceModifiers.seasons.SeasonModifier;

/**
 * Registry of price-modifier kinds, each paired with its implementation class.
 */
public enum ModifierType {
   SEASON(SeasonModifier.class),
   COMMAND(CommandModifier.class);

   private final Class<? extends PriceModifier> clazz;

   private ModifierType(Class<? extends PriceModifier> type) {
      this.clazz = type;
   }

   public Class<? extends PriceModifier> getClazz() {
      return this.clazz;
   }
}
