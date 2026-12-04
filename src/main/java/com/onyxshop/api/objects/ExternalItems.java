package com.onyxshop.api.objects;

import com.onyxshop.providers.items.ExternalItemsProvider;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * Base class for add-ons that provide custom shop items. Provider ids are scoped by the owning
 * plugin and the supplied prefix, and the provider must be registered before shop items load.
 */
public abstract class ExternalItems extends ExternalItemsProvider {
   /**
    * @param plugin the owning plugin, used as the provider namespace
    * @param providerPrefix the id prefix this provider owns
    */
   public ExternalItems(Plugin plugin, String providerPrefix) {
      super(plugin, providerPrefix);
   }

   @Override
   public abstract ItemStack getItem(String itemId);

   @Override
   public abstract String getItem(ItemStack itemStack);
}
