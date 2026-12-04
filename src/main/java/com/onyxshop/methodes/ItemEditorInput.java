package com.onyxshop.methodes;

public final class ItemEditorInput {
   private ItemEditorInput() {
   }

   public static Double parsePrice(String input) {
      if (input == null) {
         return null;
      }

      try {
         double amount = Double.parseDouble(input.trim());
         if (amount == -1.0 || (Double.isFinite(amount) && amount >= 0.0)) {
            return amount;
         }
      } catch (NumberFormatException exception) {
      }

      return null;
   }

   public static Integer parseInt(String input, int min, int max) {
      if (input == null) {
         return null;
      }

      try {
         int value = Integer.parseInt(input.trim());
         if (value >= min && value <= max) {
            return value;
         }
      } catch (NumberFormatException exception) {
      }

      return null;
   }
}
