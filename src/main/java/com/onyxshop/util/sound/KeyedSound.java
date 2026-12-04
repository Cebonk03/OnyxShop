package com.onyxshop.util.sound;

import org.bukkit.entity.Player;

/**
 * {@link Sound} backed by a namespaced sound key ({@code namespace:path}),
 * allowing resource-pack and datapack sounds.
 */
public class KeyedSound implements Sound {
   private final String sound;

   public KeyedSound(String soundKey) {
      this.sound = soundKey;
   }

   @Override
   public void play(Player player, float volume, float pitch) {
      player.playSound(player.getLocation(), this.sound, volume, pitch);
   }
}
