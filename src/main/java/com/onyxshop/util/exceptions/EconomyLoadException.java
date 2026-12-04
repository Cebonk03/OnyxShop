package com.onyxshop.util.exceptions;

/** Thrown when an economy provider cannot be initialized. */
public class EconomyLoadException extends CustomException {
   public EconomyLoadException(String message) {
      super(message);
   }
}
