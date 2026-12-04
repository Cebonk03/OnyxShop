package com.onyxshop.util;

import java.util.Map;
import org.bukkit.inventory.ItemStack;

/**
 * An item stack plus, for shulker items, the contents it carries. Used where a
 * single item and its nested items must travel together.
 */
public class SmartStack {
   private final ItemStack item;

   public SmartStack(ItemStack itemStack) {
      this.item = itemStack;
   }

   public ItemStack getItem() {
      return this.item;
   }

   /** A shulker stack together with its slot-to-item contents map. */
   public static class Shulker extends SmartStack {
      private final Map<Integer, ItemStack> items;

      public Shulker(ItemStack itemStack, Map<Integer, ItemStack> contents) {
         super(itemStack);
         this.items = contents;
      }

      public Map<Integer, ItemStack> getItems() {
         return this.items;
      }
   }
}
