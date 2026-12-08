package com.onyxshop.objects;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Guards the carousel window: seven icon slots, wrap-around stepping, and short lists. */
class CarouselWindowTest {
   @Test
   void fillsSevenSlotsAroundTheSelection() {
      assertArrayEquals(new int[]{4, 5, 6, 0, 1, 2, 3}, CarouselWindow.window(0, 7));
      assertArrayEquals(new int[]{7, 8, 9, 0, 1, 2, 3}, CarouselWindow.window(0, 10));
      assertArrayEquals(new int[]{2, 3, 4, 5, 6, 7, 8}, CarouselWindow.window(5, 10));
   }

   @Test
   void keepsShortListsLeftAlignedWithoutWrapDuplicates() {
      assertArrayEquals(new int[]{0, 1, 2, 3, -1, -1, -1}, CarouselWindow.window(0, 4));
      assertArrayEquals(new int[]{0, -1, -1, -1, -1, -1, -1}, CarouselWindow.window(0, 1));
   }

   @Test
   void stepsWithWrapAround() {
      assertEquals(9, CarouselWindow.step(0, 10, -1));
      assertEquals(0, CarouselWindow.step(9, 10, 1));
      assertEquals(0, CarouselWindow.step(0, 1, 1));
   }
}
