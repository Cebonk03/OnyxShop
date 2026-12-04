package com.onyxshop.api.objects;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import com.onyxshop.api.OnyxShopHook;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.EcoType;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

/**
 * Result of pricing a purchase: the buyer, the quantity, the shop item and the per-economy cost.
 * Immutable apart from the intentionally passed-in price map, which is exposed as-is.
 */
public class BuyPrice {
   private final OfflinePlayer player;
   private final int amount;
   private final ShopItem shopItem;
   private final Map<EcoType, Double> prices;

   public BuyPrice(OfflinePlayer offlinePlayer, int amount, ShopItem shopItem, Map<EcoType, Double> prices) {
      this.player = offlinePlayer;
      this.amount = amount;
      this.shopItem = shopItem;
      this.prices = prices;
   }

   public BuyPrice(OfflinePlayer offlinePlayer, int amount, ShopItem shopItem, EcoType ecoType, double price) {
      this.player = offlinePlayer;
      this.amount = amount;
      this.shopItem = shopItem;
      this.prices = new HashMap<>(Collections.singletonMap(ecoType, price));
   }

   public OfflinePlayer getPlayer() {
      return this.player;
   }

   public int getAmount() {
      return this.amount;
   }

   public ShopItem getShopItem() {
      return this.shopItem;
   }

   public Map<EcoType, Double> getPrices() {
      return this.prices;
   }

   /**
    * Returns this buyer's cost in the given economy.
    *
    * @param ecoType the economy to price
    * @return the cost, or {@code -1.0} when the economy has no entry
    */
   public double getPrice(@NotNull EcoType ecoType) {
      return this.prices.getOrDefault(ecoType, -1.0);
   }

   /**
    * Records the sale against limited stock and dynamic pricing. Call once, after the purchase has
    * actually been delivered; calling it on a failed transaction corrupts the counters.
    *
    * @return this instance
    */
   public BuyPrice updateLimits() {
      if (this.shopItem.getLimitedStockMode() != 0) {
         OnyxShopHook.buyItemStock(this.shopItem, this.player.getUniqueId(), this.amount);
      }

      if (this.shopItem.isDynamicPricing()) {
         OnyxShopHook.buyItem(this.shopItem, this.amount);
      }

      return this;
   }
}
