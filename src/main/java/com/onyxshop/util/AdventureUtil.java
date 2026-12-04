package com.onyxshop.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map.Entry;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import net.kyori.adventure.platform.bukkit.MinecraftComponentSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.CharacterAndFormat;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.Builder;

/**
 * Adventure/MiniMessage conversion layer with legacy-color support. Wraps
 * {@link LegacyComponentSerializer} and {@link MiniMessage} so the rest of the
 * plugin can pass either {@code §}-coded strings or MiniMessage around.
 *
 * <p>The serializers are built once in the static initializer and are immutable
 * afterwards, so conversion methods are safe to call from any thread. When the
 * server lacks the Adventure API pieces (older or Bedrock-flavored setups) the
 * initializer falls back to standard legacy colors and logs the failure.</p>
 */
public class AdventureUtil extends AdventureUtils {
   private static final Pattern tagPattern;
   private static final Pattern rgbSerializer = Pattern.compile("(?<![:/<&{])(#([0-9a-fA-F]{6}))");
   private static final String BASE = "§";
   private static final String RESET = "§r";
   private static final GsonComponentSerializer legacyGsonSerializer = GsonComponentSerializer.colorDownsamplingGson();
   private static final GsonComponentSerializer gsonSerializer = GsonComponentSerializer.gson();
   private static final LegacyComponentSerializer legacyDeserializer = LegacyComponentSerializer.legacySection();
   private static final LegacyComponentSerializer legacySerializer;
   private static final LegacyComponentSerializer bedrockLegacySerializer;
   private static final String BEDROCK_COLORS;
   private static final String BEDROCK_DECORATIONS;
   private static final MiniMessage miniMessage;

   public AdventureUtil() {
   }

   @Override
   public String formatMiniToLegacy(String message) {
      return legacyDeserializer.serialize(this.formatMini(message));
   }

   @Override
   public Component formatMini(String message) {
      return miniMessage.deserialize(message.replace('§', '&'));
   }

   public static String serialize(Component component) {
      return ((String)miniMessage.serialize(component)).replace("\\<", "<");
   }

   @Override
   public String formatLegacyToMini(String message) {
      return ((String)miniMessage.serialize(legacySerializer.deserialize(rgbSerializer.matcher(message.replace('§', '&')).replaceAll("<$1>"))))
         .replace("\\<", "<");
   }

   public static String toLegacy(Component component) {
      return legacyDeserializer.serialize(component);
   }

   /**
    * Renders a component to a Bedrock-compatible legacy string. On color changes
    * an explicit {@code §r} is inserted so colors do not bleed, and active
    * decorations are re-applied after every newline, since Bedrock does not keep
    * formatting across line breaks.
    */
   public static String toBedrockLegacy(Component component) {
      String legacyText = bedrockLegacySerializer.serialize(component);
      int textLength = legacyText.length();
      StringBuilder builder = new StringBuilder(textLength);
      int formatBits = 0;
      boolean sawReset = false;

      for (int index = 0; index < textLength; index++) {
         char character = legacyText.charAt(index);
         if (character == 167 && index != textLength - 1) {
            char codeChar = legacyText.charAt(++index);
            if (!sawReset || codeChar != 'r') {
               if (!sawReset && BEDROCK_COLORS.indexOf(codeChar) != -1 && formatBits != 0) {
                  builder.append("§r");
               }

               builder.append("§").append(codeChar);
               sawReset = codeChar == 'r';
               formatBits = setBedrockFormattingFlag(formatBits, codeChar);
            }
         } else {
            builder.append(character);
            sawReset = false;
            if (character == '\n' && formatBits != 0) {
               applyBedrockFormattingFlags(formatBits, builder);
            }
         }
      }

      return builder.toString();
   }

