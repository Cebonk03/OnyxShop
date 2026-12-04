package com.onyxshop.util.scheduler.tasks;

import com.onyxshop.util.scheduler.ScheduledTask;

/**
 * {@link ScheduledTask} handle wrapping a classic Bukkit task. Cancellation is
 * forwarded to the underlying task; the wrapper holds no state of its own.
 */
public class BukkitTask implements ScheduledTask {
   private final org.bukkit.scheduler.BukkitTask task;

   public BukkitTask(org.bukkit.scheduler.BukkitTask bukkitTask) {
      this.task = bukkitTask;
   }

   @Override
   public void cancel() {
      this.task.cancel();
   }
}
