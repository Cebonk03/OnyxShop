package com.onyxshop.util.exceptions;

/** Thrown when an enchantment provider name is not registered. */
public class UnknownEnchantProvider extends Exception {
   public UnknownEnchantProvider(String message) {
      super(message);
   }
}
