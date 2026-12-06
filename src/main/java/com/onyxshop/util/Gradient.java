package com.onyxshop.util;

import java.awt.Color;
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
   private static final char[] hexDigits = "0123456789abcdef".toCharArray();
   private final int[] colorPalette;

   public Gradient(String startColor, String endColor, String input) {
      int startIndex = input.indexOf(startColor);
      int endIndex = input.indexOf(endColor) + endColor.length();
      this.start = input.substring(0, startIndex);
      this.end = input.substring(endIndex);
      this.format = this.getFormat(this.start);
      this.original = input.substring(startIndex, endIndex).replace(startColor, "").replace(endColor, "");
      this.colorPalette = new int[this.original.length()];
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
         this.colorPalette[charIndex] = red << 16 | green << 8 | blue;
      }
   }

   /** Lowercase {@code #rrggbb} text, matching the form {@link ChatColor#of(Color)} accepts. */
   private static String hexColor(int red, int green, int blue) {
      char[] hex = new char[7];
      hex[0] = '#';
      hex[1] = hexDigits[(red >> 4) & 0xF];
      hex[2] = hexDigits[red & 0xF];
      hex[3] = hexDigits[(green >> 4) & 0xF];
      hex[4] = hexDigits[green & 0xF];
      hex[5] = hexDigits[(blue >> 4) & 0xF];
      hex[6] = hexDigits[blue & 0xF];
      return new String(hex);
   }

   /**
    * Appends the legacy RGB escape sequence ({@code §x§r§r§g§g§b§b}) for one color. This is
    * exactly what {@link ChatColor#of(Color)} builds and renders, without re-parsing the color
    * through the string formatter for every character of every message.
    */
   private static int writeEscapedRgb(char[] target, int position, int rgb) {
      target[position++] = '\u00a7';
      target[position++] = 'x';
      position = writeHexByte(target, position, rgb >> 16 & 0xFF);
      position = writeHexByte(target, position, rgb >> 8 & 0xFF);
      return writeHexByte(target, position, rgb & 0xFF);
   }

   private static int writeHexByte(char[] target, int position, int value) {
      target[position++] = '\u00a7';
      target[position++] = hexDigits[value >> 4 & 0xF];
      target[position++] = '\u00a7';
      target[position++] = hexDigits[value & 0xF];
      return position;
   }

   private Color getColor(String colorCode) {
      int hexStart = findHexColor(colorCode);
      if (hexStart >= 0) {
         try {
            return Color.decode(colorCode.substring(hexStart, hexStart + 7));
         } catch (NumberFormatException exception) {
            SendMessage.warnMessage("Invalid rgb format for '" + colorCode + "', using default gradient colors...");
         }
      } else {
         SendMessage.warnMessage("Invalid rgb format for '" + colorCode + "', using default gradient colors...");
      }

      return null;
   }

   /** Index of the first {@code #rrggbb} token (either hex case), or -1 when none is present. */
   private static int findHexColor(String text) {
      int lastStart = text.length() - 7;
      for (int start = 0; start <= lastStart; start++) {
         if (text.charAt(start) != '#') {
            continue;
         }

         boolean valid = true;
         for (int offset = 1; offset < 7; offset++) {
            char character = text.charAt(start + offset);
            if (!(character >= '0' && character <= '9' || character >= 'a' && character <= 'f' || character >= 'A' && character <= 'F')) {
               valid = false;
               break;
            }
         }

         if (valid) {
            return start;
         }
      }

      return -1;
   }

   public ChatColor getColor(int colorIndex) {
      int rgb = this.colorPalette[colorIndex];
      return ChatColor.of(hexColor(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF));
   }

   /** Returns the gradient text with one color code per original character. */
   public String get() {
      int textLength = this.original.length();
      char[] output = new char[this.start.length() + this.end.length() + textLength * (15 + this.format.length())];
      int position = this.start.length();
      this.start.getChars(0, position, output, 0);

      for (int charIndex = 0; charIndex < textLength; charIndex++) {
         position = writeEscapedRgb(output, position, this.colorPalette[charIndex]);
         this.format.getChars(0, this.format.length(), output, position);
         position += this.format.length();
         output[position++] = this.original.charAt(charIndex);
      }

      this.end.getChars(0, this.end.length(), output, position);
      position += this.end.length();
      return new String(output, 0, position);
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
