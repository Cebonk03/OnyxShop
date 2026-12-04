package com.onyxshop.util;

/**
 * Minimal immutable two-value holder used where a JDK record is unavailable
 * (Java 8 source level).
 *
 * @param <K> key type
 * @param <V> value type
 */
public class SimplePair<K, V> {
   public final K key;
   public final V value;

   public SimplePair(K key, V value) {
      this.key = (K)key;
      this.value = (V)value;
   }
}
