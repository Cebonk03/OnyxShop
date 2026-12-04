package com.onyxshop.files;

import java.util.List;
import org.bukkit.entity.Player;

/**
 * Minimal chat component abstraction over legacy strings and Adventure components. Implementations
 * are immutable: {@code replace}/{@code append} return new instances, so instances can be shared
 * safely between the server thread and async tasks.
 */
public interface Translatable {
   char BLACK = '0';
   char DARK_BLUE = '1';
   char DARK_GREEN = '2';
   char DARK_AQUA = '3';
   char DARK_RED = '4';
   char DARK_PURPLE = '5';
   char GOLD = '6';
   char GRAY = '7';
   char DARK_GRAY = '8';
   char BLUE = '9';
   char GREEN = 'a';
   char AQUA = 'b';
   char RED = 'c';
   char LIGHT_PURPLE = 'd';
   char YELLOW = 'e';
   char WHITE = 'f';

   /** Returns a copy with every occurrence of {@code key} replaced by literal text. */
   Translatable replace(String key, String replacement);

   /** Returns a copy with every occurrence of {@code key} replaced by another translatable. */
   Translatable replace(String key, Translatable replacement);

   /** Renders to a legacy chat-color string for the console and older clients. */
   String getLegacy();

   /** Renders to the color subset supported by Bedrock forms. */
   String getBedrockLegacy();

   @Override
   String toString();

   /** Platform-specific backing object: a legacy string or an Adventure component. */
   Object get();

   /** Splits the message into display lines. */
   List<Translatable> getLines();

   /** Resolves placeholders for a specific player. */
   Translatable translate(Player player);

   /** Returns the per-player view, or this instance when no placeholders need resolving. */
   Translatable get(Player player);

   boolean isEmpty();

   Translatable.Builder builder();

   /** Fluent builder that concatenates parts and colors into one translatable. */
   public interface Builder {
      Translatable.Builder append(Translatable content);

      Translatable.Builder append(String content);

      Translatable.Builder color(char character);

      Translatable build();
   }
}
