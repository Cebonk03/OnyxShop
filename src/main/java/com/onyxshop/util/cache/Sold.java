package com.onyxshop.util.cache;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import com.onyxshop.util.EcoType;

/**
 * Accumulated player sales during one shop session: total item count, the price
 * per currency, and the shop slot indexes involved. Mutable builder-style
 * aggregate; callers reuse one instance per session.
 */
public class Sold {
   private Integer amount = 0;
   private final Map<EcoType, Double> prices = new HashMap<>();
   private final Set<Integer> indexes = new HashSet<>();

   public Sold() {
   }

   public Set<Integer> getIndexes() {
      return this.indexes;
   }

   public Integer getAmount() {
      return this.amount;
   }

   public Map<EcoType, Double> getPrices() {
      return this.prices;
   }

   public void addIndex(int index) {
      this.indexes.add(index);
   }

   public Sold addValues(int amountToAdd, Map<EcoType, Double> pricesToAdd) {
      this.amount = this.amount + amountToAdd;
      pricesToAdd.forEach((ecoType, price) -> this.prices.merge(ecoType, price, Double::sum));
      return this;
   }

   public Sold addValue(Sold sold) {
      this.amount = this.amount + sold.getAmount();
      sold.getPrices().forEach((ecoType, price) -> this.prices.merge(ecoType, price, Double::sum));
      return this;
   }

   public Sold addAmount(int amount) {
      this.amount = this.amount + amount;
      return this;
   }

   public Sold addPrice(Map<EcoType, Double> prices) {
      prices.forEach((ecoType, price) -> this.prices.put(ecoType, this.prices.getOrDefault(ecoType, 0.0) + price));
      return this;
   }
}
