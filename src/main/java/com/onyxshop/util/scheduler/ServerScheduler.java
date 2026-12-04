package com.onyxshop.util.scheduler;

import com.onyxshop.OnyxShop;
import org.bukkit.entity.Player;

/**
 * Abstraction over the server's scheduling backend. Two implementations exist:
 * a plain Bukkit scheduler and a Folia region scheduler; call sites should depend
 * on this interface so the plugin runs on both platforms.
 *
 * <p>Synchronous methods execute on the thread that owns the target (the main
 * server thread on Bukkit, the owning region thread on Folia). The {@code Async}
 * variants execute off the server/region threads and must not touch the world or
 * entities. The {@code Killable} variants run on a private two-thread scheduled
 * executor pool and return a task whose {@link ScheduledTask#cancel()} interrupts
 * a running job. All delay/period arguments are in server ticks unless stated.</p>
 */
public interface ServerScheduler {
   /** Runs {@code task} once on the next server/region tick. */
   ScheduledTask runTask(OnyxShop plugin, Runnable task);

   /**
    * Runs {@code task} once on the next tick, for {@code player}.
    * On Folia this requires the player's owning region; on Bukkit it degrades to
    * {@link #runTask(OnyxShop, Runnable)}.
    */
   ScheduledTask runTaskFor(OnyxShop plugin, Runnable task, Player player);

   /** Runs {@code task} once after {@code delay} ticks. */
   ScheduledTask runTaskLater(OnyxShop plugin, Runnable task, long delay);

   /** Runs {@code task} once after {@code delay} ticks, for {@code player}. */
   ScheduledTask runTaskLaterFor(OnyxShop plugin, Runnable task, Player player, long delay);

   /**
    * Runs {@code task} repeatedly: first after {@code delay} ticks, then every
    * {@code period} ticks.
    */
   ScheduledTask runTaskTimer(OnyxShop plugin, Runnable task, long delay, long period);

   /** Runs {@code task} once on an async thread. */
   ScheduledTask runTaskAsync(OnyxShop plugin, Runnable task);

   /** Runs {@code task} once on an async thread after {@code delay} ticks. */
   ScheduledTask runTaskLaterAsync(OnyxShop plugin, Runnable task, long delay);

   /**
    * Runs {@code task} repeatedly on an async thread: first after {@code delay}
    * ticks, then every {@code period} ticks.
    */
   ScheduledTask runTaskAsyncTimer(OnyxShop plugin, Runnable task, long delay, long period);

   /** Runs {@code task} on the plugin's private pool immediately. */
   void runKillableTask(Runnable task);

   /** Runs {@code task} on the private pool after {@code delay} ticks. */
   ScheduledTask runKillableTaskLater(Runnable task, long delay);

   /**
    * Runs {@code task} on the private pool: first after {@code delay} ticks, then
    * every {@code period} ticks.
    */
   ScheduledTask runKillableTaskTimer(Runnable task, long delay, long period);

   /**
    * Cancels every task owned by {@code plugin} and shuts down the private pool.
    * Called on disable; the scheduler is not reusable afterwards.
    */
   void cancelTasks(OnyxShop plugin);
}
