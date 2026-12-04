package com.onyxshop.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Base class for all OnyxShop API events. It owns the single bukkit handler list shared by every
 * concrete event, so all subclasses are dispatched through the same listener registration.
 */
public class CustomEvent extends Event {
   private static final HandlerList handlerList = new HandlerList();

   public CustomEvent() {
   }

   @NotNull
   public HandlerList getHandlers() {
      return handlerList;
   }

   public static HandlerList getHandlerList() {
      return handlerList;
   }
}
