package com.onyxshop.objects;

import java.util.HashMap;
import java.util.Map;

/**
* Per-player price modifier overrides, keyed by shop section id and by item id. Values are
* consulted by the pricing pipeline after configuration reloads; the maps are mutable and not
* synchronized, so callers are expected to mutate them from the server thread only.
*/
public class PlayerPriceModifier {
   private final Map<String, PriceModifierData> sectionModifiers = new HashMap<>();
   private final Map<String, PriceModifierData> itemModifiers = new HashMap<>();

   public PlayerPriceModifier() {
   }

   public Map<String, PriceModifierData> getSectionModifiers() {
      return this.sectionModifiers;
   }

   public Map<String, PriceModifierData> getItemModifiers() {
      return this.itemModifiers;
   }

   public void setSectionModifier(String sectionId, PriceModifierType priceModifierType, double price) {
      this.sectionModifiers.computeIfAbsent(sectionId, key -> new PriceModifierData()).set(priceModifierType, price);
   }

   public void removeSectionModifier(String sectionId, PriceModifierType priceModifierType) {
      PriceModifierData priceModifierData = this.sectionModifiers.get(sectionId);
      if (priceModifierData == null) {
         return;
      }

      priceModifierData.remove(priceModifierType);
      if (priceModifierData.keySet().isEmpty()) {
         this.sectionModifiers.remove(sectionId);
      }
   }

   public void removeSectionModifier(String sectionId) {
      this.sectionModifiers.remove(sectionId);
   }

   public void setItemModifier(String itemId, PriceModifierType priceModifierType, double price) {
      this.itemModifiers.computeIfAbsent(itemId, key -> new PriceModifierData()).set(priceModifierType, price);
   }

   public void removeItemModifier(String itemId, PriceModifierType priceModifierType) {
      PriceModifierData priceModifierData = this.itemModifiers.get(itemId);
      if (priceModifierData == null) {
         return;
      }

      priceModifierData.remove(priceModifierType);
      if (priceModifierData.keySet().isEmpty()) {
         this.itemModifiers.remove(itemId);
      }
   }

   public void removeItemModifier(String itemId) {
      this.itemModifiers.remove(itemId);
   }
}
