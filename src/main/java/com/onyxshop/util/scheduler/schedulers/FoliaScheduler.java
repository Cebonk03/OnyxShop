package com.onyxshop.util.scheduler.schedulers;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import io.papermc.paper.threadedregions.scheduler.AsyncScheduler;
import io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import com.onyxshop.OnyxShop;
import com.onyxshop.util.scheduler.ScheduledTask;
import com.onyxshop.util.scheduler.ServerScheduler;
import com.onyxshop.util.scheduler.tasks.FoliaTask;
import com.onyxshop.util.scheduler.tasks.KillableTask;
import org.bukkit.entity.Player;

/**
 * {@link ServerScheduler} backed by Folia's region schedulers. Plain tasks run on
 * the global region; player-targeted tasks run on the player's owning region so
 * entity access stays single-threaded. If the player's scheduler refuses the
 * task (for example the entity is already removed), a no-op handle is returned
 * rather than scheduling on the wrong thread.
 *
 * <p>Killable tasks use a private two-thread pool ({@code ONYX_UTIL_THREAD}); they
 * are not region-bound and must not touch world state.
 * {@link #cancelTasks(OnyxShop)} cancels both region schedulers and shuts the
 * pool down for good.</p>
 */
public class FoliaScheduler implements ServerScheduler {
   private final GlobalRegionScheduler globalRegionScheduler;
   private final AsyncScheduler asyncScheduler;
   private final ScheduledExecutorService thread = Executors.newScheduledThreadPool(
      2, new ThreadFactoryBuilder().setNameFormat("ONYX_UTIL_THREAD #%d").build()
   );

   public FoliaScheduler(OnyxShop plugin) {
      this.globalRegionScheduler = plugin.getServer().getGlobalRegionScheduler();
      this.asyncScheduler = plugin.getServer().getAsyncScheduler();
   }

   @Override
   public ScheduledTask runTask(OnyxShop plugin, Runnable task) {
      return new FoliaTask(this.globalRegionScheduler.run(plugin, scheduled -> task.run()));
   }

   @Override
   public ScheduledTask runTaskFor(OnyxShop plugin, Runnable task, Player player) {
      io.papermc.paper.threadedregions.scheduler.ScheduledTask scheduledTask = player.getScheduler().run(plugin, scheduled -> task.run(), null);
      return scheduledTask != null ? new FoliaTask(scheduledTask) : () -> {
      };
   }

   @Override
   public ScheduledTask runTaskLaterFor(OnyxShop plugin, Runnable task, Player player, long delay) {
      if (delay <= 0L) {
         return this.runTaskFor(plugin, task, player);
      }

      io.papermc.paper.threadedregions.scheduler.ScheduledTask scheduledTask = player.getScheduler()
         .runDelayed(plugin, scheduled -> task.run(), null, delay);
      return scheduledTask != null ? new FoliaTask(scheduledTask) : () -> {
      };
   }

   @Override
   public ScheduledTask runTaskLater(OnyxShop plugin, Runnable task, long delay) {
      return (ScheduledTask)(delay <= 0L ? this.runTask(plugin, task) : new FoliaTask(this.globalRegionScheduler.runDelayed(plugin, scheduled -> task.run(), delay)));
   }

   @Override
   public ScheduledTask runTaskTimer(OnyxShop plugin, Runnable task, long delay, long period) {
      if (delay <= 0L) {
         delay = 1L;
      }

      return new FoliaTask(this.globalRegionScheduler.runAtFixedRate(plugin, scheduled -> task.run(), delay, period));
   }

   @Override
   public ScheduledTask runTaskAsync(OnyxShop plugin, Runnable task) {
      return new FoliaTask(this.asyncScheduler.runNow(plugin, scheduled -> task.run()));
   }

   @Override
   public ScheduledTask runTaskLaterAsync(OnyxShop plugin, Runnable task, long delay) {
      return (ScheduledTask)(delay <= 0L
         ? this.runTaskAsync(plugin, task)
         : new FoliaTask(this.asyncScheduler.runDelayed(plugin, scheduled -> task.run(), delay * 50L, TimeUnit.MILLISECONDS)));
   }

   @Override
   public ScheduledTask runTaskAsyncTimer(OnyxShop plugin, Runnable task, long delay, long period) {
      if (delay <= 0L) {
         delay = 1L;
      }

      return new FoliaTask(this.asyncScheduler.runAtFixedRate(plugin, scheduled -> task.run(), delay * 50L, period * 50L, TimeUnit.MILLISECONDS));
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
      this.asyncScheduler.cancelTasks(plugin);
      this.globalRegionScheduler.cancelTasks(plugin);
      this.thread.shutdownNow();
   }
}