   /** Sets the color/decoration bit for a legacy code and returns the new mask. */
   private static int setBedrockFormattingFlag(int formatBits, char codeChar) {
      if (codeChar == 'r') {
         return 0;
      } else {
         int index = BEDROCK_COLORS.indexOf(codeChar);
         if (index == -1) {
            index = BEDROCK_DECORATIONS.indexOf(codeChar);
            return index == -1 ? formatBits : formatBits | 1 << BEDROCK_COLORS.length() + index;
         } else {
            return 1 << index;
         }
      }
   }

   private static void applyBedrockFormattingFlags(int formatBits, StringBuilder builder) {
      int colorsLength = BEDROCK_COLORS.length();

      for (int index = 0; index < colorsLength; index++) {
         if ((formatBits >> index & 1) == 1) {
            builder.append("§").append(BEDROCK_COLORS.charAt(index));
         }
      }

      for (int index = 0; index < BEDROCK_DECORATIONS.length(); index++) {
         if ((formatBits >> index + colorsLength & 1) == 1) {
            builder.append("§").append(BEDROCK_DECORATIONS.charAt(index));
         }
      }
   }

   @Override
   public Component formatLegacyAndMini(String message) {
      return this.formatMini(this.formatLegacyToMini(message));
   }

   @Override
   public String formatJsonString(String message) {
      return (String)gsonSerializer.serialize(this.formatLegacyAndMini(message));
   }

   @Override
   public String getAsJson(String message) {
      return (String)gsonSerializer.serialize(legacySerializer.deserialize(message));
   }

   public static Component fromGson(String json) {
      return gsonSerializer.deserialize(json);
   }

   @Override
   public String getGsonComponent(String message) {
      return (String)gsonSerializer.serialize(this.formatMini(this.formatLegacyToMini(message)));
   }

   public static String asGson(Component component) {
      return (String)gsonSerializer.serialize(component);
   }

   public static String toMinecraftComponentRaw(String serializedComponent) {
      return (String)MinecraftComponentSerializer.get().serialize(miniMessage.deserialize(serializedComponent));
   }

   public static Object toMinecraftComponent(String serializedComponent) {
      return MinecraftComponentSerializer.get().deserialize(toMinecraftComponentRaw(serializedComponent));
   }

   public static String fromComponent(Object componentObject) {
      return (String)MinecraftComponentSerializer.get().serialize((Component)componentObject);
   }

   /**
    * Converts a translatable component through Paper's native Adventure bridge.
    * Uses reflection because the bridge only exists on Paper; falls back to the
    * Bukkit component serializer on any failure.
    */
   public static Object asVanilla(Translatable translatable) {
      try {
         return ReflectUtil.invokeStaticLegacyMethod("asVanilla", "io.papermc.paper.adventure.PaperAdventure", new Class[]{Component.class}, translatable.get());
      } catch (Exception exception) {
         return MinecraftComponentSerializer.get().serialize((Component)translatable.get());
      }
   }

   @Override
   public String stripColor(String message) {
      return tagPattern.matcher(message).replaceAll("");
   }

   /**
    * Scans a legacy/MiniMessage string from the end and returns the currently
    * active formatting as {@code <tag><tag>...}. Returns an empty string when a
    * closing color tag is found, since the effective color is then reset.
    */
   @Override
   public String getLastColors(String message) {
      int cursor = message.length();
      LinkedHashMap<String, Boolean> map = new LinkedHashMap<>();
      String lastColorTag = null;
      boolean sawClosingColor = false;

      while (cursor > 0) {
         int index = message.lastIndexOf(60, cursor - 1);
         if (index == -1) {
            break;
         }

         int closingIndex = message.indexOf(62, index);
         if (closingIndex == -1) {
            cursor = index;
         } else {
            String tagContent = message.substring(index + 1, closingIndex);
            if (tagContent.startsWith("/")) {
               String closingName = tagContent.substring(1);
               if (closingName.isEmpty() || AdventureUtil.Color.isValid(closingName) || tagContent.substring(1).matches("#[0-9a-fA-F]{6}")) {
                  sawClosingColor = true;
               } else if (AdventureUtil.Format.isValid(closingName)) {
                  map.put(closingName.toLowerCase(), false);
               }
            } else if (lastColorTag == null && AdventureUtil.Format.isValid(tagContent)) {
               String formatName = tagContent.toLowerCase();
               if (!map.containsKey(formatName)) {
                  map.put(formatName, true);
               }
            } else if (tagContent.startsWith("#") && tagContent.matches("#[0-9a-fA-F]{6}") || AdventureUtil.Color.isValid(tagContent)) {
               lastColorTag = tagContent;
               break;
            }

            cursor = index;
         }
      }

      if (lastColorTag == null) {
         return "";
      } else if (sawClosingColor) {
         return "";
      } else {
         StringBuilder builder = new StringBuilder("<").append(lastColorTag).append(">");
         ArrayList<String> activeFormats = new ArrayList<>();

         for (Entry<String, Boolean> entry : map.entrySet()) {
            if ((Boolean)entry.getValue()) {
               activeFormats.add((String)entry.getKey());
            }
         }

         Collections.reverse(activeFormats);

         for (String formatName : activeFormats) {
            builder.append("<").append(formatName).append(">");
         }

         return builder.toString();
      }
   }

