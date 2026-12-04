package com.onyxshop.providers;

import com.onyxshop.util.ItemType;
import com.onyxshop.util.exceptions.ItemLoadException;
import org.bukkit.inventory.ItemStack;

/**
 * Adapter for one external custom-item source (ItemsAdder, MMOItems, etc.). Item ids are the
 * provider-specific portion of a shop item id, without the provider prefix.
 */
public interface ItemProvider {
   ItemType getType();

   boolean isReady();

   ItemStack getItem(String itemId) throws ItemLoadException;

   String getItem(ItemStack itemStack);

   default String getID(String itemID) {
      return itemID;
   }
}
