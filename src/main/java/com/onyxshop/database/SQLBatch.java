package com.onyxshop.database;

import java.util.LinkedHashSet;
import java.util.Set;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.queries.Query;

/**
 * Per-table write buffer for one {@link SQLBatch.Type}. Queries are deduplicated and kept in
 * insertion order; the buffer auto-flushes to the {@link SQLBatchQueue} once it reaches 20
 * entries, or on {@link #saveLast()}. Instances are used from the server thread, so all mutation
 * is guarded by the batch's own monitor.
 */
public class SQLBatch {
   // 20 entries fit under the default 0.75 load factor without a resize at capacity 32.
   private final Set<Query> batch = new LinkedHashSet<>(32);
   private final Database database;
   private final SQLBatch.Type type;
   private final SQLBatchQueue queue;

   public SQLBatch(OnyxShop plugin, Database database, SQLBatch.Type type) {
      this.database = database;
      this.type = type;
      this.queue = new SQLBatchQueue(plugin, database);
   }

   public void addQuery(Query query) {
      synchronized (this.batch) {
         // New keys take the single-insert path. Existing keys are re-inserted so the newest
         // value for that key is the one that gets flushed, at the end of the batch.
         if (!this.batch.add(query)) {
            this.batch.remove(query);
            this.batch.add(query);
         }

         if (this.batch.size() >= 20) {
            LinkedHashSet<Query> snapshot = new LinkedHashSet<>(this.batch);
            this.queue.addToQueue(this.type, snapshot);
            this.batch.clear();
         }
      }
   }

   /** Flushes the pending snapshot and then drains the shared queue synchronously. */
   public void saveLast() {
      // Enqueue under the same lock as addQuery so a reset cannot be overtaken by a newer batch.
      // The queue remains the single FIFO writer: older queued updates run before this reset, and
      // anything added while draining runs after it. Do not execute the snapshot directly.
      synchronized (this.batch) {
         if (!this.batch.isEmpty()) {
            LinkedHashSet<Query> snapshot = new LinkedHashSet<>(this.batch);
            this.batch.clear();
            this.queue.enqueue(this.type, snapshot);
         }
      }

      this.queue.drain();
   }

   public void drain() {
      this.saveLast();
   }

   /** Logical table group a batch targets; determines the schema prefix and cleanup rules. */
   public static enum Type {
      STOCK,
      SELL_LIMIT,
      TRANSACTION;

      private Type() {
      }
   }
}
