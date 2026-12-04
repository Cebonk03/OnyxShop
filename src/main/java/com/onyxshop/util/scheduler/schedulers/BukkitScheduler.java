package com.onyxshop.util.scheduler.schedulers;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import com.onyxshop.OnyxShop;
import com.onyxshop.util.scheduler.ScheduledTask;
import com.onyxshop.util.scheduler.ServerScheduler;
import com.onyxshop.util.scheduler.tasks.BukkitTask;
import com.onyxshop.util.scheduler.tasks.KillableTask;
import org.bukkit.entity.Player;

/**
 * {@link ServerScheduler} backed by the classic Bukkit scheduler. Synchronous
 * tasks always run on the main server thread; player-targeted variants collapse
 * to the same main-thread dispatch because Bukkit has no per-region threads.
 *
 * <p>Killable tasks use a private two-thread pool ({@code ONYX_UTIL_THREAD}), so
 * they run concurrently with the server thread and must not touch world state.
 * {@link #cancelTasks(OnyxShop)} shuts that pool down for good.</p>
 */
public class BukkitScheduler implements ServerScheduler {
   private final org.bukkit.scheduler.BukkitScheduler scheduler;
   private final ScheduledExecutorService thread = Executors.newScheduledThreadPool(
      2, new ThreadFactoryBuilder().setNameFormat("ONYX_UTIL_THREAD #%d").build()
   );

   public BukkitScheduler(OnyxShop plugin) {
      this.scheduler = plugin.getServer().getScheduler();
   }

   @Override
   public ScheduledTask runTask(OnyxShop plugin, Runnable task) {
      return new BukkitTask(this.scheduler.runTask(plugin, task));
   }

   @Override
   public ScheduledTask runTaskFor(OnyxShop plugin, Runnable task, Player player) {
      return new BukkitTask(this.scheduler.runTask(plugin, task));
   }

   @Override
   public ScheduledTask runTaskLater(OnyxShop plugin, Runnable task, long delay) {
      return new BukkitTask(this.scheduler.runTaskLater(plugin, task, delay));
   }

   @Override
   public ScheduledTask runTaskLaterFor(OnyxShop plugin, Runnable task, Player player, long delay) {
      return new BukkitTask(this.scheduler.runTaskLater(plugin, task, delay));
   }

   @Override
   public ScheduledTask runTaskTimer(OnyxShop plugin, Runnable task, long delay, long period) {
      return new BukkitTask(this.scheduler.runTaskTimer(plugin, task, delay, period));
   }

   @Override
   public ScheduledTask runTaskAsync(OnyxShop plugin, Runnable task) {
      return new BukkitTask(this.scheduler.runTaskAsynchronously(plugin, task));
   }

   @Override
   public ScheduledTask runTaskLaterAsync(OnyxShop plugin, Runnable task, long delay) {
      return new BukkitTask(this.scheduler.runTaskLaterAsynchronously(plugin, task, delay));
   }

   @Override
   public ScheduledTask runTaskAsyncTimer(OnyxShop plugin, Runnable task, long delay, long period) {
      return new BukkitTask(this.scheduler.runTaskTimerAsynchronously(plugin, task, delay, period));
   }

   @Override
   public void runKillableTask(Runnable task) {
      this.thread.execute(task);
   }

   @Override
   public ScheduledTask runKillableTaskLater(Runnable task, long delay) {
      return new KillableTask(this.thread.schedule(task, delay * 50L, TimeUnit.MILLISECONDS));
   }

   @Override
   public ScheduledTask runKillableTaskTimer(Runnable task, long delay, long period) {
      return new KillableTask(this.thread.scheduleAtFixedRate(task, delay * 50L, period * 50L, TimeUnit.MILLISECONDS));
   }

   @Override
   public void cancelTasks(OnyxShop plugin) {
      this.scheduler.cancelTasks(plugin);
      this.thread.shutdownNow();
   }
}
