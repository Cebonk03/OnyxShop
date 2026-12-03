package com.onyxshop.objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

/** Guards the rotation-window size used to avoid showing an item again before every item was seen. */
class RotateHistoryTest {
   @Test
   void roundsTheWindowUpInsteadOfTruncatingIt() {
      assertEquals(4, RotateHistory.getRequiredRotations(10, 3));
      assertEquals(3, RotateHistory.getRequiredRotations(9, 3));
   }

   @Test
   void neverCreatesAZeroOrNegativeWindow() {
      assertEquals(1, RotateHistory.getRequiredRotations(0, 3));
      assertEquals(1, RotateHistory.getRequiredRotations(10, 0));
   }

   @Test
   void clearsHistoryAfterTheConfiguredNumberOfRotations() {
      RotateHistory history = new RotateHistory(2);
      history.rotate(Collections.singletonList("first"));
      assertEquals(Collections.singletonList("first"), history.getHistory());

      history.rotate(Arrays.asList("second", "third"));
      assertTrue(history.getHistory().isEmpty());
      assertEquals(0, history.getCurrentRotation());
   }
}
