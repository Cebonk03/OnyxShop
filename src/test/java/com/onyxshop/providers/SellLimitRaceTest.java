package com.onyxshop.providers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.onyxshop.OnyxShop;
import com.onyxshop.database.Database;
import com.onyxshop.database.SQLBatch;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.MetaUtils;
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
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Regression harness for the two sell-limit races found by live debugging:
 *
 * 1. Two concurrent /sellall invocations on the same globally limited item both read the same
 *    cached limit, so both sell the full amount and the item ends up oversold.
 * 2. A sell transaction that loses the race for the limit lock still deposits the payout even
 *    though sellItems() silently clamped (or skipped) the decrement.
 */
class SellLimitRaceTest {
   private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
   private static OnyxShop plugin;
   private static LimitedSellProvider provider;
   private static ShopItemStub item;

   @BeforeAll
   static void setUp() throws Exception {
      // JavaPlugin refuses to be constructed outside a PluginClassLoader, OnyxShop is final and
      // the provider constructor needs the full Bukkit/config bootstrap. Only the fields the
      // limit logic reads are populated, so the race can be exercised in isolation.
      plugin = allocate(OnyxShop.class);
      setField(plugin, "sellLimits", true);
      setField(plugin, "displayCache", true);
      setField(plugin, "metaUtils", MetaUtilsProxy.create());

      Database database = (Database)Proxy.newProxyInstance(
         Database.class.getClassLoader(),
         new Class<?>[]{Database.class},
         (proxy, method, args) -> defaults(method)
      );

      provider = allocate(LimitedSellProvider.class);
      setField(provider, "plugin", plugin);
      setField(provider, "database", database);
      setField(provider, "cache", true);
      setField(provider, "sqlBatch", new SQLBatch(plugin, database, SQLBatch.Type.SELL_LIMIT));
      setField(provider, "LIMIT_LOCK", new Object());
      setField(provider, "itemModes", new HashMap<>());
      setField(provider, "CASHED_GLOBAL_LIMITS", new ConcurrentHashMap<>());
      setField(provider, "CASHED_PLAYER_LIMITS", new ConcurrentHashMap<>());
      setField(provider, "GLOBAL_RESTOCK_TIMER", new ConcurrentHashMap<>());
      setField(provider, "PLAYER_RESTOCK_TIMER", new ConcurrentHashMap<>());
      setField(provider, "restockSchedulers", new ConcurrentHashMap<>());
      item = allocate(ShopItemStub.class);
      item.setMode(2);
      provider.setLimit(item, PLAYER, 5);
   }

   @BeforeEach
   void resetFixture() {
      item.setMode(2);
      provider.setLimit(item, PLAYER, 5);
   }

   @AfterAll
   static void tearDown() {
      provider = null;
   }

   @Test
   void concurrentSellallCannotOversellGlobalLimit() throws Exception {
      provider.setLimit(item, PLAYER, 1);
      int threads = 4;
      CountDownLatch start = new CountDownLatch(1);
      CountDownLatch done = new CountDownLatch(threads);
      AtomicInteger sold = new AtomicInteger();
      for (int i = 0; i < threads; i++) {
         new Thread(() -> {
            try {
               start.await();
               if (provider.sellItemsSafe(item, PLAYER, 1, false) == 1) {
                  sold.incrementAndGet();
               }
            } catch (Exception exception) {
               // count as failure below
            } finally {
               done.countDown();
            }
         }).start();
      }
      start.countDown();
      assertTrue(done.await(10, TimeUnit.SECONDS), "sell threads did not finish");
      assertEquals(1, sold.get(), "oversold: more sells succeeded than the limit allowed");
      assertEquals(0, provider.getItemLimit(item, PLAYER, false), "limit must be exhausted after the race");
   }

   @Test
   void losingSellThreadMustNotBePaid() throws Exception {
      provider.setLimit(item, PLAYER, 1);
      CountDownLatch start = new CountDownLatch(1);
      CountDownLatch done = new CountDownLatch(2);
      AtomicReference<Integer> first = new AtomicReference<>();
      AtomicReference<Integer> second = new AtomicReference<>();
      Thread a = new Thread(() -> {
         try {
            start.await();
            first.set(provider.sellItemsSafe(item, PLAYER, 1, false));
         } catch (InterruptedException exception) {
         } finally {
            done.countDown();
         }
      });
      Thread b = new Thread(() -> {
         try {
            start.await();
            second.set(provider.sellItemsSafe(item, PLAYER, 1, false));
         } catch (InterruptedException exception) {
         } finally {
            done.countDown();
         }
      });
      a.start();
      b.start();
      start.countDown();
      assertTrue(done.await(10, TimeUnit.SECONDS));
      Integer loser = first.get() == 1 ? second.get() : first.get();
      assertTrue(loser != null && loser < 1, "the thread that lost the race reported a full sale (would be paid)");
   }

   @Test
   void sellItemsSafeReturnsActuallyChargedAmount() {
      provider.setLimit(item, PLAYER, 5);

      assertEquals(2, provider.sellItemsSafe(item, PLAYER, 2, false));
      assertEquals(3, provider.getItemLimit(item, PLAYER, false), "remaining limit must reflect only two sold units");
   }

   @Test
   void unlimitedSellReturnsRequestedAmount() {
      item.setMode(0);
      try {
         assertEquals(4, provider.sellItemsSafe(item, PLAYER, 4, false));
      } finally {
         item.setMode(2);
      }
   }

   private static class ShopItemStub extends ShopItem {
      private int mode = 2;

      ShopItemStub() {
         super(null, null, "audit.item");
      }

      void setMode(int value) {
         this.mode = value;
      }

      @Override
      public int getLimitedSellMode() {
         return this.mode;
      }

      @Override
      public String getItemPath() {
         return "audit.item";
      }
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

   private static <T> T allocate(Class<T> target) throws Exception {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
      theUnsafe.setAccessible(true);
      Object unsafe = theUnsafe.get(null);
      return target.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, target));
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

   private static final class MetaUtilsProxy {
      static MetaUtils create() {
         return (MetaUtils)Proxy.newProxyInstance(
            MetaUtils.class.getClassLoader(),
            new Class<?>[]{MetaUtils.class},
            (proxy, method, args) -> defaults(method)
         );
      }
   }
}
