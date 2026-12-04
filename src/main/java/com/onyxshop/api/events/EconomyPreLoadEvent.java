package com.onyxshop.api.events;

import com.onyxshop.OnyxShop;
import com.onyxshop.api.objects.ExternalEconomy;

/**
 * Fired while the plugin boots so add-ons can register an {@link ExternalEconomy} before payment
 * solutions are selected. Fired on the server thread during enable; listeners run inline.
 */
public class EconomyPreLoadEvent extends CustomEvent {
   private final OnyxShop plugin;

   public EconomyPreLoadEvent(OnyxShop plugin) {
      this.plugin = plugin;
   }

   /**
    * Registers an external economy implementation with the economy handler.
    *
    * @param externalEconomy the provider to register
    */
   public void registerExternal(ExternalEconomy externalEconomy) {
      this.plugin.getEcoHandler().registerExternalProvider(externalEconomy);
   }
}
