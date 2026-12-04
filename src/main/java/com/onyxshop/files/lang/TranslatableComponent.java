package com.onyxshop.files.lang;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import com.onyxshop.files.Translatable;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.util.AdventureUtil;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.meta.PaperMeta;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Adventure-backed {@link Translatable} used on Paper. Stores a MiniMessage string; legacy
 * {@code &}/{@code §} input is converted up front unless the caller marks it preformatted.
 */
public class TranslatableComponent implements Translatable {
   private final String miniMessage;

   public TranslatableComponent(String message) {
      this.miniMessage = ChatUtil.getAdventureUtils().formatLegacyToMini(message);
   }

   /** @param preformatted {@code true} when {@code miniMessage} is already in MiniMessage form */
   public TranslatableComponent(String miniMessage, boolean preformatted) {
      this.miniMessage = miniMessage;
   }

   public TranslatableComponent(Component component) {
      this.miniMessage = AdventureUtil.serialize(component);
   }

   @Override
   public Translatable replace(String key, String replacement) {
      return this.miniMessage.indexOf(key) == -1
         ? this
         : new TranslatableComponent(this.miniMessage.replace(key, ChatUtil.getAdventureUtils().formatLegacyToMini(replacement)), false);
   }

   @Override
   public Translatable replace(String key, Translatable replacement) {
      return this.miniMessage.indexOf(key) == -1
         ? this
         : new TranslatableComponent(this.miniMessage.replace(key, ChatUtil.getAdventureUtils().formatLegacyToMini(replacement.toString())), false);
   }

   @Override
   public String getLegacy() {
      return AdventureUtil.toLegacy((Component)this.get());
   }

   @Override
   public String getBedrockLegacy() {
      return AdventureUtil.toBedrockLegacy((Component)this.get());
   }

   @Override
   public String toString() {
      return this.miniMessage;
   }

   @Override
   public Object get() {
      return ChatUtil.getAdventureUtils().formatMini(this.miniMessage);
   }

   @Override
   public Translatable translate(Player player) {
      return new TranslatableComponent(PlaceholderAPIHook.translate(player, this.miniMessage));
   }

   @Override
   public Translatable get(Player player) {
      return new TranslatableComponent(PlaceholderAPIHook.translate(player, this.miniMessage));
   }

   @Override
   public List<Translatable> getLines() {
      return Arrays.asList(this.toString().replaceAll("</\\w+>", "").replace("\\\\n", "\n").split("\n"))
         .stream()
         .map(element -> new TranslatableComponent(element, true))
         .collect(Collectors.toList());
   }

   @Override
   public boolean isEmpty() {
      return this.miniMessage.isEmpty();
   }

   @Override
   public Translatable.Builder builder() {
      return new TranslatableComponent.ComponentBuilder(this);
   }

   /** Accumulates MiniMessage parts into a new translatable component. */
   public static class ComponentBuilder implements Translatable.Builder {
      private StringBuilder component;

      public ComponentBuilder(TranslatableComponent translatableComponent) {
         this.component = new StringBuilder(translatableComponent.toString());
      }

      @Override
      public Translatable.Builder append(Translatable content) {
         this.component.append(content.toString());
         return this;
      }

      @Override
      public Translatable.Builder append(String content) {
         this.component.append(ChatUtil.getAdventureUtils().formatLegacyToMini(content));
         return this;
      }

      @Override
      public Translatable.Builder color(char character) {
         this.component.append("<").append(PaperMeta.COLOR_MAP.get(character).toString()).append(">");
         return this;
      }

      @Override
      public Translatable build() {
         return new TranslatableComponent(this.component.toString(), true);
      }
   }
}
