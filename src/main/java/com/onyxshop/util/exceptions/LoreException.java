package com.onyxshop.util.exceptions;

/** Thrown when lore text cannot be interpreted. */
public class LoreException extends Exception {
   public LoreException(String lore) {
      super(lore);
   }
}
