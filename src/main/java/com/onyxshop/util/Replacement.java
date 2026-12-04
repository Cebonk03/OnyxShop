package com.onyxshop.util;

import java.util.function.Supplier;

/**
 * A placeholder replacement: the literal token to find and a lazily evaluated
 * supplier for its current value.
 */
public class Replacement {
   public String key;
   public Supplier<String> value;

   public Replacement(String key, Supplier<String> valueSupplier) {
      this.key = key;
      this.value = valueSupplier;
   }
}
