package com.onyxshop.api.events;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.Transaction;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.inventory.ItemStack;

/**
 * Fired before a purchase or sale is executed, allowing listeners to veto it or change the
 * payout. Mutations to {@link #getPrices()} are used for the actual transaction, so listeners may
 * adjust economy shares but must keep them finite and non-negative. Dispatched on the server
 * thread.
 */
public class PreTransactionEvent extends CustomEvent implements Cancellable {
   private boolean cancelled;
   private final int amount;
   private double price;
   private final double originalPrice;
   private final Map<EcoType, Double> prices;
   private final Map<EcoType, Double> originalPrices;
   private final ShopItem shopItem;
   private final Map<ShopItem, Integer> items;
   private final Player player;
   private final Transaction.Type transactionType;

   public PreTransactionEvent(ShopItem shopItem, Player player, int quantity, double price, Transaction.Type type) {
      this.amount = quantity;
      this.shopItem = shopItem;
      this.player = player;
      this.price = price;
      this.originalPrice = this.price;
      this.prices = new HashMap<>();
      this.originalPrices = Collections.unmodifiableMap(this.prices);
      this.items = new HashMap<>();
      this.transactionType = type;
   }

   public PreTransactionEvent(Map<ShopItem, Integer> items, Map<EcoType, Double> prices, Player player, int quantity, Transaction.Type type) {
      this.amount = quantity;
      this.shopItem = items.size() >= 1 ? (ShopItem)items.keySet().toArray()[0] : null;
      this.player = player;
      this.price = prices != null && !prices.isEmpty() ? (Double)prices.values().toArray()[0] : 0.0;
      this.originalPrice = this.price;
      this.prices = prices;
      this.originalPrices = Collections.unmodifiableMap(this.prices);
      this.items = items;
      this.transactionType = type;
   }

   public boolean isCancelled() {
      return this.cancelled;
   }

   public void setCancelled(boolean cancelled) {
      this.cancelled = cancelled;
   }

   /**
    * Returns the quantity being transacted, in items.
    */
   public int getAmount() {
      return this.amount;
   }

   /**
    * Returns the current, potentially modified, price. For multi-economy items this is the first
    * economy's share; use {@link #getPrices()} for the full breakdown.
    */
   public double getPrice() {
      return this.price;
   }

   /**
    * Returns the price computed before any listener ran.
    */
   public final double getOriginalPrice() {
      return this.originalPrice;
   }

   /**
    * Returns the mutable per-economy price map. Changes made here are applied to the transaction;
    * an entry may be removed to exclude that economy from payment.
    */
   public Map<EcoType, Double> getPrices() {
      return this.prices;
   }

   /**
    * Returns an unmodifiable view of the price map as it was offered to listeners. Note that for
    * the single-economy constructor this view reflects later edits to {@link #getPrices()}.
    */
   public final Map<EcoType, Double> getOriginalPrices() {
      return this.originalPrices;
   }

   /**
    * Replaces the flat price used by single-economy transactions. Has no effect on the per-economy
    * map used for multi-economy items.
    */
   public void setPrice(double price) {
      this.price = price;
   }

   /**
    * Returns the item stack being transacted.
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
   public ShopItem getShopItem() {
      return this.shopItem;
   }

   /**
    * Returns the per-shop-item quantities for a multi-item transaction.
    */
   public Map<ShopItem, Integer> getItems() {
      return this.items;
   }

   public Player getPlayer() {
      return this.player;
   }

   public Transaction.Type getTransactionType() {
      return this.transactionType;
   }
}
