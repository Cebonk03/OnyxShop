package com.onyxshop.objects;

import com.onyxshop.methodes.SendMessage;

/**
* A queued restock action for one shop item, carrying the runnable to execute and the next
* fire time. Instances are immutable; scheduling state lives in the restock provider.
*/
public class ScheduledRestockJob {
   private final Runnable onExecute;
   private final String item;
   private final int mode;
   private final long nextFire;

   public ScheduledRestockJob(Runnable task, String itemId, int restockTime, long nextFireTime) {
      this.onExecute = task;
      this.item = itemId;
      this.mode = restockTime;
      this.nextFire = nextFireTime;
   }

   public void execute() {
      try {
         this.onExecute.run();
         if (this.mode == 1) {
            SendMessage.logDebugMessage(
               "Item '" + this.item + "' has been restocked successfully for global restock and will next schedule at " + this.nextFire
            );
         } else if (this.mode == 2) {
            SendMessage.logDebugMessage("Item '" + this.item + "' has been restocked successfully for every player and will next schedule at " + this.nextFire);
         }
      } catch (Exception exception) {
         SendMessage.warnMessage("Failed to execute restock job for shop item '" + this.item + "' and stock mode " + this.mode);
      }
   }
}
