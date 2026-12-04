package com.onyxshop.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.onyxshop.database.types.SQLite;
import com.onyxshop.objects.TransactionEntry;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The advanced transaction log lives in the main database. The payload is a JSON column because a
 * single row can contain several items plus their prices; a single {@code item} column would drop
 * part of the transaction.
 */
class TransactionLogTest {
   private static final String DATA = "{\"items\":\"[{\\\"itemPath\\\":\\\"Chef's Hat\\\",\\\"amount\\\":2},{\\\"itemPath\\\":\\\"Stone\\\",\\\"amount\\\":3}]\",\"prices\":\"{}\"}";

   @Test
   void saveAndLoadBindTheJsonPayloadAsOneRow() throws Exception {
      SQLite provider = allocate(SQLite.class);
      RecordingConnection recording = new RecordingConnection();
      setField(provider, "conn", recording.proxy());

      provider.saveTransaction(new TransactionEntry(1L, "uuid'quote", DATA, 5, "SELL", "SELL_ALL", "sellall"));

      assertTrue(recording.sql.contains("transaction_log"));
      assertTrue(recording.sql.contains("(date,uuid,data,amount,action,type,method)"), "the transaction payload must be a data column");
      assertEquals(7, recording.values.size());
      assertEquals(DATA, recording.values.get(2), "the multi-item JSON payload must be bound unchanged");
      assertEquals("uuid'quote", recording.values.get(1));

      List<TransactionEntry> loaded = provider.loadTransactions(0L, Long.MAX_VALUE);
      assertEquals(1, loaded.size());
      assertEquals(DATA, loaded.get(0).dataJson, "the multi-item payload must round-trip from the data column");
      assertEquals("uuid'quote", loaded.get(0).playerUUID);
   }

   @Test
   void pruneDeletesRowsOlderThanTheCutoff() throws Exception {
      SQLite provider = allocate(SQLite.class);
      RecordingConnection recording = new RecordingConnection();
      setField(provider, "conn", recording.proxy());

      assertEquals(1, provider.removeExpiredTransactions(123L));
      assertTrue(recording.sql.startsWith("DELETE FROM transaction_log WHERE date < ?;"));
      assertEquals(123L, recording.values.get(0));
   }

   private static final class RecordingConnection {
      private String sql;
      private final List<Object> values = new ArrayList<>();

      Connection proxy() {
         return (Connection)Proxy.newProxyInstance(
            Connection.class.getClassLoader(),
            new Class<?>[]{Connection.class},
            (connection, method, args) -> {
               if (method.getName().equals("prepareStatement")) {
                  this.sql = (String)args[0];
                  this.values.clear();
                  return this.statement();
               }

               if (method.getName().equals("close")) {
                  return null;
               }

               return defaults(method);
            }
         );
      }

      private PreparedStatement statement() {
         return (PreparedStatement)Proxy.newProxyInstance(
            PreparedStatement.class.getClassLoader(),
            new Class<?>[]{PreparedStatement.class},
            (statement, method, args) -> {
               switch (method.getName()) {
                  case "setLong":
                  case "setString":
                  case "setInt":
                  case "setObject":
                     this.values.add(args[1]);
                     return null;
                  case "executeUpdate":
                     return 1;
                  case "executeQuery":
                     return this.resultSet();
                  case "close":
                     return null;
                  default:
                     return defaults(method);
               }
            }
         );
      }

      private ResultSet resultSet() {
         int[] row = {0};

         return (ResultSet)Proxy.newProxyInstance(
            ResultSet.class.getClassLoader(),
            new Class<?>[]{ResultSet.class},
            (resultSet, method, args) -> {
               switch (method.getName()) {
                  case "next":
                     return row[0]++ == 0;
                  case "getLong":
                     return 1L;
                  case "getInt":
                     return 5;
                  case "getString":
                     switch ((Integer)args[0]) {
                        case 2:
                           return "uuid'quote";
                        case 3:
                           return DATA;
                        case 5:
                           return "SELL";
                        case 6:
                           return "SELL_ALL";
                        case 7:
                           return "sellall";
                        default:
                           return "";
                     }
                  case "close":
                     return null;
                  default:
                     return defaults(method);
               }
            }
         );
      }
   }

   private static Object defaults(java.lang.reflect.Method method) {
      Class<?> type = method.getReturnType();
      if (type == boolean.class) return false;
      if (type == int.class) return 0;
      if (type == long.class) return 0L;
      if (type == double.class) return 0.0D;
      if (type == float.class) return 0.0F;
      if (type == short.class) return (short)0;
      if (type == byte.class) return (byte)0;
      if (type == char.class) return (char)0;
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
}
