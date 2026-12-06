import com.onyxshop.database.SQLBatch;
import com.onyxshop.database.queries.ItemStockQuery;
import com.onyxshop.database.queries.PlayerStockQuery;
import com.onyxshop.database.queries.Query;
import com.onyxshop.database.queries.TransactionQuery;
import com.onyxshop.database.queries.UpdatePlayerStockQuery;
import com.onyxshop.util.Gradient;
import java.lang.management.ManagementFactory;

/**
 * Deterministic microbenchmark for the hot, Bukkit-free paths of a shop transaction:
 * building/deduplicating the per-transaction SQL batch and rendering gradient chat text.
 * One "transaction" is one 20-query batch plus four gradient renders, mirroring the work a
 * purchase produces before the batch queue flushes it off-thread.
 *
 * No randomness, no network, no clock-dependent input: every iteration feeds the same fixed
 * fixture arrays, so the same JVM build produces the same workload each run.
 */
public final class ShopBench {
   private static final String TABLE = "onyx_itemstock";

   private static final String[] ITEMS = {
      "blocks.stone", "blocks.dirt", "blocks.grass_block", "blocks.cobblestone",
      "food.bread", "food.cooked_beef", "food.golden_apple",
      "tools.diamond_pickaxe", "tools.diamond_sword", "tools.iron_axe",
      "armor.diamond_helmet", "armor.diamond_chestplate", "armor.netherite_helmet",
      "misc.ender_pearl", "misc.experience_bottle", "misc.shulker_box",
      "spawners.zombie_spawner", "spawners.skeleton_spawner",
      "blocks.netherrack", "blocks.soul_sand", "blocks.glowstone",
      "food.golden_carrot", "tools.netherite_pickaxe", "armor.elytra"
   };

   private static final String[] UUIDS = {
      "3f2a7d1e-1c4b-4d29-9a2e-0f6a8b1c2d3e",
      "8e1c4f7a-2b6d-4e83-b1f9-5d2c7a9e0b41",
      "c4b9d2e1-7a3f-4c58-8d1e-6f0a2b4c9d73",
      "1a5e8c3b-9d2f-4b71-a6c4-3e8f0d2b5a19",
      "dd7e2b94-5c1a-4f38-9e6b-1a3c5d7f9b28"
   };

   private static final String[] GRADIENT_START = {
      "<gradient:#D4AF37>", "<gradient:#FF0000>", "<gradient:#00AAFF>",
      "<gradient:#7F00FF>", "<gradient:#00FF7F>"
   };

   private static final String[] GRADIENT_END = {
      "</gradient:#FADA6F>", "</gradient:#00FF00>", "</gradient:#AA00FF>",
      "</gradient:#FF9900>", "</gradient:#FFFFFF>"
   };

   private static final String[] GRADIENT_BODY = {
      "Diamond Pickaxe", "Mega Sale & 25% Off", "OnyxShop", "Buy 64 x Golden Apple", "Sell All Items"
   };

   private static long sink;

   private ShopBench() {
   }

   public static void main(String[] args) {
      // Warm up both code paths long enough for C2 to settle before any measurement.
      long warmupUntil = System.nanoTime() + 2_500_000_000L;
      while (System.nanoTime() < warmupUntil) {
         sqlWorkload(400);
         gradientWorkload(1600);
      }

      double nsPerTxn = measureTransaction(9, 3000);
      double sqlNsPerTxn = measureSql(9, 3000);
      double gradientNsPerMsg = measureGradient(9, 12000);
      double bytesPerTxn = measureAllocation(5, 4000);

      emit("ns_per_txn", nsPerTxn);
      emit("sql_ns_per_txn", sqlNsPerTxn);
      emit("gradient_ns_per_msg", gradientNsPerMsg);
      if (!Double.isNaN(bytesPerTxn)) {
         emit("bytes_per_txn", bytesPerTxn);
      }
      // Keep the JIT from discarding the workload results.
      if (sink == 42L) {
         System.out.println("BENCH sink=" + sink);
      }
   }

   /**
    * One synthetic transaction: a 20-entry deduplicating SQL batch (stock, player-stock,
    * player-update and audit-log rows) formatted for a prefixed table name, plus four gradient
    * chat renders.
    */
   private static void transactionWorkload(int transactions) {
      sqlWorkload(transactions);
      gradientWorkload(transactions * 4);
   }

