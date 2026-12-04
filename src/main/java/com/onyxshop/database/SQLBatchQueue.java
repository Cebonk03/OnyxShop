package com.onyxshop.database;

import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.queries.Query;
import com.onyxshop.methodes.SendMessage;

public class SQLBatchQueue {
   private static final int MAX_ATTEMPTS = 3;
   private static final long[] RETRY_DELAY_MS = {100L, 500L};
   private static final long REQUEUE_DELAY_TICKS = 600L;
   private final OnyxShop plugin;
   private final Database database;
   private final SQLBatchQueue.BatchFailureHandler failureHandler;
   private final ConcurrentLinkedQueue<SQLBatchQueue.Batch> queue = new ConcurrentLinkedQueue<>();
   private final AtomicBoolean running = new AtomicBoolean(false);
   private final AtomicInteger failedBatches = new AtomicInteger();

   public SQLBatchQueue(OnyxShop plugin, Database database) {
      this(plugin, database, (type, queries, exception) -> {
         SendMessage.errorMessage(
            "Failed to execute queued SQL batch "
               + type
               + " ("
               + queries
               + " queries) after "
               + MAX_ATTEMPTS
               + " attempts: "
               + exception.getMessage()
         );
         exception.printStackTrace();
      });
   }

   SQLBatchQueue(OnyxShop plugin, Database database, SQLBatchQueue.BatchFailureHandler failureHandler) {
      this.plugin = plugin;
      this.database = database;
      this.failureHandler = failureHandler;
   }

   public void addToQueue(SQLBatch.Type type, Set<Query> values) {
      this.enqueue(type, values);
      this.schedule();
   }

   /** Enqueues without scheduling, for shutdown flush paths that drain synchronously. */
   void enqueue(SQLBatch.Type type, Set<Query> values) {
      this.queue.add(new SQLBatchQueue.Batch(type, values));
   }

   private void schedule() {
      if (this.running.compareAndSet(false, true)) {
         if (this.plugin != null) {
            this.plugin.runTaskAsync(this::execute);
         } else {
            this.running.set(false);
         }
      }
   }

   public synchronized void drain() {
      // Reuse execute() so the running flag and queue are always reconciled after the final poll.
      // A batch added between that poll and the flag reset is picked up instead of being stranded.
      this.execute();
   }

   private synchronized void execute() {
      while (true) {
         SQLBatchQueue.Batch batch;
         if ((batch = this.queue.poll()) != null) {
            this.executeWithRetry(batch);
         } else {
            this.running.set(false);
            if (this.queue.isEmpty() || !this.running.compareAndSet(false, true)) {
               return;
            }
         }
      }
   }

   private void executeWithRetry(SQLBatchQueue.Batch batch) {
      for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
         try {
            this.database.executeBatch(batch.type, batch.batch);
            return;
         } catch (Exception exception) {
            if (attempt == MAX_ATTEMPTS) {
               this.failedBatches.incrementAndGet();
               this.failureHandler.failed(batch.type, batch.batch.size(), exception);
               if (!batch.requeued) {
                  batch.requeued = true;
                  if (this.plugin != null) {
                     this.plugin.runTaskLater(() -> this.addToQueue(batch.type, batch.batch), REQUEUE_DELAY_TICKS);
                  }
               }

               return;
            }

            try {
               Thread.sleep(RETRY_DELAY_MS[attempt - 1]);
            } catch (InterruptedException interruptedException) {
               Thread.currentThread().interrupt();
               SendMessage.warnMessage(
                  "Interrupted while retrying queued SQL batch "
                     + batch.type
                     + " ("
                     + batch.batch.size()
                     + " queries): "
                     + exception.getMessage()
               );
               return;
            }
         }
      }
   }

   interface BatchFailureHandler {
      void failed(SQLBatch.Type type, int queries, Exception exception);
   }

   public int getFailedBatchCount() {
      return this.failedBatches.get();
   }

   private static class Batch {
      private final SQLBatch.Type type;
      private final Set<Query> batch;
      private boolean requeued;

      private Batch(SQLBatch.Type type, Set<Query> values) {
         this.type = type;
         this.batch = values;
      }
   }
}
