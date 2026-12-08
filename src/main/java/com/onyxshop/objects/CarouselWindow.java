package com.onyxshop.objects;

import java.util.Arrays;

/**
* Pure index math for the category carousel: which section indexes sit in the seven
* icon slots and how the selection moves. No Bukkit types so it stays unit-testable.
*/
public final class CarouselWindow {
   public static final int VISIBLE = 7;

   private CarouselWindow() {
   }

   /**
    * Moves the selected index by {@code delta}, wrapping at both ends.
    */
   public static int step(int selected, int size, int delta) {
      if (size <= 0) {
         return 0;
      }

      return ((selected + delta) % size + size) % size;
   }

   /**
    * Returns the section index for icon slots 1-7 in order, or {@code -1} for an empty slot.
    * With fewer sections than icon slots the sections keep their natural order instead of
    * wrapping, so the selected section stays visible exactly once.
    */
   public static int[] window(int selected, int size) {
      int[] out = new int[VISIBLE];
      Arrays.fill(out, -1);
      if (size <= 0) {
         return out;
      }

      if (size < VISIBLE) {
         for (int index = 0; index < size; index++) {
            out[index] = index;
         }

         return out;
      }

      for (int offset = -3; offset <= 3; offset++) {
         out[offset + 3] = ((selected + offset) % size + size) % size;
      }

      return out;
   }
}
