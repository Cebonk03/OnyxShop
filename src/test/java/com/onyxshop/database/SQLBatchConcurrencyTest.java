package com.onyxshop.database;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.onyxshop.database.queries.ItemStockQuery;
import com.onyxshop.database.queries.Query;
import com.onyxshop.database.queries.RemoveStockQuery;
import org.junit.jupiter.api.Test;

/**
 * Guards the two write-ordering guarantees of the SQLite batch path:
 * a concurrent addQuery must never corrupt or truncate the set handed to executeBatch,
 * and drain() must flush the older queued batches before the newer in-memory one.
 */
class SQLBatchConcurrencyTest {
   private static final Pattern STOCK_ROW = Pattern.compile("VALUES\\('([^']+)', (-?\\d+)\\)");

   @Test
   void saveLastKeepsWritesAddedWhileItRuns() throws Exception {
      CountDownLatch started = new CountDownLatch(1);
      CountDownLatch release = new CountDownLatch(1);
      List<Query> executed = Collections.synchronizedList(new ArrayList<>());
      AtomicBoolean blockedOnce = new AtomicBoolean(false);

      Database database = recordingDatabase((batch) -> {
         for (Query query : batch) {
            executed.add(query);
            if (blockedOnce.compareAndSet(false, true)) {
               started.countDown();
               release.await(5, TimeUnit.SECONDS);
            }
         }
      });

      SQLBatch batch = new SQLBatch(null, database, SQLBatch.Type.STOCK);
      batch.addQuery(new ItemStockQuery("blocks.stone", 1));

      Thread writer = new Thread(batch::saveLast, "save-last");
      writer.start();
      assertTrue(started.await(5, TimeUnit.SECONDS), "executeBatch was never entered");
      batch.addQuery(new ItemStockQuery("blocks.dirt", 2));
      release.countDown();
      writer.join(5000);
      assertFalse(writer.isAlive(), "saveLast did not return");

      batch.saveLast();

      List<String> keys = new ArrayList<>();
      for (Query query : executed) {
         Matcher matcher = STOCK_ROW.matcher(query.format("itemstock"));
         assertTrue(matcher.find(), "unexpected query " + query);
         keys.add(matcher.group(1));
      }

      assertEquals(2, keys.size(), "a write was lost: " + keys);
      assertTrue(keys.contains("blocks.stone"), keys.toString());
      assertTrue(keys.contains("blocks.dirt"), keys.toString());
   }

   @Test
   void drainWritesQueuedBatchesBeforeTheNewestBatch() throws Exception {
      Map<String, Integer> lastValue = new LinkedHashMap<>();
      List<String> writeOrder = new ArrayList<>();
      Database database = recordingDatabase((batch) -> {
         for (Query query : batch) {
            Matcher matcher = STOCK_ROW.matcher(query.format("itemstock"));
            if (matcher.find()) {
               lastValue.put(matcher.group(1), Integer.parseInt(matcher.group(2)));
               writeOrder.add(matcher.group(1));
            }
         }
      });

      SQLBatch batch = new SQLBatch(null, database, SQLBatch.Type.STOCK);
      for (int index = 0; index < 20; index++) {
         batch.addQuery(new ItemStockQuery("blocks.item" + index, index));
      }

      // The flush above schedules an async task through the (absent) plugin; the batch is queued regardless.
      batch.addQuery(new ItemStockQuery("blocks.item5", 999));
      batch.drain();

      assertEquals(Integer.valueOf(999), lastValue.get("blocks.item5"), "a stale queued value overwrote the newest one");
      assertEquals("blocks.item5", writeOrder.get(writeOrder.size() - 1), "newest batch was not written last: " + writeOrder);
   }

   @Test
   void saveLastFlushesOlderQueuedWritesBeforeTheReset() throws Exception {
      List<Query> executed = Collections.synchronizedList(new ArrayList<>());
      Database database = recordingDatabase((batch) -> executed.addAll(batch));

      SQLBatch batch = new SQLBatch(null, database, SQLBatch.Type.STOCK);
      for (int index = 0; index < 20; index++) {
         batch.addQuery(new ItemStockQuery("blocks.item" + index, index));
      }

      batch.addQuery(new RemoveStockQuery("blocks.stone"));
      batch.saveLast();
      // Simulate the queued async flush completing after saveLast(); a stale batch must not land
      // after the reset and resurrect the stock it removed.
      batch.drain();

      assertTrue(executed.get(executed.size() - 1) instanceof RemoveStockQuery, executed.toString());
   }

