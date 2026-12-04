package com.onyxshop.api.prices;

import java.util.List;
import java.util.Map;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.priceModifiers.Modifiers;
import com.onyxshop.util.EcoType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Read-only view of a shop item's advanced (multi-economy) sell pricing. Overloads accept the
 * already-sold count so dynamic pricing can compute the marginal payout; results are per economy.
 */
public class AdvancedSellPrice {
   private final com.onyxshop.objects.prices.AdvancedSellPrice aPrices;

   public AdvancedSellPrice(ShopItem shopItem) {
      this.aPrices = shopItem.getASellPrice();
   }

   public List<EcoType> getSellTypes() {
      return this.aPrices.getTypes();
   }

   public boolean isSellAble() {
      return this.aPrices.isSellAble();
   }

   /**
    * Returns whether every configured economy receives a share, rather than just one of them.
    */
   public boolean giveAll() {
      return this.aPrices.isAll();
   }

   public Map<EcoType, Double> getSellPrices(@Nullable EcoType ecoType, ItemStack itemStack) {
      return this.aPrices.getSellPrices(ecoType, itemStack);
   }

   /**
    * Returns the payout for {@code amount} items, taking already-sold stock into account.
    *
    * @param ecoType the economy to price, or {@code null} for all economies
    * @param itemStack the stack being sold
    * @param amount the quantity being sold
    * @param alreadySold how many of this item the seller has already sold in the current batch
    */
   public Map<EcoType, Double> getSellPrices(@Nullable EcoType ecoType, ItemStack itemStack, int amount, int alreadySold) {
      return this.aPrices.getSellPrices(ecoType, itemStack, amount, alreadySold);
   }

   public Map<EcoType, Double> getSellPrices(@Nullable EcoType ecoType, @Nullable Modifiers modifiers, Player player, ItemStack itemStack) {
      return this.aPrices.getSellPrices(ecoType, player, itemStack, modifiers);
   }

   /**
    * Returns the payout for {@code amount} items with the seller's modifiers applied.
    *
    * @param ecoType the economy to price, or {@code null} for all economies
    * @param modifiers the modifiers to apply, or {@code null} for none
    * @param player the seller
    * @param itemStack the stack being sold
    * @param amount the quantity being sold
    * @param alreadySold how many of this item the seller has already sold in the current batch
    */
   public Map<EcoType, Double> getSellPrices(
      @Nullable EcoType ecoType, @Nullable Modifiers modifiers, Player player, ItemStack itemStack, int amount, int alreadySold
   ) {
      return this.aPrices.getSellPrices(ecoType, player, itemStack, amount, alreadySold, modifiers);
   }
}
