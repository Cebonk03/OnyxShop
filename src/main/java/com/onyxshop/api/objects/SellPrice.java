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
 * Result of pricing a sale: the seller, the quantity, the shop item and the per-economy payout.
 * The price map is exposed as-is; the rest of the state is immutable.
 */
public class SellPrice {
   private final OfflinePlayer player;
   private final int amount;
   private final ShopItem shopItem;
   private final Map<EcoType, Double> prices;

   public SellPrice(OfflinePlayer offlinePlayer, int amount, ShopItem shopItem, Map<EcoType, Double> prices) {
      this.player = offlinePlayer;
      this.amount = amount;
      this.shopItem = shopItem;
      this.prices = prices;
   }

   public SellPrice(OfflinePlayer offlinePlayer, int amount, ShopItem shopItem, EcoType ecoType, double price) {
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
    * Returns the payout in the given economy.
    *
    * @param ecoType the economy to price
    * @return the payout, or {@code -1.0} when the economy has no entry
    */
   public double getPrice(@NotNull EcoType ecoType) {
      return this.prices.getOrDefault(ecoType, -1.0);
   }

   /**
    * Records the sale against limited sell allowances, refill stock and dynamic pricing. Call once,
    * after the sale has actually completed.
    *
    * @return this instance
    */
   public SellPrice updateLimits() {
      if (this.shopItem.isRefillStock()) {
         OnyxShopHook.sellItemStock(this.shopItem, this.player.getUniqueId(), this.amount);
      }

      if (this.shopItem.getLimitedSellMode() != 0) {
         OnyxShopHook.sellItemLimit(this.shopItem, this.player.getUniqueId(), this.amount);
      }

      if (this.shopItem.isDynamicPricing()) {
         OnyxShopHook.sellItem(this.shopItem, this.amount);
      }

      return this;
   }
}
