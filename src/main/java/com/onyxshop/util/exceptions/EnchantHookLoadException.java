package com.onyxshop.util.exceptions;

/** Thrown when the enchantment provider hook cannot be initialized. */
public class EnchantHookLoadException extends CustomException {
   public EnchantHookLoadException(String message) {
      super(message);
   }
}
