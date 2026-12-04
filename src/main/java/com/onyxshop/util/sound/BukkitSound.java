package com.onyxshop.util.sound;

import com.onyxshop.util.ReflectUtil;
import org.bukkit.entity.Player;

/**
 * {@link Sound} backed by the server's {@code org.bukkit.Sound} enum. Lookup is
 * reflective so the class survives versions where the enum layout differs.
 */
public class BukkitSound implements Sound {
   private final org.bukkit.Sound sound;

   public BukkitSound(org.bukkit.Sound sound) {
      this.sound = sound;
   }

   public static BukkitSound valueOf(String soundName) {
      try {
         return new BukkitSound((org.bukkit.Sound)ReflectUtil.invokeStaticLegacyVersionMethod("valueOf", "org.bukkit.Sound", false, soundName));
      } catch (Exception exception) {
         return null;
      }
   }

   @Override
   public void play(Player player, float volume, float pitch) {
      player.playSound(player.getLocation(), this.sound, volume, pitch);
   }
}
