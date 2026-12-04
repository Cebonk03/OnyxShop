package com.onyxshop.util.sound;

import org.bukkit.entity.Player;

/**
 * A playable sound abstraction: either a typed Bukkit {@code Sound} or a
 * namespaced sound key. Playback happens in the player's world location.
 */
public interface Sound {
   /**
    * Plays the sound to {@code player}.
    *
    * @param volume playback volume
    * @param pitch playback pitch
    */
   void play(Player player, float volume, float pitch);
}