   @Test
   void transientlyFailingBatchIsRetriedInPlaceAndKeepsOrder() throws Exception {
      List<Query> executed = Collections.synchronizedList(new ArrayList<>());
      AtomicInteger attempts = new AtomicInteger();
      Database database = flakyDatabase(attempts, 2, executed::addAll);

      SQLBatch batch = new SQLBatch(null, database, SQLBatch.Type.STOCK);
      for (int index = 0; index < 20; index++) {
         batch.addQuery(new ItemStockQuery("blocks.item" + index, index));
      }

      batch.addQuery(new ItemStockQuery("blocks.item5", 999));
      batch.saveLast();

      assertEquals(4, attempts.get(), "the failed batch must be retried in place, then the newer batch runs once");

      List<String> order = new ArrayList<>();
      Map<String, Integer> lastValue = new LinkedHashMap<>();
      for (Query query : executed) {
         Matcher matcher = STOCK_ROW.matcher(query.format("itemstock"));
         assertTrue(matcher.find(), "unexpected query " + query);
         order.add(matcher.group(1));
         lastValue.put(matcher.group(1), Integer.parseInt(matcher.group(2)));
      }

      assertEquals(21, order.size(), "the retried batch must be written exactly once: " + order);
      assertEquals(1, Collections.frequency(order, "blocks.item0"), "retried batch was duplicated: " + order);
      assertEquals(Integer.valueOf(999), lastValue.get("blocks.item5"), "a stale retried value overwrote the newer one");
      assertEquals("blocks.item5", order.get(order.size() - 1), "newer batch was not written last: " + order);
   }

   @Test
   void exhaustedRetriesContinueWithLaterBatches() throws Exception {
      List<Query> executed = Collections.synchronizedList(new ArrayList<>());
      List<Exception> failures = Collections.synchronizedList(new ArrayList<>());
      AtomicInteger attempts = new AtomicInteger();
      Database database = flakyDatabase(attempts, 3, executed::addAll);
      SQLBatchQueue queue = new SQLBatchQueue(null, database, (type, queries, exception) -> failures.add(exception));

      Set<Query> stale = new LinkedHashSet<>();
      for (int index = 0; index < 20; index++) {
         stale.add(new ItemStockQuery("blocks.item" + index, index));
      }

      queue.enqueue(SQLBatch.Type.STOCK, stale);
      queue.enqueue(SQLBatch.Type.STOCK, Collections.singleton(new ItemStockQuery("blocks.fresh", 1)));
      queue.drain();

      assertEquals(4, attempts.get(), "three attempts for the failed batch plus one for the next");
      assertEquals(1, failures.size(), "the exhausted batch must be reported exactly once");
      assertEquals(1, executed.size(), "the later batch must still be written: " + executed);
      Matcher matcher = STOCK_ROW.matcher(executed.get(0).format("itemstock"));
      assertTrue(matcher.find(), "unexpected query " + executed.get(0));
      assertEquals("blocks.fresh", matcher.group(1));
   }

   private static Database recordingDatabase(BatchConsumer consumer) {
      return (Database)Proxy.newProxyInstance(
         Database.class.getClassLoader(),
         new Class<?>[]{Database.class},
         (proxy, method, args) -> {
            if ("executeBatch".equals(method.getName())) {
               consumer.accept((Set<Query>)args[1]);
               return null;
            }

            return defaultReturn(method);
         }
      );
   }

   private static Database flakyDatabase(AtomicInteger attempts, int failures, BatchConsumer consumer) {
      return (Database)Proxy.newProxyInstance(
         Database.class.getClassLoader(),
         new Class<?>[]{Database.class},
         (proxy, method, args) -> {
            if ("executeBatch".equals(method.getName())) {
               if (attempts.incrementAndGet() <= failures) {
                  throw new SQLException("transient batch failure");
               }

               consumer.accept((Set<Query>)args[1]);
               return null;
            }

            return defaultReturn(method);
         }
      );
   }

   private static Object defaultReturn(java.lang.reflect.Method method) {
      Class<?> type = method.getReturnType();
      if (type == boolean.class) {
         return false;
      } else if (type == int.class) {
         return 0;
      } else if (type == long.class) {
         return 0L;
      } else {
         return null;
      }
   }

   private interface BatchConsumer {
      void accept(Set<Query> batch) throws Exception;
   }
}
