package com.onyxshop.files;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.text.minimessage.MiniMessage;
import com.onyxshop.util.MiniMessageFallback;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

/** Guards the language-file contract: keys, placeholders, palette and MiniMessage syntax. */
class LangFilesTest {
   private static final Path LANG_DIR = Paths.get("src/main/resources/lang");
   private static final Path LANG_SOURCE = Paths.get("src/main/java/com/onyxshop/files/Lang.java");
   private static final Pattern ENUM_ENTRY = Pattern.compile("^   ([A-Z][A-Z0-9_]+)\\(", Pattern.MULTILINE);
   private static final Pattern PLACEHOLDER = Pattern.compile("%[A-Za-z0-9_/-]+%");
   private static final Pattern COMMAND_TOKEN = Pattern.compile("/[a-zA-Z][a-zA-Z0-9_-]*");
   private static final Pattern TAG = Pattern.compile("</?[^<>]+>");
   private static final Pattern BARE_RGB = Pattern.compile("(?<![:/<&{])(#[0-9a-fA-F]{6})");
   private static final Pattern LEGACY_CODE = Pattern.compile("\u00a7|&[0-9a-fk-orA-FK-OR]");
   private static final Pattern PALETTE_TAG = Pattern.compile(
      "</?(?:dark_gray|gray|white|gold|green|red|yellow|aqua|light_purple|bold|strikethrough|reset)>"
   );
   private static final Pattern ANGLE_TOKEN = Pattern.compile("<[^<>]+>");
   private static final Set<String> PALETTE_NAMES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
      "dark_gray", "gray", "white", "gold", "green", "red", "yellow", "aqua", "light_purple", "bold",
      "strikethrough", "reset"
   )));
   private static final Set<String> OPEN_SPAN_KEYS = Collections.unmodifiableSet(
      new HashSet<>(Arrays.asList("shop-prefix", "console-prefix"))
   );
   /** Tokens the runtime replaces with {@code String#replace}; renaming them silently breaks every locale. */
   private static final List<String> JAVA_LITERAL_TOKENS = Collections.unmodifiableList(Arrays.asList(
      "%bought/sold%", "%buy/sell-method%", "%option%", "%option2%", "%scale%", "%default%", "%dpp%"
   ));
   private static final MiniMessage STRICT_MINI_MESSAGE = MiniMessage.builder().strict(true).build();

   @Test
   void everyLocaleFileMatchesTheKeyAndPlaceholderContract() throws IOException {
      Map<String, String> english = loadValues(LANG_DIR.resolve("lang-en.yml"));
      Set<String> canonicalKeys = canonicalKeys(english.keySet());
      assertEquals(canonicalKeys, english.keySet(), "lang-en.yml must contain the full canonical key set");
      assertTrue(
         english.keySet().stream().allMatch(key -> key.matches("[a-z0-9,.-]+")),
         "keys with underscores never resolve through Lang.getKey()"
      );

      List<Path> files;
      try (Stream<Path> stream = Files.list(LANG_DIR)) {
         files = stream.filter(path -> path.getFileName().toString().matches("lang-.*\\.yml"))
            .sorted()
            .collect(Collectors.toList());
      }

      assertEquals(
         new HashSet<>(Arrays.asList(
            "lang-en.yml",
            "lang-hi.yml",
            "lang-id.yml",
            "lang-zh_cn.yml"
         )),
         files.stream().map(path -> path.getFileName().toString()).collect(Collectors.toSet()),
         "shipped locale files must match StartupReload.SUPPORTED_LANGUAGE_FILES"
      );
      Map<String, List<String>> englishPlaceholders = placeholders(english);
      Map<String, List<String>> englishTags = tags(english);
      Map<String, Set<String>> englishCommands = commands(english);

      for (Path file : files) {
         String name = file.getFileName().toString();
         Map<String, String> values = loadValues(file);
         assertEquals(canonicalKeys, values.keySet(), name + " key set");

         for (Map.Entry<String, String> entry : values.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            assertFalse(value.isEmpty(), name + " empty value for " + key);
            assertFalse(LEGACY_CODE.matcher(value).find(), name + " uses a legacy color code at " + key);
            assertEquals(englishPlaceholders.get(key), placeholderList(value), name + " placeholders at " + key);
            assertEquals(englishTags.get(key), tagList(value), name + " tags at " + key);
            assertEquals(english.get(key).startsWith("\n"), value.startsWith("\n"), name + " leading newline at " + key);
            Set<String> missingCommands = new HashSet<>(englishCommands.get(key));
            missingCommands.removeAll(commandTokens(value));
            assertTrue(
               missingCommands.isEmpty(),
               name + " drops command literals " + missingCommands + " at " + key
            );
            assertFalse(
               BARE_RGB.matcher(value).find(),
               name + " contains a bare #rrggbb that production rewrites into a MiniMessage color tag at " + key
            );
            if ("shop-prefix".equals(key)) {
               assertTrue(value.endsWith(" "), name + " shop-prefix must keep its trailing space");
            }
         }
      }
   }

   @Test
   void everyValueSurvivesTheRuntimeMiniMessageConversion() throws IOException {
      Set<String> literalTags = literalAngleTokens(loadValues(LANG_DIR.resolve("lang-en.yml")));
      for (Path file : localeFiles()) {
         Map<String, String> values = loadValues(file);
         for (Map.Entry<String, String> entry : values.entrySet()) {
            if (OPEN_SPAN_KEYS.contains(entry.getKey())) {
               continue;
            }

            String value = BARE_RGB.matcher(entry.getValue().replace('\u00a7', '&')).replaceAll("<$1>");
            String escaped = escapeLiteralTags(value, literalTags);
            assertDoesNotThrow(
               () -> STRICT_MINI_MESSAGE.deserialize(escaped),
               file.getFileName() + " invalid MiniMessage at " + entry.getKey()
            );
         }
      }
   }

   @Test
   void englishKeepsTheTokensJavaSubstitutesLiterally() throws IOException {
      String english = String.join("\n", loadValues(LANG_DIR.resolve("lang-en.yml")).values());
      for (String token : JAVA_LITERAL_TOKENS) {
         assertTrue(english.contains(token), "lang-en.yml must keep the literal token " + token);
      }
   }

   /** Escapes angle-bracket text the runtime treats literally (usage syntax, reset) so strict parsing ignores it. */
   private static String escapeLiteralTags(String value, Set<String> literalTags) {
      String escaped = value.replace("<reset>", "\\<reset>").replace("</reset>", "\\</reset>");
      for (String tag : literalTags) {
         escaped = escaped.replace(tag, "\\" + tag);
      }

      return escaped;
   }

   private static Set<String> literalAngleTokens(Map<String, String> values) {
      Set<String> tokens = new HashSet<>();
      for (String value : values.values()) {
         Matcher matcher = ANGLE_TOKEN.matcher(value);
         while (matcher.find()) {
            String token = matcher.group();
            String name = token.substring(1, token.length() - 1).replace("/", "").split(":")[0];
            if (!PALETTE_NAMES.contains(name)) {
               tokens.add(token);
            }
         }
      }

      return tokens;
   }

   @Test
   void fallbackStripsOnlyPaletteTags() {
      assertEquals(
         "No <section> here.",
         MiniMessageFallback.stripPalette("<red>No <section> here.</red>")
      );
      String stripped = MiniMessageFallback.stripPalette(
         "<dark_gray><bold>Title</bold></dark_gray> <green>ok</green> <reset>"
      );
      assertFalse(PALETTE_TAG.matcher(stripped).find(), stripped);
   }

   private static Set<String> canonicalKeys(Set<String> englishKeys) throws IOException {
      Set<String> keys = new HashSet<>();
      String source = new String(Files.readAllBytes(LANG_SOURCE), StandardCharsets.UTF_8);
      Matcher matcher = ENUM_ENTRY.matcher(source);
      while (matcher.find()) {
         keys.add(matcher.group(1).toLowerCase(Locale.ENGLISH).replace('_', '-').replace('0', ','));
      }

      keys.addAll(englishKeys);
      return keys;
   }

   private static List<Path> localeFiles() throws IOException {
      try (Stream<Path> stream = Files.list(LANG_DIR)) {
         return stream.filter(path -> path.getFileName().toString().matches("lang-.*\\.yml"))
            .sorted()
            .collect(Collectors.toList());
      }
   }

   private static Map<String, List<String>> placeholders(Map<String, String> values) {
      Map<String, List<String>> result = new LinkedHashMap<>();
      for (Map.Entry<String, String> entry : values.entrySet()) {
         result.put(entry.getKey(), placeholderList(entry.getValue()));
      }

      return result;
   }

   private static Map<String, List<String>> tags(Map<String, String> values) {
      Map<String, List<String>> result = new LinkedHashMap<>();
      for (Map.Entry<String, String> entry : values.entrySet()) {
         result.put(entry.getKey(), tagList(entry.getValue()));
      }

      return result;
   }

   private static List<String> tagList(String value) {
      List<String> found = new ArrayList<>();
      Matcher matcher = TAG.matcher(value);
      while (matcher.find()) {
         found.add(matcher.group());
      }
      Collections.sort(found);
      return found;
   }

   private static List<String> placeholderList(String value) {
      List<String> found = new ArrayList<>();
      Matcher matcher = PLACEHOLDER.matcher(value);
      while (matcher.find()) {
         found.add(matcher.group());
      }
      Collections.sort(found);
      return found;
   }

   private static Map<String, Set<String>> commands(Map<String, String> values) {
      Map<String, Set<String>> result = new LinkedHashMap<>();
      for (Map.Entry<String, String> entry : values.entrySet()) {
         result.put(entry.getKey(), commandTokens(entry.getValue()));
      }

      return result;
   }

   private static Set<String> commandTokens(String value) {
      Set<String> found = new HashSet<>();
      Matcher matcher = COMMAND_TOKEN.matcher(value);
      while (matcher.find()) {
         found.add(matcher.group());
      }

      return found;
   }

   private static Map<String, String> loadValues(Path file) throws IOException {
      LoaderOptions options = new LoaderOptions();
      options.setAllowDuplicateKeys(false);

      Object loaded;
      try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
         loaded = new Yaml(options).load(reader);
      }

      Map<?, ?> map = assertInstanceOf(Map.class, loaded, file.getFileName() + " must be a YAML map");
      Map<String, String> values = new LinkedHashMap<>();
      for (Map.Entry<?, ?> entry : map.entrySet()) {
         assertEquals(String.class, entry.getKey().getClass(), file.getFileName() + " has a non-string key");
         assertTrue(entry.getValue() instanceof String, file.getFileName() + " value for " + entry.getKey() + " must be quoted");
         values.put((String)entry.getKey(), (String)entry.getValue());
      }

      return values;
   }
}
