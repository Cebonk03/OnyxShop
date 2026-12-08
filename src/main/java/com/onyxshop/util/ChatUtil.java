package com.onyxshop.util;

import java.awt.Color;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.ChatColor;

/**
 * Legacy color formatting helpers: translates {@code &}-codes, resolves
 * {@code #rrggbb} RGB codes where the server supports them, and detects MiniMessage
 * content through the optional Adventure bridge.
 *
 * <p>When the Adventure utility is unavailable (older servers, or a server that does
 * not provide the Adventure libraries) all operations degrade to plain
 * {@link ChatColor} handling. The class is stateless, so its methods are safe to
 * call from any thread.</p>
 */
public class ChatUtil {
   private static final Pattern rgbPattern = Pattern.compile("#[a-fA-F0-9]{6}");
   private static final Pattern startGradientPattern = Pattern.compile("<gradient:#[a-fA-F0-9]{6}>");
   private static final Pattern endGradientPattern = Pattern.compile("</gradient:#[a-fA-F0-9]{6}>");
   private static final AdventureUtils adventureUtils = loadAdventureUtils();
   private static final boolean supportsRGB = ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.v1_16_R1);

   public ChatUtil() {
   }

   public static AdventureUtils getAdventureUtils() {
      return adventureUtils;
   }

   /**
    * Returns the trailing color/format codes of a legacy string (the codes that
    * would still apply at its end), or the raw hex code when one is found.
    */
   public static String getLastColor(String message) {
      String suffix = "";
      int length = message.length();

      for (int charIndex = length - 1; charIndex > -1; charIndex--) {
         char character = message.charAt(charIndex);
         if ((character == 167 || character == '&') && charIndex < length - 1) {
            char codeChar = message.charAt(charIndex + 1);
            ChatColor chatColor = ChatColor.getByChar(codeChar);
            if (chatColor != null) {
               if (chatColor.isColor() || chatColor.equals(ChatColor.RESET)) {
                  suffix = chatColor.toString() + suffix;
                  break;
               }

               if (chatColor.isFormat()) {
                  suffix = chatColor.toString() + suffix;
               }
            }
         } else if (character == '#' && charIndex < length - 6 && supportsRGB && ServerInfo.supportsSpigot()) {
            String hexColor = message.substring(charIndex, charIndex + 6);

            try {
               Color.decode(hexColor);
               return character + hexColor;
            } catch (NumberFormatException exception) {
            }
         }
      }

      return suffix;
   }

   private static String formatLegacy(String message) {
      if (supportsRGB) {
         Gradient gradient = findGradient(message);
         if (gradient != null) {
            message = gradient.get();
         }

         for (Matcher matcher = rgbPattern.matcher(message); matcher.find(); matcher = rgbPattern.matcher(message)) {
            String hexColor = message.substring(matcher.start(), matcher.end());
            net.md_5.bungee.api.ChatColor chatColor = net.md_5.bungee.api.ChatColor.of(hexColor);
            if (matcher.start() != 0 && matcher.end() != message.length()) {
               if (message.charAt(matcher.start() - 1) == '&') {
                  hexColor = "&" + hexColor;
               }

               if (message.charAt(matcher.start() - 1) == '{' && message.charAt(matcher.end()) == '}') {
                  hexColor = "{" + hexColor + "}";
               }
            }

            message = message.replace(hexColor, String.valueOf(chatColor));
         }
      }

      return ChatColor.translateAlternateColorCodes('&', message).replace("\\n", "\n");
   }

   private static Gradient findGradient(String message) {
      Matcher matcher = startGradientPattern.matcher(message);
      if (matcher.find()) {
         String startTag = message.substring(matcher.start(), matcher.end());
         matcher = endGradientPattern.matcher(message);
         if (matcher.find()) {
            String endTag = message.substring(matcher.start(), matcher.end());
            return new Gradient(startTag, endTag, message);
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static String formatVanilla(String rawText) {
      if (supportsRGB) {
         for (Matcher matcher = rgbPattern.matcher(rawText); matcher.find(); matcher = rgbPattern.matcher(rawText)) {
            String hexColor = rawText.substring(matcher.start(), matcher.end());
            net.md_5.bungee.api.ChatColor chatColor = net.md_5.bungee.api.ChatColor.of(hexColor);
            if (matcher.start() != 0 && matcher.end() != rawText.length()) {
               if (rawText.charAt(matcher.start() - 1) == '&') {
                  hexColor = "&" + hexColor;
               }

               if (rawText.charAt(matcher.start() - 1) == '{' && rawText.charAt(matcher.end()) == '}') {
                  hexColor = "{" + hexColor + "}";
               }
            }

            rawText = rawText.replace(hexColor, String.valueOf(chatColor));
         }
      }

      return ChatColor.translateAlternateColorCodes('&', rawText).replace("\\n", "\n");
   }

   /** True when the message carries an RGB hex color and the server supports it. */
   public static boolean hasRGB(String message) {
      if (ServerInfo.getVersion().olderOrEqualAs(ServerInfo.Version.v1_15_R1)) {
         return false;
      } else {
         if (adventureUtils != null) {
            message = adventureUtils.formatMiniToLegacy(message);
         }

         String plainText = formatLegacy(message).replace("§x", "#").replaceAll("§", "");
         return rgbPattern.matcher(plainText).find();
      }
   }

   /** Applies legacy color formatting, resolving MiniMessage first when available. */
   public static String formatColors(String rawText) {
      if (adventureUtils != null) {
         rawText = adventureUtils.formatMiniToLegacy(rawText);
      } else {
         rawText = MiniMessageFallback.stripPalette(rawText);
      }

      return formatLegacy(rawText);
   }

   public static String stripColor(String message) {
      return adventureUtils != null ? adventureUtils.stripColor(message) : ChatColor.stripColor(message);
   }

   public static String getLastColors(String message) {
      return adventureUtils != null ? adventureUtils.getLastColors(message) : getLastColor(message);
   }

   public static String toMini(String message) {
      return adventureUtils.formatLegacyToMini(message);
   }

   public static String getGsonComponent(String message) {
      return adventureUtils.getGsonComponent(message);
   }

   /**
    * Loads the Adventure bridge when the platform provides MiniMessage. The
    * platform-bukkit serializer is only required by NMS helpers that have no
    * callers on Paper, so requiring it here would disable Adventure on servers
    * that bundle MiniMessage without adventure-platform. Missing classes are
    * expected on older servers and degrade silently; a failure after MiniMessage
    * is present is a real bug and is printed.
    */
   private static AdventureUtils loadAdventureUtils() {
      if (!ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.v1_16_R3)
         || !isClassPresent("net.kyori.adventure.text.minimessage.MiniMessage")) {
         return null;
      }

      try {
         return (AdventureUtils)ReflectUtil.getPaperFeature("util.AdventureUtil");
      } catch (Throwable throwable) {
         throwable.printStackTrace();
         return null;
      }
   }

   private static boolean isClassPresent(String className) {
      try {
         Class.forName(className, false, ChatUtil.class.getClassLoader());
         return true;
      } catch (ClassNotFoundException | LinkageError ignored) {
         return false;
      }
   }
}
