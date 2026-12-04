package com.onyxshop.util.exceptions;

/** Thrown when a modifier entry cannot be loaded. */
public class ModifierLoadException extends CustomException {
   public ModifierLoadException(String message) {
      super(message);
   }
}
