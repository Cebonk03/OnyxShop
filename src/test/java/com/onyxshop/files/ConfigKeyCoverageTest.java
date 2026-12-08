package com.onyxshop.files;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/**
 * Guards that every literal key read through {@link ConfigManager} exists in the file the handle
 * points at. A renamed key that no longer matches its resource compiles fine and silently falls
 * back to the hardcoded default, which this test catches.
 *
 * <p>Four call shapes are covered: a literal on the handle itself, a literal on the packaged
 * defaults ({@code getGui().getDef().getString(...)}), and the two helpers that receive the key
 * from their caller instead of reading it inline ({@link ConfigManager#getDuration(String, String)}
 * and {@code SoundEffects.getSound(String)}).
 *
 * <p>Keys assembled at runtime are invisible to this scan and are pinned by
 * {@code ConfigShapeTest} instead: {@code economy.currency-formats.<type>[:<currency>]}
 * (getPathIgnoreCase), {@code commands.<name>.disabled-worlds},
 * {@code seasonal-pricing.lore-icons.<season>.*},
 * {@code seasonal-pricing.modifiers.<season>.<section>.<item>},
 * {@code discounts.by-section.<section>.<group>},
 * {@code sell-multipliers.by-section.<section>.<group>},
 * {@code events.level-rewards.rewards.<level>}, {@code lore.layout.<section>},
 * {@code transaction-screens.<screen>.items.<id>.*} and
 * {@code navigation-bars.<bar>.items.<id>.*}.
 */
class ConfigKeyCoverageTest {
   private static final Path SOURCE_DIR = Paths.get("src/main/java");
   private static final Path RESOURCE_DIR = Paths.get("src/main/resources");
   private static final Pattern READ = Pattern.compile(
      "ConfigManager\\.(getConfig|getModules|getIntegrations|getGui)\\(\\)\\s*"
         + "\\.(?:getString|getBoolean|getInt|getDouble|getLong|getStringList|getList|getMapList|getConfigurationSection|contains|isSet)\\(\\s*\"([^\"]+)\""
   );
   private static final Pattern DEFAULT_READ = Pattern.compile(
      "ConfigManager\\.(getConfig|getModules|getIntegrations|getGui)\\(\\)\\s*\\.getDef\\(\\)\\s*"
         + "\\.(?:getString|getBoolean|getInt|getDouble|getLong|getStringList|getList|getMapList|getConfigurationSection|contains|isSet)\\(\\s*\"([^\"]+)\""
   );
   private static final Pattern DURATION_READ = Pattern.compile("ConfigManager\\.getDuration\\(\\s*\"([^\"]+)\"");
   private static final Pattern SOUND_READ = Pattern.compile("\\.getSound\\(\\s*\"([^\"]+)\"");
   private static final Map<String, String> HANDLE_RESOURCE = new HashMap<>();

   /** Keys the code reads deliberately without a packaged default. */
   private static final Set<String> OPTIONAL_KEYS = new LinkedHashSet<>();

   static {
      HANDLE_RESOURCE.put("getConfig", "config.yml");
      HANDLE_RESOURCE.put("getModules", "modules.yml");
      HANDLE_RESOURCE.put("getIntegrations", "integrations.yml");
      HANDLE_RESOURCE.put("getGui", "gui.yml");

      OPTIONAL_KEYS.add("storage.mysql.use-ssl");
      OPTIONAL_KEYS.add("storage.mysql.verify-server-certificate");
      OPTIONAL_KEYS.add("storage.postgresql.ssl");
      OPTIONAL_KEYS.add("storage.postgresql.ssl-mode");
      OPTIONAL_KEYS.add("menus.sellgui.items");
   }

   @Test
   void everyLiteralKeyResolvesInItsResource() throws IOException {
      Map<String, YamlConfiguration> resources = new HashMap<>();
      for (String fileName : new LinkedHashSet<>(HANDLE_RESOURCE.values())) {
         Path file = RESOURCE_DIR.resolve(fileName);
         assertTrue(Files.isRegularFile(file), "expected packaged default " + file.toAbsolutePath());
         resources.put(fileName, YamlConfiguration.loadConfiguration(file.toFile()));
      }

      List<String> unresolved = new ArrayList<>();
      for (Path source : javaSources()) {
         String content = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);
         collectUnresolved(resources, unresolved, READ, content, source, null);
         collectUnresolved(resources, unresolved, DEFAULT_READ, content, source, null);
         collectUnresolved(resources, unresolved, DURATION_READ, content, source, "config.yml");
         collectUnresolved(resources, unresolved, SOUND_READ, content, source, "gui.yml");
      }

      assertTrue(unresolved.isEmpty(), String.join("\n", unresolved));
   }

   private static void collectUnresolved(
      Map<String, YamlConfiguration> resources, List<String> unresolved, Pattern pattern, String content, Path source, String fixedResource
   ) {
      Matcher matcher = pattern.matcher(content);
      while (matcher.find()) {
         String resourceName = fixedResource != null ? fixedResource : HANDLE_RESOURCE.get(matcher.group(1));
         String key = matcher.group(matcher.groupCount());
         if (isDynamic(key) || OPTIONAL_KEYS.contains(key)) {
            continue;
         }

         if (!resources.get(resourceName).contains(key)) {
            unresolved.add(resourceName + " is missing '" + key + "' (read by " + SOURCE_DIR.relativize(source) + ")");
         }
      }
   }

   /** Dynamic paths are built at runtime from shop, section or currency ids. */
   private static boolean isDynamic(String key) {
      return key.indexOf('%') >= 0 || key.indexOf(' ') >= 0 || key.indexOf('+') >= 0 || key.endsWith(".");
   }

   private static List<Path> javaSources() throws IOException {
      try (Stream<Path> paths = Files.walk(SOURCE_DIR)) {
         return paths.filter(path -> path.toString().endsWith(".java")).filter(Files::isRegularFile).sorted().collect(Collectors.toList());
      }
   }
}
