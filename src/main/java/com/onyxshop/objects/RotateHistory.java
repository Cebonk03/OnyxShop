package com.onyxshop.objects;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
* Tracks which items a rotating shop has already displayed during the current rotation
* window. A window closes after the configured number of rotations, at which point the
* recorded history is cleared so items can appear again.
*/
public class RotateHistory {
   private final int rotations;
   private final AtomicInteger currentRotation = new AtomicInteger(0);
   private final ArrayList<String> history = new ArrayList<>();

   public RotateHistory(int maxRotations) {
      this.rotations = Math.max(1, maxRotations);
   }

   public static int getRequiredRotations(int displayItems, int totalSlots) {
      // Divide as double before rounding. Integer division truncated the window, so with
      // 10 display items and 3 slots the history reset after 3 rotations (9 items) and an
      // unseen item could be skipped while an earlier one repeated.
      return totalSlots <= 0 ? 1 : Math.max(1, (int)Math.ceil((double)displayItems / totalSlots));
   }

   public ArrayList<String> getHistory() {
      return this.history;
   }

   public int getCurrentRotation() {
      return this.currentRotation.get();
   }

   public void rotate(List<String> addedItemIds) {
      this.history.addAll(addedItemIds);
      if (this.currentRotation.incrementAndGet() == this.rotations) {
         this.currentRotation.set(0);
         this.history.clear();
      }
   }
}
