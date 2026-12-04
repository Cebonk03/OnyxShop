package com.onyxshop.util;

import com.onyxshop.files.Lang;

/**
 * Transaction metadata: direction (buy/sell), outcome, and originating screen or
 * command. Display names are resolved from the language file on class load.
 */
public class Transaction {
   public Transaction() {
   }

   /** Direction of a transaction. */
   public static enum Mode {
      BUY(Lang.BOUGHT.get().getLegacy()),
      SELL(Lang.SOLD.get().getLegacy());

      private String name;

      private Mode(String displayName) {
         this.name = displayName;
      }

      public String getName() {
         return this.name;
      }

      /** Maps an originating transaction type to its buy/sell direction. */
      public static Transaction.Mode getFromType(Transaction.Type type) {
         return type != Transaction.Type.BUY_SCREEN
               && type != Transaction.Type.BUY_STACKS_SCREEN
               && type != Transaction.Type.QUICK_BUY
               && type != Transaction.Type.SHOPSTAND_BUY_SCREEN
               && type != Transaction.Type.API_BUY
            ? SELL
            : BUY;
      }
   }

   /** Outcome of a transaction attempt. */
   public static enum Result {
      SUCCESS,
      SUCCESS_COMMANDS_EXECUTED,
      ITEM_ERROR,
      DISPLAY_ITEM,
      NEGATIVE_ITEM_PRICE,
      NO_PERMISSIONS,
      REQUIREMENTS_FAILED,
      INSUFFICIENT_FUNDS,
      NO_INVENTORY_SPACE,
      TRANSACTION_CANCELLED,
      NO_ITEMS_FOUND,
      NOT_ENOUGH_ITEMS,
      TO_MANY_ITEMS,
      NO_ITEM_STOCK_LEFT,
      REACHED_SELL_LIMIT,
      CANT_STORE_PAYMENT;

      private Result() {
      }
   }

   /** Screen or command that initiated a transaction. */
   public static enum Type {
      SELL_GUI_SCREEN(Lang.SELLGUI_SCREEN.get().getLegacy()),
      SELL_ALL_COMMAND(Lang.SELLALL_COMMAND.get().getLegacy()),
      SELL_ALL_SCREEN(Lang.SELLALL_SCREEN.get().getLegacy()),
      SELL_SCREEN(Lang.SELL_SCREEN.get().getLegacy()),
      BUY_SCREEN(Lang.BUY_SCREEN.get().getLegacy()),
      BUY_STACKS_SCREEN(Lang.BUYSTACKS_SCREEN.get().getLegacy()),
      QUICK_SELL(Lang.QUICK_SELL.get().getLegacy()),
      QUICK_BUY(Lang.QUICK_BUY.get().getLegacy()),
      SHOPSTAND_BUY_SCREEN(Lang.SHOPSTAND_BUY_SCREEN.get().getLegacy()),
      SHOPSTAND_SELL_SCREEN(Lang.SHOPSTAND_SELL_SCREEN.get().getLegacy()),
      AUTO_SELL_CHEST(Lang.AUTO_SELL_CHEST.get().getLegacy()),
      API_BUY("API buy (%type%)"),
      API_SELL("API sell (%type%)");

      private String name;
      private String customType;

      private Type(String displayName) {
         this.name = displayName;
      }

      public String getName() {
         return this.name;
      }

      /**
       * Specializes an API type with the caller's label, substituting it into the
       * {@code %type%} placeholder of the display name.
       */
      public Transaction.Type withCustomType(String customType) {
         this.customType = customType.toUpperCase().replace(" ", "_");
         this.name = this.name.replace("%type%", this.customType);
         return this;
      }

      /** Enum-style name, suffixed with the custom API type when one was set. */
      public String enumName() {
         return this.name() + (this.customType != null ? "_" + this.customType : "");
      }

      /** Parses a type name, restoring an API type's custom label when present. */
      public static Transaction.Type fromValue(String configuredType) {
         if (configuredType.startsWith("API")) {
            String[] parts = configuredType.split("_", 3);
            Transaction.Type resolvedType = valueOf(parts[0] + "_" + parts[1]);
            resolvedType.name = resolvedType.name.replace("%type%", resolvedType.customType = parts[2]);
            return resolvedType;
         } else {
            return valueOf(configuredType);
         }
      }

      public Transaction.Mode getTransactionMode() {
         return Transaction.Mode.getFromType(this);
      }

      public String getMode() {
         return Transaction.Mode.getFromType(this).getName();
      }
   }
}
