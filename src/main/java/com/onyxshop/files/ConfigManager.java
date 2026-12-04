package com.onyxshop.files;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.config.CommentedConfig;
import com.onyxshop.files.config.Config;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.util.ConfigUtil;
import com.onyxshop.util.NBTMaps;
import com.onyxshop.util.NBTUtils;
import com.onyxshop.util.ServerInfo;
import com.onyxshop.util.exceptions.ConfigLoadException;
import com.onyxshop.util.exceptions.ConfigSaveException;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Owns {@code config.yml} plus the per-section and per-shop YAML trees under {@code sections/}
 * and {@code shops/}. Files are read into memory once and served as {@link Config} handles;
 * writes go through the {@code save*} methods so the in-memory copy stays in sync. Mutations and
 * reloads happen on the server thread, while the transaction-cleanup ticker calls
 * {@link #getDuration(String, String)} from an async scheduler; the static maps are unsynchronized.
 */
public class ConfigManager {
   private final OnyxShop plugin;
   /**
    * File name of the last YAML that failed to load or save, or {@code null} when every file is
    * healthy. Startup and reload avoid replacing a file while this latch points at it.
    */
   public static String badYaml = null;
   private static Config config;
   private final File sectionsFolder;
   private final File shopsFolder;
   private static final Map<String, Config> sections = new HashMap<>();
   private static final Map<String, Config> shops = new HashMap<>();

   public ConfigManager(OnyxShop plugin) {
      this.plugin = plugin;
      this.sectionsFolder = new File(this.plugin.getDataFolder() + "/sections/");
      this.shopsFolder = new File(this.plugin.getDataFolder() + "/shops/");
   }

   public static Config getConfig() {
      return config;
   }

   /** Parses a duration such as {@code 6mo}, {@code 30d}, {@code 12h}, {@code 10m} or {@code 5s}. */
   public static long getDuration(String path, String defaultText) {
      String configuredValue = config == null ? defaultText : config.getString(path, defaultText);
      long millis = parseDuration(configuredValue);
      return millis >= 0L ? millis : parseDuration(defaultText);
   }

   /**
    * Timezone used by cron schedules from {@code scheduler.timezone}. An unknown id falls back to
    * UTC with a warning, instead of {@link TimeZone#getTimeZone(String)}'s silent GMT fallback.
    */
   public static TimeZone getSchedulerTimeZone() {
      String configured = config == null ? "UTC" : config.getString("scheduler.timezone", "UTC");
      if (configured == null) {
         configured = "UTC";
      }

      TimeZone timeZone = TimeZone.getTimeZone(configured);
      if (!timeZone.getID().equals(configured)) {
         SendMessage.warnMessage("Unknown scheduler.timezone '" + configured + "', using UTC instead");
         return TimeZone.getTimeZone("UTC");
      }

      return timeZone;
   }

   private static long parseDuration(String rawDuration) {
      if (rawDuration == null) {
         return -1L;
      }

      String numericPart = rawDuration.trim().toLowerCase(java.util.Locale.ENGLISH);
      long multiplier;
      if (numericPart.endsWith("mo")) {
         multiplier = 30L * 24L * 60L * 60L * 1000L;
         numericPart = numericPart.substring(0, numericPart.length() - 2);
      } else if (numericPart.endsWith("d")) {
         multiplier = 24L * 60L * 60L * 1000L;
         numericPart = numericPart.substring(0, numericPart.length() - 1);
      } else if (numericPart.endsWith("h")) {
         multiplier = 60L * 60L * 1000L;
         numericPart = numericPart.substring(0, numericPart.length() - 1);
      } else if (numericPart.endsWith("m")) {
         multiplier = 60L * 1000L;
         numericPart = numericPart.substring(0, numericPart.length() - 1);
      } else if (numericPart.endsWith("s")) {
         multiplier = 1000L;
         numericPart = numericPart.substring(0, numericPart.length() - 1);
      } else {
         multiplier = 1000L;
      }

      try {
         return Long.parseLong(numericPart) * multiplier;
      } catch (NumberFormatException exception) {
         return -1L;
      }
   }

   /** Resolves a dotted config path, matching each segment case-insensitively when needed. */
   public static String getPathIgnoreCase(String path) {
      String[] pathSegments = path.split("\\.");
      ConfigurationSection section = config;
      StringBuilder builder = new StringBuilder();

      for (int index = 0; index < pathSegments.length; index++) {
         String segment = pathSegments[index];
         if (section != null && !section.contains(segment)) {
            for (String actualKey : section.getKeys(false)) {
               if (actualKey.replace('_', '-').equalsIgnoreCase(segment)) {
                  segment = actualKey;
                  break;
               }
            }
         }

         if (index > 0) {
            builder.append('.');
         }

         builder.append(segment);
         if (section != null) {
            section = section.getConfigurationSection(segment);
         }
      }

      return builder.toString();
   }

   /** Saves and reloads config.yml; on failure records it in {@link #badYaml}. */
   public static void saveConfig() {
      try {
         config.save();
         config.reload();
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = "config.yml";
      }
   }

   public static Config getSection(String sectionId) {
      return sections.get(sectionId);
   }

   public static Set<String> getSections() {
      return sections.keySet();
   }

   /** Persists a section config; unknown ids or I/O failures are reported through {@link #badYaml}. */
   public static void saveSection(String sectionId) {
      try {
         Config config = sections.get(sectionId);
         if (config == null) {
            SendMessage.errorMessage("Cannot save unknown section '" + sectionId + "'");
            badYaml = sectionId + ".yml";
            return;
         }

         config.save();
         config.reload();
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = sectionId + ".yml";
      }
   }

   public Config createSectionConfig(String sectionId) {
      File file = new File(this.plugin.getDataFolder() + File.separator + "sections" + File.separator, sectionId + ".yml");

      try {
         if (!file.exists()) {
            file.createNewFile();
         }

         sections.put(sectionId, this.loadConf(file, false));
         return sections.get(sectionId);
      } catch (IOException exception) {
         SendMessage.warnMessage("A unknown IOE exception occurred while creating a new section config at " + file.getAbsolutePath());
         return null;
      }
   }

   public void deleteSection(String sectionId) {
      try {
         Config config = sections.remove(sectionId);
         ConfigUtil.createBackup(config.getFilePath());
         Files.deleteIfExists(config.getFilePath());
      } catch (IOException exception) {
         SendMessage.errorMessage("Failed to delete '" + sectionId + "' sections config");
         exception.printStackTrace();
      }
   }

   public ShopType getShopType(String shopId) {
      Config config = sections.get(shopId);
      return config.getString("shop-type", "CATEGORY").equals("ROTATING") ? ShopType.ROTATING : ShopType.CATEGORY;
   }

   public static Config getShop(String shopId) {
      return shops.get(shopId);
   }

   public static Set<String> getShops() {
      return shops.keySet();
   }

   /** Persists a shop config; unknown ids or I/O failures are reported through {@link #badYaml}. */
   public static void saveShop(String shopId) {
      try {
         Config config = shops.get(shopId);
         if (config == null) {
            SendMessage.errorMessage("Cannot save unknown shop '" + shopId + "'");
            badYaml = shopId + ".yml";
            return;
         }

         config.save();
         config.reload();
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = shopId + ".yml";
      }
   }

   /** Returns the dotted item paths of a rotating shop's pool ({@code items.<id>}). */
   public List<String> getRotatingItemsRaw(String shopId) {
      ArrayList itemPaths = new ArrayList();
      Config config = shops.get(shopId);
      if (config.contains("items")) {
         config.getConfigurationSection("items").getKeys(false).forEach(entry -> itemPaths.add("items." + entry));
      }

      return itemPaths;
   }

   /** Returns every item path of the shop; rotating shops flatten their item pool instead of pages. */
   public List<String> getItemsRaw(String shopId) {
      if (this.getShopType(shopId) == ShopType.ROTATING) {
         return this.getRotatingItemsRaw(shopId);
      } else {
         ArrayList itemPaths = new ArrayList();

         for (String pageId : this.getPages(shopId, false)) {
            shops.get(shopId).getConfigurationSection("pages." + pageId + ".items").getKeys(false).forEach(entry -> itemPaths.add(pageId + ".items." + entry));
         }

         return itemPaths;
      }
   }

   /** Lists page ids, optionally including pages that have no {@code items} section. */
   public List<String> getPages(String shopId, boolean includeEmptyPages) {
      LinkedList pageIds = new LinkedList();
      Config config = shops.get(shopId);
      if (config.contains("pages")) {
         for (String sectionId : config.getConfigurationSection("pages").getKeys(false)) {
            if (includeEmptyPages || config.contains("pages." + sectionId + ".items")) {
               pageIds.add(sectionId);
            }
         }
      }

      return pageIds;
   }

   public void deleteShop(String shopId) {
      try {
         Config config = shops.remove(shopId.split("\\.")[0]);
         ConfigUtil.createBackup(config.getFilePath());
         Files.deleteIfExists(config.getFilePath());
      } catch (IOException exception) {
         SendMessage.errorMessage("Failed to delete '" + shopId.split("\\.")[0] + "' shops config");
         exception.printStackTrace();
      }
   }

   public Config createShopConfig(String shopId) {
      File file = new File(this.plugin.getDataFolder() + File.separator + "shops" + File.separator, shopId + ".yml");

      try {
         if (!file.exists()) {
            file.createNewFile();
         }

         shops.put(shopId, this.loadConf(file, false));
         return shops.get(shopId);
      } catch (IOException exception) {
         SendMessage.warnMessage("A unknown IOE exception occurred while creating a new shop config at " + file.getAbsolutePath());
         return null;
      }
   }

   public void deleteShopsConfig(String shopId) {
      try {
         Config config = shops.remove(shopId);
         ConfigUtil.createBackup(config.getFilePath());
         Files.deleteIfExists(config.getFilePath());
      } catch (IOException exception) {
         SendMessage.errorMessage("Failed to delete '" + shopId + "' shops config");
         exception.printStackTrace();
      }
   }

   public static String getBadYaml() {
      return badYaml;
   }

   public boolean init() {
      if (badYaml == null) {
         config.setDef(YamlConfiguration.loadConfiguration(new InputStreamReader(this.plugin.getResource("config.yml"))));
      }

      try {
         this.loadSections();
         this.loadShops();
         return true;
      } catch (ConfigSaveException | ConfigLoadException exception) {
         SendMessage.errorMessage(exception.getMessage());
         return false;
      }
   }

   /**
    * Reloads config.yml and then re-reads every section and shop file. A failed config.yml load
    * keeps {@link #badYaml} set so the next reload/startup can regenerate the affected defaults
    * instead of silently writing stale data.
    */
   public boolean reload() {
      try {
         if (config != null) {
            File file = config.getFilePath().toFile();
            if (!file.exists()) {
               this.plugin.saveResource(file.getName(), false);
               config.reload();
               this.initIgnoredTags();
            } else {
               config.reload();
               config.save();
            }
         } else {
            this.loadConfig();
         }

         if (badYaml != null && badYaml.equals("config.yml")) {
            badYaml = null;
         }
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = "config.yml";
         return false;
      }

      try {
         this.loadSections();
         this.loadShops();
         return true;
      } catch (ConfigSaveException | ConfigLoadException exception) {
         SendMessage.errorMessage(exception.getMessage());
         return false;
      }
   }

   /** Creates {@code config.yml} from the packaged default when missing, then loads and saves it. */
   public void loadConfig() {
      boolean createdDefaultFile = false;
      File file = new File(this.plugin.getDataFolder(), "config.yml");
      if (!file.exists()) {
         this.plugin.saveResource("config.yml", false);
         createdDefaultFile = true;
      }

      config = this.loadConf(file, true);
      if (config != null) {
         try {
            config.reload();
            config.save();
         } catch (ConfigLoadException | ConfigSaveException exception) {
            SendMessage.errorMessage(exception.getMessage());
            badYaml = "config.yml";
         }

         if (createdDefaultFile) {
            this.initIgnoredTags();
         }
      }
   }

   private void initIgnoredTags() {
      if (ServerInfo.supportsComponents()) {
         List ignoredTags = config.getStringList("sold-items-ignored-NBTtags");

         for (int index = 0; index < ignoredTags.size(); index++) {
            String tag = (String)ignoredTags.get(index);
            ignoredTags.set(index, NBTMaps.getTag(tag, null, "sold-items-ignored-NBTtags", false));
         }

         config.set("sold-items-ignored-NBTtags", ignoredTags);
         saveConfig();
      }
   }

   /** Loads all section files, creating the versioned default tree on first run. */
   private void loadSections() throws ConfigLoadException, ConfigSaveException {
      int loadedCount = 0;
      if (!this.sectionsFolder.exists() || !this.sectionsFolder.isDirectory()) {
         String layoutVersion = ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.v26_1) ? "2" : "1";
         this.saveResources(this.sectionsFolder, layoutVersion + "-sections");
         this.createExampleSection();

         try {
            Files.move(new File(this.plugin.getDataFolder() + File.separator + layoutVersion + "-sections" + File.separator).toPath(), this.sectionsFolder.toPath());
         } catch (IOException exception) {
            throw new ConfigLoadException("A unknown IOE occurred while renaming sections directory.\n" + this.stackTraceToString(exception));
         }
      }

      File[] files = this.sectionsFolder.listFiles();
      if (files == null) {
         throw new ConfigLoadException("Cannot list section configuration directory " + this.sectionsFolder.getPath());
      }

      Map<String, Config> loaded = new HashMap<>();
      for (File file : files) {
         if (file.isDirectory()) {
            Map<String, Config> map = this.loadFromDir(file, false, 1);
            loadedCount += map.size();
            loaded.putAll(map);
         } else if (file.getName().toLowerCase(java.util.Locale.ENGLISH).endsWith(".yml")) {
            Config config = this.loadConf(file, false);
            if (config != null) {
               loadedCount++;
               loaded.put(file.getName().substring(0, file.getName().length() - 4), config);
            }
         } else {
            SendMessage.logDebugMessage("Skipping non-config file " + file.getName());
         }
      }

      sections.clear();
      sections.putAll(loaded);
      SendMessage.infoMessage(Lang.LOADED_SECTION_CONFIGURATIONS.get().replace("%total%", String.valueOf(loadedCount)));
   }

   /** Copies the packaged example section layout into the plugin data folder. */
   private void saveSections() throws ConfigSaveException {
      try {
         InputStream inputStream = this.getClass().getClassLoader().getResourceAsStream("example.yml");
         FileOutputStream fileOutputStream = new FileOutputStream(this.plugin.getDataFolder().getAbsolutePath() + "/example.yml");
         byte[] buffer = new byte[1024];

         int readBytes;
         while ((readBytes = inputStream.read(buffer)) > 0) {
            fileOutputStream.write(buffer, 0, readBytes);
         }

         fileOutputStream.close();
         inputStream.close();
         SendMessage.infoMessage(Lang.DEFAULT_SECTIONS_CREATED.get().replace("%path%", this.sectionsFolder.getAbsolutePath()));
      } catch (IOException exception) {
         throw new ConfigSaveException(
            "A unknown IOE exception occurred while creating the default sections folder at "
               + this.sectionsFolder.getPath()
               + ":\n"
               + this.stackTraceToString(exception)
         );
      }
   }

   /** Loads all shop files, creating the versioned default tree on first run. */
   private void loadShops() throws ConfigLoadException, ConfigSaveException {
      int loadedCount = 0;
      if (!this.shopsFolder.exists() || !this.shopsFolder.isDirectory()) {
         String resourceFolder = this.plugin.version + "-shops";
         if (this.getClass().getClassLoader().getResourceAsStream(resourceFolder) == null) {
            resourceFolder = (ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.v26_1) ? "261" : "121") + "-shops";
            SendMessage.warnMessage(Lang.CREATING_LATEST_SHOPS.get().replace("%version%", String.valueOf(this.plugin.version)));
         }

         this.saveResources(this.shopsFolder, resourceFolder);

         try {
            Files.move(new File(this.plugin.getDataFolder() + File.separator + resourceFolder + File.separator).toPath(), this.shopsFolder.toPath());
            SendMessage.infoMessage(
               Lang.DEFAULT_SHOPS_CREATED.get().replace("%version%", String.valueOf(this.plugin.version)).replace("%path%", this.shopsFolder.getAbsolutePath())
            );
         } catch (IOException exception) {
            throw new ConfigLoadException("A unknown IOE occurred while renaming shops directory.\n" + this.stackTraceToString(exception));
         }

         this.createExampleShop();
      }

      File[] files = this.shopsFolder.listFiles();
      if (files == null) {
         throw new ConfigLoadException("Cannot list shop configuration directory " + this.shopsFolder.getPath());
      }

      Map<String, Config> loaded = new HashMap<>();
      for (File file : files) {
         if (file.isDirectory()) {
            Map<String, Config> map = this.loadFromDir(file, false, 1);
            loadedCount += map.size();
            loaded.putAll(map);
         } else if (file.getName().toLowerCase(java.util.Locale.ENGLISH).endsWith(".yml")) {
            Config config = this.loadConf(file, false);
            if (config != null) {
               loadedCount++;
               loaded.put(file.getName().substring(0, file.getName().length() - 4), config);
            }
         } else {
            SendMessage.logDebugMessage("Skipping non-config file " + file.getName());
         }
      }

      shops.clear();
      shops.putAll(loaded);
      SendMessage.infoMessage(Lang.LOADED_SHOP_CONFIGURATIONS.get().replace("%total%", String.valueOf(loadedCount)));
   }

   /**
    * Recursively loads YAML files up to three directory levels deep, keying each by file name
    * (without the {@code .yml} suffix).
    */
   private Map<String, Config> loadFromDir(File directory, boolean commentPreserving, int depth) throws ConfigLoadException {
      HashMap<String, Config> loadedConfigs = new HashMap<>();
      File[] files = directory.listFiles();
      if (files == null) {
         throw new ConfigLoadException("Cannot list configuration directory " + directory.getPath());
      }

      for (File configFile : files) {
         if (configFile.isDirectory() && depth <= 2) {
            loadedConfigs.putAll(this.loadFromDir(configFile, commentPreserving, depth + 1));
            continue;
         }

         if (configFile.getName().toLowerCase(java.util.Locale.ENGLISH).endsWith(".yml")) {
            Config config = this.loadConf(configFile, commentPreserving);
            if (config != null) {
               loadedConfigs.put(configFile.getName().substring(0, configFile.getName().length() - 4), config);
            }
         } else {
            SendMessage.logDebugMessage("Skipping non-config file " + configFile.getName());
         }
      }

      return loadedConfigs;
   }

   /**
    * Reconciles section and shop configs: creates the missing counterpart, removes orphans and
    * rejects disabled sections, then publishes the final section list back to the plugin.
    */
   public void validate() {
      SendMessage.infoMessage(Lang.UPDATING_SHOP_SETTINGS.get());
      ArrayList<String> shopIds = new ArrayList<>(getShops());
      ArrayList<String> sectionIds = new ArrayList<>(getSections());
      Set<String> displayOnlySectionIds = sectionIds.stream().filter(sectionId -> sections.get(sectionId).getBoolean("display-item")).collect(Collectors.toSet());
      if (!displayOnlySectionIds.isEmpty()) {
         sectionIds.removeAll(displayOnlySectionIds);
         shopIds.removeAll(displayOnlySectionIds);
      }

      if (shopIds.size() != sectionIds.size()) {
         if (shopIds.size() < sectionIds.size()) {
            for (String sectionId : sectionIds) {
               if (!shopIds.contains(sectionId)) {
                  SendMessage.warnMessage(Lang.CREATING_NEW_SHOP_CONFIG.get().replace("%section%", sectionId));
                  Config config = this.createShopConfig(sectionId);
                  if (config != null) {
                     config.set("pages.page1.items.example-item", this.getExampleItem(sectionId));
                     saveShop(sectionId);
                     shopIds.add(sectionId);
                     shops.put(sectionId, config);
                  }
               }
            }
         } else {
            for (String sectionId : shopIds) {
               if (!sectionIds.contains(sectionId)) {
                  SendMessage.warnMessage(Lang.CREATING_NEW_SECTION_CONFIG.get().replace("%section%", sectionId));
                  Config config = this.createSectionConfig(sectionId);
                  if (config == null) {
                     return;
                  }

                  this.getExampleShop(sectionId).forEach(config::set);
                  saveSection(sectionId);
                  sectionIds.add(sectionId);
                  sections.put(sectionId, config);
                  this.plugin.getSectionTitles().put(sectionId, SendMessage.fromConfig("&a" + sectionId));
               }
            }
         }
      }

      for (String sectionId : new ArrayList<>(sectionIds)) {
         if (!shopIds.contains(sectionId)) {
            String unmatchedShopId = shopIds.stream().filter(candidateShopId -> !sectionIds.contains(candidateShopId)).findFirst().orElse(null);
            if (unmatchedShopId != null) {
               shops.remove(unmatchedShopId);
            }

            sectionIds.remove(sectionId);
            sections.remove(sectionId);
            SendMessage.errorMessage("Failed to match section file with shop file " + sectionId + ".yml");
            SendMessage.errorMessage(
               "Both files inside the /shops/ and /sections/ directory should have the same naming schema for this shop category, skipping..."
            );
         }
      }

      ArrayList disabledSectionIds = new ArrayList();

      for (String sectionId : sectionIds) {
         if (!sections.get(sectionId).getBoolean("enable", true)) {
            disabledSectionIds.add(sectionId);
         }
      }

      sectionIds.removeAll(disabledSectionIds);
      sectionIds.addAll(displayOnlySectionIds);
      this.plugin.setShopSections(sectionIds);
   }

   private Map<String, Object> getExampleShop(String shopId) {
      HashMap map = new HashMap();
      map.put("enable", true);
      map.put("slot", 0);
      map.put("display-item", false);
      map.put("hidden", false);
      map.put("title", "&c&lExample section");
      map.put("fill-item.material", "AIR");
      map.put("nav-bar.mode", "INHERIT");
      map.put("item.material", "BEACON");
      map.put("item.displayname", "&a" + shopId);
      map.put("item.enchantment-glint", false);
      map.put(
         "item.lore",
         Arrays.asList(
            "&4This example section was automatically added",
            "&4because the shops config still exists,",
            "&4but there was no sections config found",
            "&4for section &c'" + shopId + "'.",
            "&fThis is a commun mistake while removing shops,",
            "&fmake sure both section and shop config files are removed."
         )
      );
      return map;
   }

   private Map<String, Object> getExampleItem(String itemId) {
      HashMap map = new HashMap();
      map.put("material", "STICK");
      map.put("name", "&c&lPower stick v2");
      map.put("displayname", "&c&lExample power stick");
      map.put("buy", 1234);
      map.put("sell", 123);
      map.put("lore", Arrays.asList("&4This example item", "&4was added to shop", "&4because the shops.yml config", "&4did not contain section &c" + itemId));
      map.put(
         "enchantments",
         Arrays.asList(
            "KNOCKBACK:2", "SHARPNESS:5", "FIRE_ASPECT:5", "BANE_OF_ARTHROPODS:5", "SMITE:5", "UNBREAKING:3", "LOOTING:5", "MENDING", "SWEEPING_EDGE:3"
         )
      );
      map.put("slot", 5);
      map.put("stack-size", 2);
      map.put("stock-limit-global", 500);
      map.put("auto-restock-global", "12h 30m");
      map.put("hidePricingLore", true);
      map.put("NBTData", "{HideFlags:1}");
      return map;
   }

   /** Loads one YAML file, optionally wrapping it so comments and defaults survive saves. */
   private Config loadConf(File file, boolean commentPreserving) {
      if (!file.exists() && !commentPreserving) {
         if (badYaml != null && badYaml.equals(file.getName())) {
            badYaml = null;
         }

         return null;
      }

      try {
         if (badYaml != null && badYaml.equals(file.getName())) {
            badYaml = null;
         }

         return (Config)(commentPreserving ? new CommentedConfig(this.plugin, file, this.plugin.getResource(file.getName())) : new Config(file));
      } catch (ConfigLoadException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = file.getName();
         return null;
      }
   }

   /** Extracts every Jar entry under {@code resourcePath} into the plugin data folder. */
   public void saveResources(File file, String resourcePath) throws ConfigSaveException {
      try {
         JarFile jarFile = new JarFile(OnyxShop.class.getProtectionDomain().getCodeSource().getLocation().toURI().getPath());
         Enumeration enumeration = jarFile.entries();

         while (enumeration.hasMoreElements()) {
            JarEntry jarEntry = (JarEntry)enumeration.nextElement();
            if (jarEntry.getName().startsWith(resourcePath) && !jarEntry.getName().endsWith("/")) {
               this.plugin.saveResource(jarEntry.getName(), false);
            }
         }
      } catch (URISyntaxException | IOException exception) {
         throw new ConfigSaveException(
            "A unknown IOE exception occurred while saving the default "
               + resourcePath
               + " folder at "
               + file.getAbsolutePath()
               + ":\n"
               + this.stackTraceToString(exception)
         );
      }
   }

   private void createExampleShop() {
      if (!new File(this.plugin.getDataFolder(), "ExampleShop.yml").exists()) {
         this.plugin.saveResource("ExampleShop.yml", false);
      }
   }

   private void createExampleSection() {
      if (!new File(this.plugin.getDataFolder(), "ExampleSection.yml").exists()) {
         this.plugin.saveResource("ExampleSection.yml", false);
      }
   }

   private String stackTraceToString(Exception exception) {
      StringWriter stringWriter = new StringWriter();
      PrintWriter printWriter = new PrintWriter(stringWriter);
      exception.printStackTrace(printWriter);
      return stringWriter.toString();
   }

   /** Handle to one of the three config scopes, resolving the right file, config and save call. */
   public static final class CFile {
      public final ConfigManager.CFile.Type type;
      final String name;

      public CFile(ConfigManager.CFile.Type fileType, String fileName) {
         this.type = fileType;
         this.name = fileName;
      }

      public String getName() {
         switch (this.type) {
            case CONFIG:
            default:
               return this.name + ".yml";
            case SECTION:
               return "sections/" + this.name + ".yml";
            case SHOP:
               return "shops/" + this.name + ".yml";
         }
      }

      public Config get() {
         switch (this.type) {
            case CONFIG:
               return ConfigManager.getConfig();
            case SECTION:
               return ConfigManager.getSection(this.name);
            case SHOP:
               return ConfigManager.getShop(this.name);
            default:
               return null;
         }
      }

      public void save() {
         switch (this.type) {
            case SHOP:
               ConfigManager.saveShop(this.name);
               break;
            case SECTION:
               ConfigManager.saveSection(this.name);
               break;
            case CONFIG:
               ConfigManager.saveConfig();
               break;
         }
      }

      @Override
      public boolean equals(Object other) {
         if (this == other) {
            return true;
         } else if (!(other instanceof ConfigManager.CFile)) {
            return false;
         } else {
            ConfigManager.CFile cFile = (ConfigManager.CFile)other;
            return this.type.equals(cFile.type) && this.name.equals(cFile.name);
         }
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.type, this.name);
      }

      /** Config scope: the root config or one section/shop file. */
      public static enum Type {
         CONFIG,
         SECTION,
         SHOP;

         private Type() {
         }
      }
   }
}
