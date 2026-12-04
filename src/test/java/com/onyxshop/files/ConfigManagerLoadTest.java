package com.onyxshop.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import com.onyxshop.files.config.Config;
import com.onyxshop.util.exceptions.ConfigLoadException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Guards the config-directory scan: an unreadable directory must surface as a ConfigLoadException
 * instead of an NPE escaping init(), and every sibling subdirectory must contribute its YAML files.
 */
class ConfigManagerLoadTest {
   @TempDir
   Path tempDir;

   @Test
   void schedulerTimezoneDefaultsToUtcWithoutConfig() {
      assertEquals("UTC", ConfigManager.getSchedulerTimeZone().getID(), "a missing config must default to UTC, not the GMT fallback");
   }

   @Test
   void unreadableSectionsDirectoryIsReported() throws Exception {
      ConfigManager manager = allocate(ConfigManager.class);
      String path = "/audit/sections";
      setField(manager, "sectionsFolder", unlistableFolder(path));

      ConfigLoadException exception = assertThrows(ConfigLoadException.class, () -> invoke(method("loadSections"), manager));
      assertTrue(exception.getMessage().contains(path), exception.getMessage());
   }

   @Test
   void unreadableShopsDirectoryIsReported() throws Exception {
      ConfigManager manager = allocate(ConfigManager.class);
      String path = "/audit/shops";
      setField(manager, "shopsFolder", unlistableFolder(path));

      ConfigLoadException exception = assertThrows(ConfigLoadException.class, () -> invoke(method("loadShops"), manager));
      assertTrue(exception.getMessage().contains(path), exception.getMessage());
   }

   @Test
   void unreadableSubdirectoryIsReported() throws Exception {
      ConfigManager manager = allocate(ConfigManager.class);
      String path = "/audit/sections/nested";

      ConfigLoadException exception = assertThrows(
         ConfigLoadException.class, () -> invoke(method("loadFromDir", File.class, boolean.class, int.class), manager, unlistableFolder(path), false, 1)
      );
      assertTrue(exception.getMessage().contains(path), exception.getMessage());
   }

   @Test
   void siblingSubdirectoriesAreAllLoaded() throws Exception {
      Files.write(Files.createDirectories(this.tempDir.resolve("first")).resolve("a.yml"), "value: 1\n".getBytes(StandardCharsets.UTF_8));
      Files.write(Files.createDirectories(this.tempDir.resolve("second")).resolve("b.yml"), "value: 2\n".getBytes(StandardCharsets.UTF_8));

      ConfigManager manager = allocate(ConfigManager.class);
      Map<String, Config> loaded = (Map<String, Config>)invoke(
         method("loadFromDir", File.class, boolean.class, int.class), manager, this.tempDir.toFile(), false, 1
      );

      assertEquals(2, loaded.size(), loaded.keySet().toString());
      assertTrue(loaded.containsKey("a"), loaded.keySet().toString());
      assertTrue(loaded.containsKey("b"), loaded.keySet().toString());
   }

   private static Method method(String name, Class<?>... types) throws Exception {
      Method method = ConfigManager.class.getDeclaredMethod(name, types);
      method.setAccessible(true);
      return method;
   }

   private static Object invoke(Method method, Object target, Object... arguments) throws Exception {
      try {
         return method.invoke(target, arguments);
      } catch (InvocationTargetException exception) {
         if (exception.getCause() instanceof Exception) {
            throw (Exception)exception.getCause();
         }

         throw (Error)exception.getCause();
      }
   }

   private static File unlistableFolder(String path) {
      return new File(path) {
         @Override
         public boolean exists() {
            return true;
         }

         @Override
         public boolean isDirectory() {
            return true;
         }

         @Override
         public File[] listFiles() {
            return null;
         }
      };
   }

   private static void setField(Object target, String name, Object value) throws Exception {
      Field field = ConfigManager.class.getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
   }

   private static <T> T allocate(Class<T> target) throws Exception {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
      theUnsafe.setAccessible(true);
      Object unsafe = theUnsafe.get(null);
      return target.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, target));
   }
}
