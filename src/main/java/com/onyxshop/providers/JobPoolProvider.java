package com.onyxshop.providers;

import java.util.concurrent.atomic.AtomicBoolean;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ScheduledRestockJob;
import com.onyxshop.util.PoolJob;
import com.onyxshop.util.scheduler.ScheduledTask;

/**
 * Batches delayed restock work into a {@link PoolJob} so many per-item restocks are flushed in a
 * single scheduler run. The current pool and its expiry task are guarded by {@code synchronized}
 * methods; jobs may run asynchronously when the batch fills before the delay elapses.
 */
public class JobPoolProvider {
   private final OnyxShop plugin;
   private PoolJob currentPool;
   private ScheduledTask expireTask;
   private final AtomicBoolean isRunning = new AtomicBoolean(false);
   private int MAX_POOL_SIZE;
   private long delay;
   private int poolID = 0;

   public JobPoolProvider(OnyxShop plugin) {
      this.plugin = plugin;
   }

   public void init() {
      this.MAX_POOL_SIZE = ConfigManager.getConfig().getInt("scheduler.job-pool.max-size", 50);
      this.delay = ConfigManager.getConfig().getLong("scheduler.job-pool.execution-delay-ticks", 2L);
      SendMessage.infoMessage("Created job pool provider with max size of " + this.MAX_POOL_SIZE + " and execution delay of " + this.delay + "ticks");
   }

   /**
    * Queues a sell-limit restock; the batch is flushed immediately once it reaches
    * {@code max-pool-size}.
    */
   public synchronized void executeRestockItemLimit(String itemId, int restockTime, long limit) {
      if (this.currentPool == null) {
         this.createNewPoolAndSchedule();
      }

      int poolSize = this.currentPool
         .addAndGetSize(new ScheduledRestockJob(() -> this.plugin.getLimitedSellProvider().restockItem(itemId, restockTime, limit), itemId, restockTime, limit));
      if (poolSize >= this.MAX_POOL_SIZE) {
         this.executePoolNow(this.currentPool, true);
      }
   }

   /**
    * Queues a global-stock restock; the batch is flushed immediately once it reaches
    * {@code max-pool-size}.
    */
   public synchronized void executeRestockItemStock(String itemId, int restockTime, long stock) {
      if (this.currentPool == null) {
         this.createNewPoolAndSchedule();
      }

      int poolSize = this.currentPool
         .addAndGetSize(new ScheduledRestockJob(() -> this.plugin.getLimitedStockProvider().restockItem(itemId, restockTime, stock), itemId, restockTime, stock));
      if (poolSize >= this.MAX_POOL_SIZE) {
         this.executePoolNow(this.currentPool, true);
      }
   }

   private synchronized void createNewPoolAndSchedule() {
      if (this.currentPool != null) {
         this.executePoolNow(this.currentPool, true);
      }

      this.poolID++;
      this.currentPool = new PoolJob(this.poolID);
      this.expireTask = this.plugin.runTaskLater(() -> this.executePoolNow(this.currentPool, false), this.delay);
   }

   private synchronized void executePoolNow(PoolJob poolJob, boolean async) {
      this.expireTask.cancel();
      this.currentPool = null;
      if (async) {
         this.plugin.runTask(poolJob::execute);
      } else {
         poolJob.execute();
      }

      this.isRunning.lazySet(false);
   }
}
