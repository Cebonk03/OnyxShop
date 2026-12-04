package com.onyxshop.api.events;

/**
 * Fired after shop items have been reloaded. Listeners may query the loaded sections through the
 * plugin instance; the event carries no payload and is dispatched on the server thread.
 */
public class ShopItemsLoadEvent extends CustomEvent {
   public ShopItemsLoadEvent() {
   }
}
