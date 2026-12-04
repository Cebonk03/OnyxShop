package com.onyxshop.util.scheduler.tasks;

import java.util.concurrent.Future;
import com.onyxshop.util.scheduler.ScheduledTask;

/**
 * {@link ScheduledTask} handle over a {@link Future} from the plugin's private
 * executor pool. Cancelling interrupts a currently running job
 * ({@code cancel(true)}), unlike the Bukkit/Folia handles which only cancel
 * future runs.
 */
public class KillableTask implements ScheduledTask {
   private final Future<?> task;

   public KillableTask(Future<?> future) {
      this.task = future;
   }

   @Override
   public void cancel() {
      this.task.cancel(true);
   }
}
