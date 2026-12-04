package com.onyxshop.util;

import java.util.Objects;
import org.bukkit.plugin.Plugin;

/**
 * Item type supplied by an external plugin (the {@code EXTERNAL:provider} space).
 * The prefix part carries the external item id; equality only compares that
 * prefix, so provider name changes do not break it.
 */
public class ExternalItemType extends ItemType {
   private final String provider;
   private final String providerPrefix;

   public ExternalItemType(Plugin plugin, String itemId) {
      super(ItemProviderType.EXTERNAL);
      this.provider = plugin.getName();
      this.providerPrefix = itemId;
   }

   public ExternalItemType(String itemId) {
      super(ItemProviderType.EXTERNAL);
      this.provider = "";
      this.providerPrefix = itemId;
   }

   @Override
   public String getName() {
      return this.provider;
   }

   @Override
   public String getPrefix() {
      return this.providerPrefix;
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other instanceof ExternalItemType) {
         ExternalItemType externalItemType = (ExternalItemType)other;
         return externalItemType.providerPrefix.equals(this.providerPrefix);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.providerPrefix);
   }
}
