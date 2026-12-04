package com.onyxshop.util.serializer;

/**
 * Identifies which text-serialization backend the server supports. {@link #BUKKIT}
 * and {@link #BUKKIT_V2} use legacy {@code ChatColor} codes, {@link #ADVENTURE}
 * uses MiniMessage-style components, and the {@code CUSTOM_*} values stand for
 * the plugin's own fallback tree serializer.
 */
public enum SerializerType {
   BUKKIT,
   BUKKIT_V2,
   ADVENTURE,
   CUSTOM_V1,
   CUSTOM_V2;

   final SerializerType type = this;

   private SerializerType() {
   }

   /** True for the legacy Bukkit backends, which share {@code ChatColor} semantics. */
   public boolean isBukkit() {
      return this == BUKKIT || this == BUKKIT_V2;
   }
}
