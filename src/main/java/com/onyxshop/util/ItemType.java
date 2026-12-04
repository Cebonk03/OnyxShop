package com.onyxshop.util;

import com.onyxshop.util.serializer.SerializerType;

/**
 * Base item type: delegates name, prefix, and serializer to its
 * {@link ItemProviderType}. Equality matches either the same provider instance
 * or another item type backed by it.
 */
public class ItemType {
   public final ItemProviderType providerType;

   public ItemType(ItemProviderType itemProviderType) {
      this.providerType = itemProviderType;
   }

   public String getName() {
      return this.providerType.name;
   }

   public String getPrefix() {
      return this.providerType.prefix;
   }

   public SerializerType getSerializer() {
      return this.providerType.serializer;
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other instanceof ItemProviderType) {
         return other == this.providerType;
      } else if (other instanceof ItemType) {
         ItemType itemType = (ItemType)other;
         return itemType.providerType == this.providerType;
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return this.providerType.hashCode();
   }
}
