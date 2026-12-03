package com.onyxshop.providers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.onyxshop.database.Database;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * On SQLite the provider caches are authoritative and their database writes are queued on the
 * async batch writer. Refreshing the display cache from the database therefore reads rows that
 * may still lag behind the live cache; the regressions here used to resurrect sold stock, restore
 * spent sell limits, and roll back dynamic prices until the next save.
 */
class DisplayCacheRefreshTest {
   private static final String ITEM = "audit.item";

   @Test
   void sqliteStockDisplayRefreshDoesNotResurrectQueuedDecrements() throws Exception {
      LimitedStockProvider provider = allocate(LimitedStockProvider.class);
      AtomicInteger reads = new AtomicInteger();
      setField(provider, "cache", true);
      setField(provider, "itemStocks", new ConcurrentHashMap<>(Collections.singletonMap(ITEM, 1)));
      ConcurrentHashMap<String, Integer> cached = new ConcurrentHashMap<>(Collections.singletonMap(ITEM, 0));
      setField(provider, "CASHED_GLOBAL_STOCK", cached);
      setField(provider, "database", database(reads, "getAllItemStocks", Collections.singletonMap(ITEM, 10)));

      provider.reloadDisplayCache();

      assertEquals(0, cached.get(ITEM), "stale database stock replaced the authoritative cache");
      assertEquals(0, reads.get(), "SQLite display refresh must not read the database");
   }

   @Test
   void sqliteSellLimitDisplayRefreshDoesNotRestoreSpentLimits() throws Exception {
      LimitedSellProvider provider = allocate(LimitedSellProvider.class);
      AtomicInteger reads = new AtomicInteger();
      setField(provider, "cache", true);
      setField(provider, "itemModes", new HashMap<>(Collections.singletonMap(ITEM, 1)));
      ConcurrentHashMap<String, Integer> cached = new ConcurrentHashMap<>(Collections.singletonMap(ITEM, 0));
      setField(provider, "CASHED_GLOBAL_LIMITS", cached);
      setField(provider, "database", database(reads, "getAllSellLimits", Collections.singletonMap(ITEM, 10)));

      provider.reloadDisplayCache();

      assertEquals(0, cached.get(ITEM), "stale database limit replaced the authoritative cache");
      assertEquals(0, reads.get(), "SQLite display refresh must not read the database");
   }

   @Test
   void sqliteDynamicPricingDisplayRefreshDoesNotRollBackPrices() throws Exception {
      DynamicPricingProvider provider = allocate(DynamicPricingProvider.class);
      AtomicInteger reads = new AtomicInteger();
      setField(provider, "cache", true);
      ConcurrentHashMap<String, Integer> cached = new ConcurrentHashMap<>(Collections.singletonMap(ITEM, 5));
      setField(provider, "CASHED_STOCK", cached);
      setField(provider, "database", database(reads, "loadDynamicPricingStock", Collections.singletonMap(ITEM, 99)));

      provider.reloadDisplayCache();

      Map<String, Integer> after = (Map<String, Integer>)getField(provider, "CASHED_STOCK");
      assertEquals(5, after.get(ITEM), "stale database price replaced the authoritative cache");
      assertEquals(0, reads.get(), "SQLite display refresh must not read the database");
   }

   private static Database database(AtomicInteger reads, String staleMethod, Map<String, Integer> staleRows) {
      return (Database)Proxy.newProxyInstance(
         Database.class.getClassLoader(),
         new Class<?>[]{Database.class},
         (proxy, method, args) -> {
            reads.incrementAndGet();
            if (method.getName().equals(staleMethod)) {
               return staleRows;
            }

            return defaults(method);
         }
      );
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

   private static Object getField(Object target, String name) throws Exception {
      Class<?> type = target.getClass();
      while (type != null) {
         try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
         } catch (NoSuchFieldException exception) {
            type = type.getSuperclass();
         }
      }

      throw new NoSuchFieldException(name);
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
}
