package com.onyxshop.util;

/**
 * Kinds of transaction commands a shop can attach. Each constant maps to the
 * config compound that stores its command list.
 */
public enum CommandType {
   CLICK,
   BUY,
   SELL;

   private CommandType() {
   }

   /** Returns the config key holding commands for this transaction kind. */
   public String getCompound() {
      switch (this) {
         case CLICK:
            return "click-commands";
         case BUY:
         default:
            return "buy-commands";
         case SELL:
            return "sell-commands";
      }
   }
}
