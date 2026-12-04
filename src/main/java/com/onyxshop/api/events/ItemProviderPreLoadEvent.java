package com.onyxshop.api.events;

import com.onyxshop.OnyxShop;
import com.onyxshop.api.objects.ExternalItems;

/**
 * Fired while the plugin boots so add-ons can register an {@link ExternalItems} provider before
 * shop items are loaded. Fired on the server thread during enable; listeners run inline.
 */
public class ItemProviderPreLoadEvent extends CustomEvent {
   private final OnyxShop plugin;

   public ItemProviderPreLoadEvent(OnyxShop plugin) {
      this.plugin = plugin;
   }

   /**
    * Registers an external item provider with the item manager.
    *
    * @param externalItems the provider to register
    */
   public void registerExternal(ExternalItems externalItems) {
      this.plugin.getItemManager().registerExternalProvider(externalItems);
   }
}
