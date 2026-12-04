package com.onyxshop.api.prices;

import java.util.List;
import java.util.Map;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.priceModifiers.Modifiers;
import com.onyxshop.util.EcoType;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Read-only view of a shop item's advanced (multi-economy) buy pricing. Modifier-aware overloads
 * apply the buyer's price modifiers; prices are returned per economy.
 */
public class AdvancedBuyPrice {
   private final com.onyxshop.objects.prices.AdvancedBuyPrice aPrices;

   public AdvancedBuyPrice(ShopItem shopItem) {
      this.aPrices = shopItem.getABuyPrice();
   }

   public List<EcoType> getBuyTypes() {
      return this.aPrices.getTypes();
   }

   public boolean isBuyAble() {
      return this.aPrices.isBuyAble();
   }

   /**
    * Returns whether every configured economy must be paid, rather than just one of them.
    */
   public boolean requireAll() {
      return this.aPrices.isAll();
   }

   public Map<EcoType, Double> getBuyPrices(@Nullable EcoType ecoType, int amount) {
      return this.aPrices.getBuyPrices(ecoType, amount);
   }

   /**
    * Returns the cost of {@code amount} items with the player's modifiers applied.
    *
    * @param ecoType the economy to price, or {@code null} for all economies
    * @param modifiers the modifiers to apply, or {@code null} for none
    * @param player the buyer
    * @param amount the quantity to price
    */
   public Map<EcoType, Double> getBuyPrices(@Nullable EcoType ecoType, @Nullable Modifiers modifiers, Player player, int amount) {
      return this.aPrices.getBuyPrices(ecoType, player, amount, modifiers);
   }
}
