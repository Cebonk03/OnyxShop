package com.onyxshop.objects;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
* Base class for plugin-owned inventories. Subclasses provide the concrete inventory instance
* returned to Bukkit; this class itself holds none.
*/
public class ShopInventory implements InventoryHolder {
   public ShopInventory() {
   }

   public Inventory getInventory() {
      return null;
   }
}
