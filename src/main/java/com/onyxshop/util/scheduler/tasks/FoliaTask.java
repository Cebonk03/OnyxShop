package com.onyxshop.util.scheduler.tasks;

import com.onyxshop.util.scheduler.ScheduledTask;

/**
 * {@link ScheduledTask} handle wrapping a Folia scheduled task. Cancellation is
 * forwarded to the region scheduler; the wrapper holds no state of its own.
 */
public class FoliaTask implements ScheduledTask {
   private final io.papermc.paper.threadedregions.scheduler.ScheduledTask task;

   public FoliaTask(io.papermc.paper.threadedregions.scheduler.ScheduledTask scheduledTask) {
      this.task = scheduledTask;
   }

   @Override
   public void cancel() {
      this.task.cancel();
   }
}