   private static long sqlWorkload(int transactions) {
      long local = 0L;
      for (int txn = 0; txn < transactions; txn++) {
         // Fresh per transaction: with 19 distinct keys the buffer never reaches the 20-entry
         // auto-flush, so the measured cost is add/dedupe alone and no snapshots are retained.
         SQLBatch batch = new SQLBatch(null, null, SQLBatch.Type.STOCK);
         for (int entry = 0; entry < 20; entry++) {
            String item = ITEMS[(txn + entry) % ITEMS.length];
            String uuid = UUIDS[(txn * 7 + entry) % UUIDS.length];
            Query query;
            switch (entry & 3) {
               case 0:
                  query = new ItemStockQuery(item, 1000 + txn);
                  break;
               case 1:
                  query = new PlayerStockQuery(item, uuid, 40 + entry);
                  break;
               case 2:
                  query = new UpdatePlayerStockQuery(item, 20 + entry);
                  break;
               default:
                  query = new TransactionQuery(
                     1700000000000L + txn, uuid, "{\"item\":\"" + item + "\"}", 1, "SELL", "SELL_ALL", "sellall"
                  );
                  break;
            }

            if (entry == 19) {
               // Duplicate the previous update key so every transaction takes the add-first miss
               // and then the remove+add re-insert branch.
               query = new UpdatePlayerStockQuery(ITEMS[(txn + 18) % ITEMS.length], 20 + 18);
            }

            batch.addQuery(query);
            local += query.format(TABLE).length();
            local += query.getValues().size();
         }
      }

      sink += local;
      return local;
   }

   private static long gradientWorkload(int messages) {
      long local = 0L;
      for (int message = 0; message < messages; message++) {
         int index = message % GRADIENT_BODY.length;
         String start = GRADIENT_START[index];
         String end = GRADIENT_END[index];
         String input = start + GRADIENT_BODY[index] + end;
         local += new Gradient(start, end, input).get().length();
      }

      sink += local;
      return local;
   }

   private static double measureTransaction(int rounds, int transactionsPerRound) {
      long[] durations = new long[rounds];
      for (int round = 0; round < rounds; round++) {
         long start = System.nanoTime();
         transactionWorkload(transactionsPerRound);
         durations[round] = System.nanoTime() - start;
      }

      return bestRound(durations) / (double)transactionsPerRound;
   }

   private static double measureSql(int rounds, int transactionsPerRound) {
      long[] durations = new long[rounds];
      for (int round = 0; round < rounds; round++) {
         long start = System.nanoTime();
         sqlWorkload(transactionsPerRound);
         durations[round] = System.nanoTime() - start;
      }

      return bestRound(durations) / (double)transactionsPerRound;
   }

   private static double measureGradient(int rounds, int messagesPerRound) {
      long[] durations = new long[rounds];
      for (int round = 0; round < rounds; round++) {
         long start = System.nanoTime();
         gradientWorkload(messagesPerRound);
         durations[round] = System.nanoTime() - start;
      }

      return bestRound(durations) / (double)messagesPerRound;
   }

   /** Median allocation per transaction, or NaN when the JVM does not expose per-thread counts. */
   private static double measureAllocation(int rounds, int transactionsPerRound) {
      if (!(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean)) {
         return Double.NaN;
      }

      com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
      long threadId = Thread.currentThread().getId();
      if (!bean.isThreadAllocatedMemorySupported() || !bean.isThreadAllocatedMemoryEnabled()) {
         return Double.NaN;
      }

      long best = Long.MAX_VALUE;
      for (int round = 0; round < rounds; round++) {
         long before = bean.getThreadAllocatedBytes(threadId);
         transactionWorkload(transactionsPerRound);
         long after = bean.getThreadAllocatedBytes(threadId);
         best = Math.min(best, after - before);
      }

      return best / (double)transactionsPerRound;
   }

   /** Best round: the cleanest estimate of real throughput under a noisy shared host. */
   private static long bestRound(long[] values) {
      long best = Long.MAX_VALUE;
      for (long value : values) {
         best = Math.min(best, value);
      }
      return best;
   }

   private static void emit(String name, double value) {
      System.out.println("METRIC " + name + "=" + String.format(java.util.Locale.ROOT, "%.3f", value));
   }
}
