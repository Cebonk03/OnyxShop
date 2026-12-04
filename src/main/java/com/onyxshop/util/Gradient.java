package com.onyxshop.util;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.onyxshop.methodes.SendMessage;
import net.md_5.bungee.api.ChatColor;

/**
 * Parses a {@code <gradient:#start>...</gradient:#end>} segment and expands it
 * into per-character hex colors interpolated between the two endpoints.
 *
 * <p>Invalid endpoints fall back to the default gold gradient. Instances are
 * built from one message and are not reused; all state is per-instance.</p>
 */
public class Gradient {
   private final String format;
   private final String original;
   private final String start;
   private final String end;
   private final List<ChatColor> colors = new ArrayList<>();
   private final Pattern rbgPattern = Pattern.compile("#[a-fA-F0-9]{6}");

   public Gradient(String startColor, String endColor, String input) {
      int startIndex = input.indexOf(startColor);
      int endIndex = input.indexOf(endColor) + endColor.length();
      this.start = input.substring(0, startIndex);
      this.end = input.substring(endIndex);
      this.format = this.getFormat(this.start);
      this.original = input.substring(startIndex, endIndex).replace(startColor, "").replace(endColor, "");
      Color startRgb = this.getColor(startColor);
      if (startRgb == null) {
         startRgb = Color.decode("#D4AF37");
      }

      Color endRgb = this.getColor(endColor);
      if (endRgb == null) {
         endRgb = Color.decode("#FADA6F");
      }

      for (int charIndex = 0; charIndex < this.original.length(); charIndex++) {
         float progress = (float)charIndex / this.original.length();
         int red = (int)(endRgb.getRed() * progress + startRgb.getRed() * (1.0F - progress));
         int green = (int)(endRgb.getGreen() * progress + startRgb.getGreen() * (1.0F - progress));
         int blue = (int)(endRgb.getBlue() * progress + startRgb.getBlue() * (1.0F - progress));
         this.colors.add(ChatColor.of(new Color(red, green, blue)));
      }
   }

   private Color getColor(String colorCode) {
      Matcher matcher = this.rbgPattern.matcher(colorCode);
      if (matcher.find()) {
         try {
            return Color.decode(colorCode.substring(matcher.start(), matcher.end()));
         } catch (NumberFormatException exception) {
            SendMessage.warnMessage("Invalid rgb format for '" + colorCode + "', using default gradient colors...");
         }
      } else {
         SendMessage.warnMessage("Invalid rgb format for '" + colorCode + "', using default gradient colors...");
      }

      return null;
   }

   public ChatColor getColor(int colorIndex) {
      return this.colors.get(colorIndex);
   }

   /** Returns the gradient text with one color code per original character. */
   public String get() {
      int colorIndex = 0;
      StringBuilder builder = new StringBuilder();
      builder.append(this.start);

      for (char character : this.original.toCharArray()) {
         builder.append(this.getColor(colorIndex)).append(this.format).append(character);
         colorIndex++;
      }

      builder.append(this.end);
      return builder.toString();
   }

   private String getFormat(String input) {
      String formatCodes = "";
      int length = input.length();

      for (int charIndex = length - 1; charIndex > -1; charIndex--) {
         char character = input.charAt(charIndex);
         if ((character == 167 || character == '&') && charIndex < length - 1) {
            char codeChar = input.charAt(charIndex + 1);
            org.bukkit.ChatColor chatColor = org.bukkit.ChatColor.getByChar(codeChar);
            if (chatColor != null && chatColor.isFormat()) {
               formatCodes = chatColor.toString() + formatCodes;
               if (chatColor.isColor() || chatColor.equals(org.bukkit.ChatColor.RESET)) {
                  break;
               }
            }
         }
      }

      return formatCodes;
   }
}
