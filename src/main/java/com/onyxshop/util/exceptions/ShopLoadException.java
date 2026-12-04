package com.onyxshop.util.exceptions;

/** Thrown when a shop section cannot be loaded. */
public class ShopLoadException extends CustomException {
   public ShopLoadException(String shopId) {
      super(shopId);
   }
}
