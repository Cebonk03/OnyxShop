package com.onyxshop.util;

/**
 * Item providers whose stacks need an extra provider-specific tag/NBT marker
 * when built by the shop.
 */
public enum TaggableItemType {
   UPGRADEABLE_SPAWNERS,
   EXECUTABLE_ITEMS,
   MYTHIC_MOBS_ITEM,
   CRAFT_ENGINE;

   private TaggableItemType() {
   }
}
