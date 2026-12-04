package com.onyxshop.util;

import net.kyori.adventure.text.Component;

/**
 * Contract for the text-conversion layer used by the plugin. Concrete
 * implementations are selected at runtime: {@code AdventureUtil} when the
 * Adventure API is present, with plain legacy handling as the fallback.
 *
 * <p>Implementations are expected to be stateless and safe to call from any
 * thread, except where the underlying server API says otherwise.</p>
 */
public abstract class AdventureUtils {
   public AdventureUtils() {
   }

   /** Converts a MiniMessage/legacy hybrid string to a {@code §}-coded string. */
   public abstract String formatMiniToLegacy(String message);

   /** Converts a {@code §}-coded string to MiniMessage syntax. */
   public abstract String formatLegacyToMini(String message);

   /** Parses MiniMessage (with legacy input tolerated) into a component. */
   public abstract Component formatMini(String message);

   /** Parses a string that may mix legacy codes and MiniMessage. */
   public abstract Component formatLegacyAndMini(String message);

   /** Serializes a legacy/MiniMessage string to Adventure JSON. */
   public abstract String formatJsonString(String message);

   /** Serializes a {@code §}-coded string to Adventure JSON. */
   public abstract String getAsJson(String message);

   /** Serializes a legacy/MiniMessage string to the Gson component form. */
   public abstract String getGsonComponent(String message);

   /** Removes legacy color/format tags from a string. */
   public abstract String stripColor(String message);

   /** Returns the formatting active at the end of an Adventure/legacy string. */
   public abstract String getLastColors(String message);
}
