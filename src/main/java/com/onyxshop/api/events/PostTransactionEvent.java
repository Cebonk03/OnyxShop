package com.onyxshop.api.events;

import java.util.HashMap;
import java.util.Map;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.Transaction;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Fired after a purchase or sale has been processed and money/items have moved. Listeners observe
 * the final amounts and prices; they cannot veto the transaction. Dispatched on the server thread.
 */
public class PostTransactionEvent extends CustomEvent {
   private final int amount;
   private final double price;
   private Map<EcoType, Double> prices;
   private final ShopItem shopItem;
   private final Map<ShopItem, Integer> items;
   private final Player player;
   private final Transaction.Type type;
   private final Transaction.Result result;

   public PostTransactionEvent(ShopItem shopItem, Player player, int quantity, double price, Transaction.Type type, Transaction.Result result) {
      this.amount = quantity;
      this.shopItem = shopItem;
      this.player = player;
      this.price = price;
      this.type = type;
      this.result = result;
      this.items = new HashMap<>();
      this.prices = new HashMap<>();
   }

   public PostTransactionEvent(Map<ShopItem, Integer> items, Map<EcoType, Double> prices, Player player, int quantity, Transaction.Type type, Transaction.Result result) {
      this.amount = quantity;
      this.shopItem = items.size() >= 1 ? (ShopItem)items.keySet().toArray()[0] : null;
      this.player = player;
      this.price = prices != null && !prices.isEmpty() ? (Double)prices.values().toArray()[0] : 0.0;
      this.type = type;
      this.result = result;
      this.items = items;
      this.prices = prices;
   }

   /**
    * Returns the quantity transacted, in items.
    */
   public int getAmount() {
      return this.amount;
   }

   /**
    * Returns the total price paid or received. For multi-economy items this is the first economy's
    * share; use {@link #getPrices()} for the full breakdown.
    */
   public double getPrice() {
      return this.price;
   }

   /**
    * Returns the per-economy payout or charge. The map is empty when the transaction only involved
    * one economy and was constructed without a price map.
    */
   @Nullable
   public Map<EcoType, Double> getPrices() {
      return this.prices;
   }

   /**
    * Returns the item stack that was transacted.
    *
    * @deprecated use {@link #getShopItem()} and inspect the shop item instead
    */
   @Deprecated
   public ItemStack getItemStack() {
      return this.shopItem.getItemToGive();
   }

   /**
    * Returns the shop item for a single-item transaction, or the first item of a multi-item one.
    * May be {@code null} when the multi-item constructor received an empty map.
    */
   @Nullable
   public ShopItem getShopItem() {
      return this.shopItem;
   }

   /**
    * Returns the per-shop-item quantities for a multi-item transaction.
    */
   @Nullable
   public Map<ShopItem, Integer> getItems() {
      return this.items;
   }

   public Player getPlayer() {
      return this.player;
   }

   public Transaction.Type getTransactionType() {
      return this.type;
   }

   public Transaction.Result getTransactionResult() {
      return this.result;
   }
}
