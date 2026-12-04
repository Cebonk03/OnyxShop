package com.onyxshop.files.lang;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import com.onyxshop.files.Translatable;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.util.ChatUtil;
import org.bukkit.entity.Player;

/**
 * Legacy chat-color implementation of {@link Translatable}, used on platforms without Adventure
 * support. Values are stored as {@code §}-formatted strings.
 */
public class TranslatableRaw implements Translatable {
   private final String s;

   public TranslatableRaw(String message) {
      this.s = ChatUtil.formatColors(message);
   }

   @Override
   public Translatable replace(String key, String replacement) {
      return new TranslatableRaw(this.s.replace(key, replacement));
   }

   @Override
   public Translatable replace(String key, Translatable replacement) {
      return new TranslatableRaw(this.s.replace(key, (String)replacement.get()));
   }

   @Override
   public String getLegacy() {
      return this.s;
   }

   @Override
   public String getBedrockLegacy() {
      return this.s;
   }

   @Override
   public String toString() {
      return this.s;
   }

   @Override
   public Object get() {
      return this.s;
   }

   @Override
   public List<Translatable> getLines() {
      return Arrays.stream(this.s.split("\n")).map(TranslatableRaw::new).collect(Collectors.toList());
   }

   @Override
   public Translatable translate(Player player) {
      return new TranslatableRaw(PlaceholderAPIHook.translate(player, this.s));
   }

   @Override
   public Translatable get(Player player) {
      return PlaceholderAPIHook.hasPlaceholders(this.s) ? new TranslatableRaw(PlaceholderAPIHook.translate(player, this.s)) : this;
   }

   @Override
   public boolean isEmpty() {
      return this.s.isEmpty();
   }

   @Override
   public Translatable.Builder builder() {
      return new TranslatableRaw.StringBuilder(this.s);
   }

   /** Accumulates legacy-colored strings into a new translatable. */
   public class StringBuilder implements Translatable.Builder {
      private final java.lang.StringBuilder builder = new java.lang.StringBuilder();

      public StringBuilder(String content) {
         this.builder.append(content);
      }

      @Override
      public Translatable.Builder append(Translatable content) {
         this.builder.append(content.get());
         return this;
      }

      @Override
      public Translatable.Builder append(String content) {
         this.builder.append(content);
         return this;
      }

      @Override
      public Translatable.Builder color(char character) {
         this.builder.append("§").append(character);
         return this;
      }

      @Override
      public Translatable build() {
         return new TranslatableRaw(this.builder.toString());
      }
   }
}
