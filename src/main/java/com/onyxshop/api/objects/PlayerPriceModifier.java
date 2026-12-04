package com.onyxshop.api.objects;

import java.util.Collections;
import java.util.Map;
import com.onyxshop.objects.PriceModifierData;

/**
 * Read-only snapshot of a player's section and item price modifiers. The maps are unmodifiable
 * views over the live modifier data and are not thread-safe.
 */
public class PlayerPriceModifier {
   private final Map<String, PriceModifierData> sectionModifiers;
   private final Map<String, PriceModifierData> itemModifiers;

   public PlayerPriceModifier(com.onyxshop.objects.PlayerPriceModifier playerPriceModifier) {
      this.sectionModifiers = Collections.unmodifiableMap(playerPriceModifier.getSectionModifiers());
      this.itemModifiers = Collections.unmodifiableMap(playerPriceModifier.getItemModifiers());
   }

   public Map<String, PriceModifierData> getSectionModifiers() {
      return this.sectionModifiers;
   }

   public Map<String, PriceModifierData> getItemModifiers() {
      return this.itemModifiers;
   }
}