   static {
      Builder builder = null;

      try {
         builder = (Builder)ReflectUtil.invokeLegacyVersionMethod("toBuilder", LegacyComponentSerializer.legacyAmpersand());
         builder = builder.flattener(ComponentFlattener.basic());
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to initialize Adventure Utils");
         exception.printStackTrace();
      }

      if (ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.v1_16_R1)) {
         builder.hexColors();
         builder.useUnusualXRepeatedCharacterHexFormat();
      }

      legacySerializer = builder.build();
      ArrayList<CharacterAndFormat> values = new ArrayList<>(CharacterAndFormat.defaults());
      values.remove(CharacterAndFormat.STRIKETHROUGH);
      values.remove(CharacterAndFormat.UNDERLINED);
      values.add(CharacterAndFormat.characterAndFormat('g', TextColor.color(221, 214, 5)));
      values.add(CharacterAndFormat.characterAndFormat('h', TextColor.color(227, 212, 209)));
      values.add(CharacterAndFormat.characterAndFormat('i', TextColor.color(206, 202, 202)));
      values.add(CharacterAndFormat.characterAndFormat('j', TextColor.color(68, 58, 59)));
      values.add(CharacterAndFormat.characterAndFormat('m', TextColor.color(151, 22, 7)));
      values.add(CharacterAndFormat.characterAndFormat('n', TextColor.color(180, 104, 77)));
      values.add(CharacterAndFormat.characterAndFormat('p', TextColor.color(222, 177, 45)));
      values.add(CharacterAndFormat.characterAndFormat('q', TextColor.color(17, 160, 54)));
      values.add(CharacterAndFormat.characterAndFormat('s', TextColor.color(44, 186, 168)));
      values.add(CharacterAndFormat.characterAndFormat('t', TextColor.color(33, 73, 123)));
      values.add(CharacterAndFormat.characterAndFormat('u', TextColor.color(154, 92, 198)));
      values.add(CharacterAndFormat.characterAndFormat('v', TextColor.color(235, 114, 20)));

      LegacyComponentSerializer legacyComponentSerializer;
      try {
         legacyComponentSerializer = LegacyComponentSerializer.builder().character('§').formats(values).build();
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to initialize Bedrock Adventure Utils, falling back to standard legacy colors");
         exception.printStackTrace();
         legacyComponentSerializer = legacyDeserializer;
      }

      bedrockLegacySerializer = legacyComponentSerializer;
      StringBuilder colorChars = new StringBuilder();
      StringBuilder decorationChars = new StringBuilder();

      for (CharacterAndFormat characterAndFormat : values) {
         if (characterAndFormat.format() instanceof TextColor) {
            colorChars.append(characterAndFormat.character());
         }

         if (characterAndFormat.format() instanceof TextDecoration) {
            decorationChars.append(characterAndFormat.character());
         }
      }

