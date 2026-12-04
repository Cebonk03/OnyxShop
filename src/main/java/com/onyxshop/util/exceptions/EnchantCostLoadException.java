package com.onyxshop.util.exceptions;

/** Thrown when the enchantment cost table cannot be loaded. */
public class EnchantCostLoadException extends CustomException {
   public EnchantCostLoadException(String message) {
      super(message);
   }
}
