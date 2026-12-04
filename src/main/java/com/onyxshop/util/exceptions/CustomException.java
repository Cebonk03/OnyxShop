package com.onyxshop.util.exceptions;

/** Base for the plugin's checked configuration/provider exceptions; its message is already player-formatted. */
public class CustomException extends Exception {
   public CustomException(String message) {
      super(message);
   }

   @Override
   public String toString() {
      return this.getMessage();
   }
}
