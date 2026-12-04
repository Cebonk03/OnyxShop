package com.onyxshop.util.exceptions;

/** Thrown when an item-provider entry cannot be loaded. */
public class ItemProviderLoadException extends CustomException {
   public ItemProviderLoadException(String itemId) {
      super(itemId);
   }
}
