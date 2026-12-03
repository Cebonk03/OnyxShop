package com.onyxshop.providers;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.onyxshop.objects.PlayerPriceModifier;
import com.onyxshop.objects.PriceModifierType;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Removing a modifier that was never set is a normal no-op for the public API and the editor
 * command. It used to dereference a missing per-player modifier map and throw a
 * NullPointerException.
 */
class ModifierRemovalTest {
   private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000003");

   @Test
   void removingMissingSectionModifierIsANoOp() {
      PlayerPriceModifier modifier = new PlayerPriceModifier();
      modifier.removeSectionModifier("audit.section", PriceModifierType.BUY);
      assertTrue(modifier.getSectionModifiers().isEmpty());
   }

   @Test
   void removingMissingItemModifierIsANoOp() {
      PlayerPriceModifier modifier = new PlayerPriceModifier();
      modifier.removeItemModifier("audit.section.item", PriceModifierType.SELL);
      assertTrue(modifier.getItemModifiers().isEmpty());
   }

   @Test
   void managerRemovalWithoutCachedModifiersReturnsFalse() throws Exception {
      ModifierManager manager = allocate(ModifierManager.class);
      setField(manager, "COMMAND_MODIFIERS", new HashMap<>());

      assertFalse(manager.removeCommandSectionModifier(PLAYER, "audit.section", PriceModifierType.BOTH));
      assertFalse(manager.removeCommandItemModifier(PLAYER, "audit.section.item", PriceModifierType.BOTH));
   }

   @Test
   void settingSectionModifierForMissingSectionStillRecordsModifier() throws Exception {
      com.onyxshop.OnyxShop plugin = allocate(com.onyxshop.OnyxShop.class);
      setField(plugin, "sections", new HashMap<>());
      ModifierManager manager = allocate(ModifierManager.class);
      setField(manager, "plugin", plugin);
      setField(manager, "COMMAND_MODIFIERS", new HashMap<>());

      manager.setCommandSectionModifier(PLAYER, "audit.section", PriceModifierType.BOTH, 5.0);

      assertTrue(manager.getCommandModifiersForPlayer(PLAYER).getSectionModifiers().containsKey("audit.section"));
   }

   @Test
   void settingItemModifierForMissingItemStillRecordsModifier() throws Exception {
      com.onyxshop.OnyxShop plugin = allocate(com.onyxshop.OnyxShop.class);
      setField(plugin, "sections", new HashMap<>());
      ModifierManager manager = allocate(ModifierManager.class);
      setField(manager, "plugin", plugin);
      setField(manager, "COMMAND_MODIFIERS", new HashMap<>());

      manager.setCommandItemModifier(PLAYER, "audit.section.item", PriceModifierType.SELL, 5.0);

      assertTrue(manager.getCommandModifiersForPlayer(PLAYER).getItemModifiers().containsKey("audit.section.item"));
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

   private static <T> T allocate(Class<T> target) throws Exception {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
      theUnsafe.setAccessible(true);
      Object unsafe = theUnsafe.get(null);
      return target.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, target));
   }
}
