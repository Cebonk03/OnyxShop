package com.onyxshop.util;

import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * Economy identity: the provider type plus an optional currency name (for
 * multi-currency providers). Value object — usable as a map key.
 */
public class EcoType {
   private final EconomyType type;
   private final String currency;

   public EcoType(EconomyType economyType) {
      this.type = economyType;
      this.currency = null;
   }

   public EcoType(EconomyType economyType, String currency) {
      this.type = economyType;
      this.currency = currency;
   }

   public EconomyType getType() {
      return this.type;
   }

   @Nullable
   public String getCurrency() {
      return this.currency;
   }

   @Override
   public String toString() {
      return this.currency == null ? this.type.name() : this.type.name() + ":" + this.currency;
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         EcoType ecoType = (EcoType)other;
         return this.type.equals(ecoType.type) && Objects.equals(this.currency, ecoType.currency);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.type, this.currency);
   }
}
