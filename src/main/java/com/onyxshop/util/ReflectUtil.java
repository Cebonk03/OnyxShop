package com.onyxshop.util;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import com.onyxshop.OnyxShop;
import com.onyxshop.methodes.SendMessage;
import org.bukkit.Bukkit;

/**
 * Reflection facade used to reach version-specific code without compile-time
 * coupling. Handles three cases: methods on the active version handler
 * ({@code invokeModernVersionMethod}), methods on legacy per-version classes
 * ({@code invoke*Legacy*}), and loading the Paper feature implementation.
 *
 * <p>Every invoke method resolves the target by exact parameter types derived
 * from the argument runtime classes; callers passing subclass arguments must use
 * the explicit {@code Class<?>[]} overloads. Failures are logged as warnings and
 * surface as null where the method allows it.</p>
 */
public class ReflectUtil {
   private static final String CB_PACKAGE = Bukkit.getServer().getClass().getPackage().getName();

   public static Object getPaperFeature(String classNameSuffix) {
      try {
         Class featureClass = Class.forName("com.onyxshop." + classNameSuffix);
         return featureClass.newInstance();
      } catch (IllegalAccessException | InstantiationException | ClassNotFoundException exception) {
         SendMessage.errorMessage("Failed to initialize paper feature, this is a bug");
         exception.printStackTrace();
         return null;
      }
   }

   public static Object getPaperFeature(String classNameSuffix, Object... constructorArgs) {
      try {
         Class featureClass = Class.forName("com.onyxshop." + classNameSuffix);
         Class[] paramTypes = new Class[constructorArgs.length];

         for (int argIndex = 0; argIndex < constructorArgs.length; argIndex++) {
            paramTypes[argIndex] = constructorArgs[argIndex].getClass();
         }

         return featureClass.getDeclaredConstructor(paramTypes).newInstance(constructorArgs);
      } catch (InvocationTargetException | ClassNotFoundException | IllegalAccessException | InstantiationException | NoSuchMethodException exception) {
         exception.printStackTrace();
         return null;
      }
   }

   public static Object invokeModernVersionMethod(String methodName, Object... args) throws Exception {
      Class[] paramTypes = new Class[args.length];

      for (int argIndex = 0; argIndex < args.length; argIndex++) {
         paramTypes[argIndex] = args[argIndex].getClass();
      }

      return invokeModernVersionMethod(methodName, paramTypes, args);
   }

   public static Object invokeModernVersionMethod(String methodName, Class<?>[] paramTypes, Object... args) throws Exception {
      Class versionHandlerClass = OnyxShop.getInstance().versionHandler.getClass();
      Method method = versionHandlerClass.getDeclaredMethod(methodName, paramTypes);
      method.setAccessible(true);
      return method.invoke(OnyxShop.getInstance().versionHandler, args);
   }

   public static Object invokeLegacyVersionMethod(String methodName, String declaringClassName, Object... args) throws Exception {
      Class declaringClass = Class.forName(declaringClassName);
      Constructor constructor = declaringClass.getDeclaredConstructor();
      constructor.setAccessible(true);
      Object instance = constructor.newInstance();
      return invokeLegacyVersionMethod(methodName, instance, args);
   }

   public static Object invokeLegacyVersionMethod(String methodName, Object target, Object... args) throws Exception {
      Class[] paramTypes = new Class[args.length];

      for (int argIndex = 0; argIndex < args.length; argIndex++) {
         paramTypes[argIndex] = args[argIndex].getClass();
      }

      Method method = target.getClass().getDeclaredMethod(methodName, paramTypes);
      method.setAccessible(true);
      return method.invoke(target, args);
   }

   public static Object invokeLegacyMethod(String methodName, Object target, String declaringClassName, Object... args) throws Exception {
      Class[] paramTypes = new Class[args.length];

      for (int argIndex = 0; argIndex < args.length; argIndex++) {
         paramTypes[argIndex] = args[argIndex].getClass();
      }

      Method method = Class.forName(declaringClassName).getDeclaredMethod(methodName, paramTypes);
      method.setAccessible(true);
      return method.invoke(target, args);
   }

   public static Object invokeLegacyMethod(String methodName, Object target, Class<?>[] paramTypes, Object... args) throws Exception {
      Method method = target.getClass().getDeclaredMethod(methodName, paramTypes);
      method.setAccessible(true);
      return method.invoke(target, args);
   }

   /**
    * Invokes a static legacy method.
    *
    * @param useVersionPackage when true {@code className} is prefixed with the
    *     server's CraftBukkit package before loading
    */
   public static Object invokeStaticLegacyVersionMethod(String methodName, String className, boolean useVersionPackage, Object... args) throws Exception {
      return invokeStaticLegacyMethod(methodName, useVersionPackage ? CB_PACKAGE + className : className, args);
   }

   public static Object invokeStaticLegacyMethod(String methodName, String className, Object... args) throws Exception {
      Class declaringClass = Class.forName(className);
      Class[] paramTypes = new Class[args.length];

      for (int argIndex = 0; argIndex < args.length; argIndex++) {
         paramTypes[argIndex] = args[argIndex].getClass();
      }

      Method method = declaringClass.getDeclaredMethod(methodName, paramTypes);
      method.setAccessible(true);
      return method.invoke(null, args);
   }

   public static Object invokeStaticLegacyMethod(String methodName, String className, Class<?>[] paramTypes, Object... args) throws Exception {
      return invokeStaticLegacyMethod(methodName, Class.forName(className), paramTypes, args);
   }

   public static Object invokeStaticLegacyMethod(String methodName, Class<?> declaringClass, Class<?>[] paramTypes, Object... args) throws Exception {
      Method method = declaringClass.getDeclaredMethod(methodName, paramTypes);
      method.setAccessible(true);
      return method.invoke(null, args);
   }

   /** Writes a private field on the CraftMetaItem of {@code target}. */
   public static void setMetaValue(String fieldName, Object target, Object fieldValue) throws Exception {
      Field field = Class.forName(CB_PACKAGE + ".inventory.CraftMetaItem").getDeclaredField(fieldName);
      field.setAccessible(true);
      field.set(target, fieldValue);
   }

   /** True when CraftMetaItem stores display names as native components. */
   public static boolean supportsPaperNativeComponents() {
      try {
         Field field = Class.forName(CB_PACKAGE + ".inventory.CraftMetaItem").getDeclaredField("displayName");
         field.setAccessible(true);
         return field.getType() == Class.forName("net.minecraft.network.chat.Component");
      } catch (ClassNotFoundException | NoSuchFieldException exception) {
         return false;
      }
   }

   public static boolean supportsMiniMessageBukkit() {
      try {
         Class.forName("net.kyori.adventure.platform.bukkit.BukkitAudiences");
         return true;
      } catch (ClassNotFoundException exception) {
         return false;
      }
   }

   public static boolean isClassPresent(String className) {
      try {
         Class.forName(className);
         return true;
      } catch (ClassNotFoundException exception) {
         return false;
      }
   }
}
