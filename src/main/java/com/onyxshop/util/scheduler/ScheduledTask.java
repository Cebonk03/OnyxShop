package com.onyxshop.util.scheduler;

/**
 * Handle to a task scheduled through {@link ServerScheduler}. Backed by either a
 * Bukkit task, a Folia scheduled task, or a {@link java.util.concurrent.Future}
 * from the plugin's private executor, depending on which scheduler created it.
 */
public interface ScheduledTask {
   void cancel();
}
