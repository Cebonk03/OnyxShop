package com.onyxshop.methodes;

/**
 * Parses the raw anvil/GUI text entered in the item editor, returning {@code null} for invalid input.
 * Stateless helpers only.
 */
public final class ItemEditorInput {
   private ItemEditorInput() {
   }

   public static Double parsePrice(String input) {
      if (input == null) {
         return null;
      }

      try {
         double price = Double.parseDouble(input.trim());
         if (price == -1.0 || (Double.isFinite(price) && price >= 0.0)) {
            return price;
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
         int parsedValue = Integer.parseInt(input.trim());
         if (parsedValue >= min && parsedValue <= max) {
            return parsedValue;
         }
      } catch (NumberFormatException exception) {
      }

      return null;
   }
}
