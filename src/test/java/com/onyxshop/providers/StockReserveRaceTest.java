package com.onyxshop.providers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.onyxshop.OnyxShop;
import com.onyxshop.database.Database;
import com.onyxshop.database.SQLBatch;
import com.onyxshop.objects.ShopItem;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Guards the buy-side stock contract: the availability check and the decrement used to be two
 * unlocked steps, so two Folia region threads could both buy the last unit. reserveStock() must
 * hand out each unit exactly once.
 */
class StockReserveRaceTest {
   private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000002");
   private static LimitedStockProvider provider;
   private static ProbeItem item;

   @BeforeAll
   static void setUp() throws Exception {
      OnyxShop plugin = allocate(OnyxShop.class);
      setField(plugin, "itemStock", true);
      setField(plugin, "displayCache", true);
      setField(plugin, "metaUtils", metaUtils());

      Database database = (Database)Proxy.newProxyInstance(
         Database.class.getClassLoader(),
         new Class<?>[]{Database.class},
         (proxy, method, args) -> defaults(method)
      );

      provider = allocate(LimitedStockProvider.class);
      setField(provider, "plugin", plugin);
      setField(provider, "database", database);
      setField(provider, "cache", true);
      setField(provider, "sqlBatch", new SQLBatch(plugin, database, SQLBatch.Type.STOCK));
      setField(provider, "STOCK_LOCK", new Object());
      setField(provider, "itemStocks", new ConcurrentHashMap<>());
      setField(provider, "CASHED_GLOBAL_STOCK", new ConcurrentHashMap<>());
      ConcurrentHashMap<String, Map<UUID, Integer>> playerStock = new ConcurrentHashMap<>();
      playerStock.put("audit.item", new ConcurrentHashMap<>());
      setField(provider, "CASHED_PLAYER_STOCK", playerStock);
      setField(provider, "GLOBAL_RESTOCK_TIMER", new ConcurrentHashMap<>());
      setField(provider, "PLAYER_RESTOCK_TIMER", new ConcurrentHashMap<>());
      setField(provider, "restockSchedulers", new ConcurrentHashMap<>());

      item = allocate(ProbeItem.class);
      item.setMode(2);
      provider.setItemStock("audit.item", PLAYER, 2, 1);
   }

   @BeforeEach
   void resetFixture() {
      item.setMode(2);
      provider.setItemStock("audit.item", PLAYER, 2, 1);
   }

   @AfterAll
   static void tearDown() {
      provider = null;
   }

   @Test
   void lastUnitCannotBeReservedTwice() throws Exception {
      int threads = 4;
      CountDownLatch start = new CountDownLatch(1);
      CountDownLatch done = new CountDownLatch(threads);
      AtomicInteger reservedTotal = new AtomicInteger();
      for (int i = 0; i < threads; i++) {
         new Thread(() -> {
            try {
               start.await();
               reservedTotal.addAndGet(provider.reserveStock(item, PLAYER, 1));
            } catch (InterruptedException exception) {
            } finally {
               done.countDown();
            }
         }).start();
      }

      start.countDown();
      assertEquals(true, done.await(10, TimeUnit.SECONDS), "reservation threads did not finish");
      assertEquals(1, reservedTotal.get(), "the single unit was handed to more than one buyer");
      assertEquals(0, provider.getItemStock(item, PLAYER, false), "stock must be exhausted");
   }

   @Test
   void buyItemsSafeReturnsActuallyChargedAmount() {
      provider.setItemStock("audit.item", PLAYER, 2, 5);

      assertEquals(2, provider.buyItemsSafe(item, PLAYER, 2));
      assertEquals(3, provider.getItemStock(item, PLAYER, false), "remaining stock must reflect only two bought units");
   }

   @Test
   void unlimitedBuyReturnsRequestedAmount() {
      item.setMode(0);
      try {
         assertEquals(3, provider.buyItemsSafe(item, PLAYER, 3));
      } finally {
         item.setMode(2);
      }
   }

   private static void setField(Object target, String name, Object value) throws Exception {
      Class<?> type = target.getClass();
      while (type != null) {
         try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
            return;
         } catch (NoSuchFieldException exception) {
            type = type.getSuperclass();
         }
      }

      throw new NoSuchFieldException(name);
   }

   private static com.onyxshop.util.MetaUtils metaUtils() {
      return (com.onyxshop.util.MetaUtils)Proxy.newProxyInstance(
         com.onyxshop.util.MetaUtils.class.getClassLoader(),
         new Class<?>[]{com.onyxshop.util.MetaUtils.class},
         (proxy, method, args) -> defaults(method)
      );
   }

   private static <T> T allocate(Class<T> target) throws Exception {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
      theUnsafe.setAccessible(true);
      Object unsafe = theUnsafe.get(null);
      return target.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, target));
   }

   private static Object defaults(Method method) {
      Class<?> type = method.getReturnType();
      if (type == boolean.class) return false;
      if (type == int.class) return 0;
      if (type == long.class) return 0L;
      if (type == double.class) return 0.0D;
      if (type == float.class) return 0.0F;
      if (type == short.class) return (short)0;
      if (type == byte.class) return (byte)0;
      if (type == char.class) return (char)0;
      if (type == Map.class) return new HashMap<>();
      if (type == List.class) return new ArrayList<>();
      if (type == Set.class) return new HashSet<>();
      return null;
   }

   public static class ProbeItem extends ShopItem {
      private int mode;

      ProbeItem() {
         super(null, null, "audit.item");
      }

      void setMode(int value) {
         this.mode = value;
      }

      @Override
      public int getLimitedStockMode() {
         return this.mode;
      }

      @Override
      public String getItemPath() {
         return "audit.item";
      }
   }
}
