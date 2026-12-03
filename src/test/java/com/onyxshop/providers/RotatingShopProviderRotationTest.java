package com.onyxshop.providers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Guards the terminating rotation selector for the final partial rotation. */
class RotatingShopProviderRotationTest {
   private static final String SECTION = "rotating";

   @Test
   void finalPartialRotationDoesNotSpinWhenUnseenItemsRunOut() {
      List<String> items = new ArrayList<>(Arrays.asList(
         "a", "b", "c", "d", "e", "f", "g", "h", "i", "j"
      ));
      List<String> history = new ArrayList<>();
      for (String item : items.subList(0, 9)) {
         history.add(SECTION + "." + item);
      }

      List<String> picked = RotatingShopProvider.selectNextItems(items, history, 3, false, new Random(1L), SECTION);

      assertEquals(3, picked.size());
      assertTrue(picked.contains(SECTION + ".j"), picked.toString());
      assertEquals(3, new HashSet<>(picked).size(), "a rotation repeated an item while one was unseen");
      assertTrue(history.isEmpty(), "the completed cycle must reset its history");
   }

   @Test
   void moreSlotsThanDistinctItemsStillFillsTheRotation() {
      List<String> items = new ArrayList<>(Arrays.asList("a", "b"));

      List<String> picked = RotatingShopProvider.selectNextItems(items, new ArrayList<>(), 3, false, new Random(1L), SECTION);

      assertEquals(3, picked.size());
      assertEquals(2, new HashSet<>(picked).size());
   }

   @Test
   void emptyShopReturnsAnEmptyRotation() {
      assertTrue(RotatingShopProvider.selectNextItems(new ArrayList<>(), new ArrayList<>(), 3, false, new Random(1L), SECTION).isEmpty());
   }
}