      BEDROCK_COLORS = colorChars.toString();
      BEDROCK_DECORATIONS = decorationChars.toString();
      net.kyori.adventure.text.minimessage.MiniMessage.Builder miniMessageBuilder = MiniMessage.builder();
      miniMessageBuilder.tags(TagResolver.standard());
      miniMessageBuilder.strict(false);
      miniMessage = miniMessageBuilder.build();
      HashSet tagNames = new HashSet();
      tagNames.addAll(AdventureUtil.Color.names());
      tagNames.addAll(AdventureUtil.Format.names());
      tagNames.addAll(AdventureUtil.Special.names());
      tagPattern = Pattern.compile("</?!?(?:(" + String.join("|", tagNames) + ")(?::[^>]+)?|#[0-9a-fA-F]{6})>");
   }

   /** Named legacy chat colors with their enum constant names. */
   private static enum Color {
      BLACK("black"),
      DARK_BLUE("dark_blue"),
      DARK_GREEN("dark_green"),
      DARK_AQUA("dark_aqua"),
      DARK_RED("dark_red"),
      DARK_PURPLE("dark_purple"),
      GOLD("gold"),
      GRAY("gray"),
      DARK_GRAY("dark_gray"),
      BLUE("blue"),
      GREEN("green"),
      AQUA("aqua"),
      RED("red"),
      LIGHT_PURPLE("light_purple"),
      YELLOW("yellow"),
      WHITE("white");

      private final String name;

      private Color(String name) {
         this.name = name;
      }

      public static List<String> names() {
         return Arrays.stream(values()).map(AdventureUtil.Color::getName).collect(Collectors.toList());
      }

      public String getName() {
         return this.name;
      }

      private static boolean isValid(String candidate) {
         for (AdventureUtil.Color color : values()) {
            if (color.name.equals(candidate.toLowerCase(Locale.ENGLISH))) {
               return true;
            }
         }

         return false;
      }
   }

   /** Legacy formatting decorations and their MiniMessage aliases. */
   private static enum Format {
      BOLD("bold", "b"),
      ITALIC("italic", "i", "em"),
      UNDERLINED("underlined", "u"),
      STRIKETHROUGH("strikethrough", "st"),
      OBFUSCATED("obfuscated", "obf");

      private final String[] names;

      private Format(String... formatNames) {
         this.names = formatNames;
      }

      public static List<String> names() {
         return Arrays.stream(values()).flatMap(format -> Arrays.stream(format.getNames())).collect(Collectors.toList());
      }

      public String[] getNames() {
         return this.names;
      }

      private static boolean isValid(String candidate) {
         candidate = candidate.toLowerCase(Locale.ROOT);

         for (AdventureUtil.Format format : values()) {
            for (String alias : format.names) {
               if (alias.equals(candidate)) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   /** MiniMessage special tags (color, hover, click, gradient, ...). */
   private static enum Special {
      COLOR("color", "colour", "c"),
      HOVER("hover"),
      CLICK("click"),
      KEY("key"),
      TRANSLATABLE("lang", "translatable", "tr"),
      TRANSLATABLE_FALLBACK("lang_or", "translate_or", "tr_or"),
      INSERTION("insertion"),
      FONT("font"),
      GRADIENT("gradient"),
      RAINBOW("rainbow"),
      TRANSITION("transition"),
      RESET("reset"),
      NEWLINE("newLine", "br"),
      SELECTOR("selector", "sel"),
      SCORE("score"),
      NBT("nbt", "data");

      private final String[] names;

      private Special(String... specialNames) {
         this.names = specialNames;
      }

      public static List<String> names() {
         return Arrays.stream(values()).flatMap(special -> Arrays.stream(special.getNames())).collect(Collectors.toList());
      }

      public String[] getNames() {
         return this.names;
      }

      private static boolean isValid(String candidate) {
         candidate = candidate.toLowerCase(Locale.ROOT);

         for (AdventureUtil.Special special : values()) {
            for (String alias : special.names) {
               if (alias.equals(candidate)) {
                  return true;
               }
            }
         }

         return false;
      }
   }
}
