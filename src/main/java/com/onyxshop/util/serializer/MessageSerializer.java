package com.onyxshop.util.serializer;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.onyxshop.util.serializer.components.ListComponent;
import com.onyxshop.util.serializer.components.StringComponent;
import com.onyxshop.util.serializer.components.components.FormatComponent;
import com.onyxshop.util.serializer.components.components.TextComponent;
import org.bukkit.ChatColor;

/**
 * Converts legacy Bukkit strings (including {@code §}-prefixed color codes and
 * {@code §x} hex sequences) into a JSON component tree compatible with the
 * Minecraft text-component format.
 *
 * <p>The serializer is stateless; one instance may be reused across threads as
 * long as the input strings are not mutated concurrently. Output is plain JSON
 * produced through {@code org.json.simple}.</p>
 */
public class MessageSerializer {
   private static final Pattern formatPattern = Pattern.compile("§[0-9A-FK-ORa-fk-or]|§x(§[0-9A-Fa-f]){6}");

   public MessageSerializer() {
   }

   /** Serializes a single legacy color-code string into a JSON component tree. */
   public String serializeToJson(String message) {
      return this.toComponent(message).serialize().toJSONString();
   }

   /** Serializes each line independently and nests the results in an extra list. */
   public String serializeToJson(List<String> messages) {
      ListComponent listComponent = new ListComponent();

      for (String message : messages) {
         listComponent.addComponent(this.toComponent(message));
      }

      return listComponent.serialize().toJSONString();
   }

   /** Splits a legacy string into formatted and plain segments. */
   public StringComponent toComponent(String message) {
      StringComponent stringComponent = new StringComponent();
      if (message.contains("§")) {
         if (!message.startsWith("§")) {
            String plainPrefix = message.substring(0, message.indexOf("§"));
            stringComponent.addComponent(new TextComponent(plainPrefix));
            message = message.substring(message.indexOf("§"));
            return this.formatString(stringComponent, message);
         } else {
            return this.formatString(message);
         }
      } else {
         stringComponent.addComponent(new TextComponent(message));
         return stringComponent;
      }
   }

   private StringComponent formatString(String message) {
      return this.formatString(new StringComponent(), message);
   }

   private StringComponent formatString(StringComponent stringComponent, String message) {
      FormatComponent formatComponent = new FormatComponent(0);
      MessageSerializer.Line line = new MessageSerializer.Line();
      boolean hasStyleCode = false;
      int codeCount = 0;
      int lastEnd = 0;

      for (Matcher matcher = formatPattern.matcher(message); matcher.find(); lastEnd = matcher.end()) {
         String code = matcher.group();
         codeCount++;
         line.append(message.substring(lastEnd, matcher.start()));
         if (code.charAt(1) == 'x') {
            if (formatComponent.isReset() || hasStyleCode) {
               formatComponent.setText(line.get());
               stringComponent.addComponent(formatComponent);
               formatComponent = new FormatComponent(codeCount);
            }

            formatComponent.useItalic();
            formatComponent.setHex(code.substring(2).replace("§", ""));
            hasStyleCode = true;
         } else {
            ChatColor chatColor = ChatColor.getByChar(code.charAt(1));
            if (chatColor.isColor()) {
               if (formatComponent.isReset() || hasStyleCode) {
                  formatComponent.setText(line.get());
                  stringComponent.addComponent(formatComponent);
                  formatComponent = new FormatComponent(codeCount);
               }

               formatComponent.useItalic();
               formatComponent.setColor(chatColor.name().toLowerCase(Locale.ENGLISH));
               hasStyleCode = true;
            } else if (chatColor.isFormat()) {
               if (formatComponent.isReset()) {
                  formatComponent.setText(line.get());
                  stringComponent.addComponent(formatComponent);
                  formatComponent = new FormatComponent(codeCount);
               }

               hasStyleCode = true;
               switch (chatColor) {
                  case BOLD:
                     formatComponent.setBold();
                     break;
                  case MAGIC:
                     formatComponent.setObfuscated();
                     break;
                  case ITALIC:
                     formatComponent.setItalic();
                     break;
                  case UNDERLINE:
                     formatComponent.setUnderlined();
                     break;
                  case STRIKETHROUGH:
                     formatComponent.setStrikethrough();
               }
            } else if (chatColor == ChatColor.RESET) {
               formatComponent.setText(line.get());
               stringComponent.addComponent(formatComponent);
               formatComponent = new FormatComponent(codeCount);
               formatComponent.setReset();
               hasStyleCode = true;
            }
         }
      }

      line.append(message.substring(lastEnd));
      formatComponent.setText(line.get());
      stringComponent.addComponent(formatComponent);
      return stringComponent;
   }

   /** Mutable accumulator for the plain text between two color codes. */
   private static final class Line {
      private StringBuilder text = new StringBuilder();

      public Line() {
      }

      public void append(String text) {
         this.text.append(text);
      }

      public String get() {
         String content = this.text.toString();
         this.text = new StringBuilder();
         return content;
      }
   }
}
