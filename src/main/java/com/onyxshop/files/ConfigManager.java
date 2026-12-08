package com.onyxshop.files;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.util.ArrayList;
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
 * Owns {@code config.yml}, {@code modules.yml}, {@code integrations.yml}, {@code gui.yml} and the
 * shop YAML tree under {@code shops/}. Files are read into memory once and served as {@link Config}
 * handles; writes go through the {@code save*} methods so the in-memory copy stays in sync. Mutations
 * and reloads happen on the server thread, while the transaction-cleanup ticker calls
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
   private static Config gui;
   private static Config modules;
   private static Config integrations;
   private final File shopsFolder;
   /** Pre-merge split-install tree; only probed for the one-time "legacy sections" warning. */
   private final File legacySectionsFolder;
   private static final Map<String, Config> shops = new HashMap<>();

   public ConfigManager(OnyxShop plugin) {
      this.plugin = plugin;
      this.shopsFolder = new File(this.plugin.getDataFolder() + "/shops/");
      this.legacySectionsFolder = new File(this.plugin.getDataFolder() + "/sections/");
   }

   public static Config getConfig() {
      return config;
   }

   public static Config getGui() {
      return gui;
   }

   public static Config getModules() {
      return modules;
   }

   public static Config getIntegrations() {
      return integrations;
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

   /** Saves and reloads gui.yml; on failure records it in {@link #badYaml}. */
   public static void saveGui() {
      try {
         gui.save();
         gui.reload();
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = "gui.yml";
      }
   }

   /** Saves and reloads modules.yml; on failure records it in {@link #badYaml}. */
   public static void saveModules() {
      try {
         modules.save();
         modules.reload();
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = "modules.yml";
      }
   }

   /** Saves and reloads integrations.yml; on failure records it in {@link #badYaml}. */
   public static void saveIntegrations() {
      try {
         integrations.save();
         integrations.reload();
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = "integrations.yml";
      }
   }

   public ShopType getShopType(String shopId) {
      Config config = shops.get(shopId);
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

   public static String getBadYaml() {
      return badYaml;
   }

   public boolean init() {
      if (badYaml == null) {
         config.setDef(YamlConfiguration.loadConfiguration(new InputStreamReader(this.plugin.getResource("config.yml"))));
         gui.setDef(YamlConfiguration.loadConfiguration(new InputStreamReader(this.plugin.getResource("gui.yml"))));
         modules.setDef(YamlConfiguration.loadConfiguration(new InputStreamReader(this.plugin.getResource("modules.yml"))));
         integrations.setDef(YamlConfiguration.loadConfiguration(new InputStreamReader(this.plugin.getResource("integrations.yml"))));
      }

      try {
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

         clearBadYaml("config.yml", config);
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = "config.yml";
         return false;
      }

      try {
         if (gui != null) {
            File file = gui.getFilePath().toFile();
            if (!file.exists()) {
               this.plugin.saveResource(file.getName(), false);
               gui.reload();
            } else {
               gui.reload();
               gui.save();
            }
         } else {
            this.loadGui();
         }

         clearBadYaml("gui.yml", gui);
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = "gui.yml";
         return false;
      }

      try {
         if (modules != null) {
            File file = modules.getFilePath().toFile();
            if (!file.exists()) {
               this.plugin.saveResource(file.getName(), false);
               modules.reload();
            } else {
               modules.reload();
               modules.save();
            }
         } else {
            this.loadModules();
         }

         clearBadYaml("modules.yml", modules);
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = "modules.yml";
         return false;
      }

      try {
         if (integrations != null) {
            File file = integrations.getFilePath().toFile();
            if (!file.exists()) {
               this.plugin.saveResource(file.getName(), false);
               integrations.reload();
            } else {
               integrations.reload();
               integrations.save();
            }
         } else {
            this.loadIntegrations();
         }

         clearBadYaml("integrations.yml", integrations);
      } catch (ConfigLoadException | ConfigSaveException exception) {
         SendMessage.errorMessage(exception.getMessage());
         badYaml = "integrations.yml";
         return false;
      }

      try {
         this.loadShops();
         return true;
      } catch (ConfigSaveException | ConfigLoadException exception) {
         SendMessage.errorMessage(exception.getMessage());
         return false;
      }
   }

   /**
    * Clears a failure latch only when the file ended up with a live handle. A load that failed
    * inside {@link #loadRootFile(String)} returns {@code null}; clearing the latch there would let
    * the reload path fall through to the "settings loaded" branch and dereference that null handle.
    */
   private static void clearBadYaml(String fileName, Config loaded) {
      if (loaded != null && fileName.equals(badYaml)) {
         badYaml = null;
      }
   }

   /** Creates {@code config.yml} from the packaged default when missing, then loads and saves it. */
   public void loadConfig() {
      boolean createdDefaultFile = !new File(this.plugin.getDataFolder(), "config.yml").exists();
      config = this.loadRootFile("config.yml");
      if (config != null && createdDefaultFile) {
         this.initIgnoredTags();
      }
   }

   /** Creates {@code gui.yml} from the packaged default when missing, then loads and saves it. */
   public void loadGui() {
      gui = this.loadRootFile("gui.yml");
      if (gui != null) {
         this.warnIfGuiKeysRemainInConfig();
      }
   }

   /** Creates {@code modules.yml} from the packaged default when missing, then loads and saves it. */
   public void loadModules() {
      modules = this.loadRootFile("modules.yml");
   }

   /** Creates {@code integrations.yml} from the packaged default when missing, then loads and saves it. */
   public void loadIntegrations() {
      integrations = this.loadRootFile("integrations.yml");
   }

   /**
    * Copies one root YAML out of the jar when absent, then loads it and rewrites it with defaults
    * applied. Returns {@code null} when the file could not be read or written, leaving
    * {@link #badYaml} naming it so every caller keeps the degraded mode.
    */
   private Config loadRootFile(String fileName) {
      File file = new File(this.plugin.getDataFolder(), fileName);
      if (!file.exists()) {
         this.plugin.saveResource(fileName, false);
      }

      Config loaded = this.loadConf(file, true);
      if (loaded != null) {
         try {
            loaded.reload();
            loaded.save();
         } catch (ConfigLoadException | ConfigSaveException exception) {
            SendMessage.errorMessage(exception.getMessage());
            badYaml = fileName;
            return null;
         }
      }

      return loaded;
   }

   /**
    * Pre-GUI-split installs carried the presentation keys in {@code config.yml}; those copies are no
    * longer read. Report them once so admins know their old values were replaced by gui.yml defaults.
    */
   private void warnIfGuiKeysRemainInConfig() {
      if (config == null) {
         return;
      }

      List<String> staleKeys = new ArrayList<>();
      for (String key : gui.getKeys(false)) {
         if (config.contains(key)) {
            staleKeys.add(key);
         }
      }

      if (!staleKeys.isEmpty()) {
         SendMessage.warnMessage(
            "GUI settings found in config.yml (" + String.join(", ", staleKeys) + "). These are now read from gui.yml only; the config.yml copies are ignored."
         );
      }
   }

   private void initIgnoredTags() {
      if (ServerInfo.supportsComponents()) {
         List ignoredTags = config.getStringList("items.ignored-nbt-tags");

         for (int index = 0; index < ignoredTags.size(); index++) {
            String tag = (String)ignoredTags.get(index);
            ignoredTags.set(index, NBTMaps.getTag(tag, null, "items.ignored-nbt-tags", false));
         }

         config.set("items.ignored-nbt-tags", ignoredTags);
         saveConfig();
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
      this.warnIfLegacySectionsExist();
      SendMessage.infoMessage(Lang.LOADED_SHOP_CONFIGURATIONS.get().replace("%total%", String.valueOf(loadedCount)));
   }

   /**
    * Pre-GUI-split installs kept shop display metadata in {@code sections/<id>.yml}. That tree is no
    * longer read; point admins at the merged layout once instead of silently dropping their settings.
    */
   private void warnIfLegacySectionsExist() {
      if (!this.legacySectionsFolder.isDirectory()) {
         return;
      }

      if (this.containsYaml(this.legacySectionsFolder, 0)) {
         SendMessage.warnMessage(
            "Legacy section configs found in " + this.legacySectionsFolder.getPath()
               + ". Shop display settings (title, slot, item, nav-bar, click-mappings) must now live in shops/<id>.yml; settings still in sections/ are ignored."
         );
      }
   }

   /** Matches the depth of {@link #loadFromDir(File, boolean, int)} so nested legacy trees are found. */
   private boolean containsYaml(File directory, int depth) {
      File[] files = directory.listFiles();
      if (files == null) {
         return false;
      }

      for (File file : files) {
         if (file.isDirectory()) {
            if (depth < 2 && this.containsYaml(file, depth + 1)) {
               return true;
            }
         } else if (file.getName().toLowerCase(java.util.Locale.ENGLISH).endsWith(".yml")) {
            return true;
         }
      }

      return false;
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
    * Rejects disabled shops and publishes the final list of loaded shops to the plugin.
    */
   public void validate() {
      SendMessage.infoMessage(Lang.UPDATING_SHOP_SETTINGS.get());
      ArrayList<String> enabledShopIds = new ArrayList<>();

      for (String shopId : getShops()) {
         if (shops.get(shopId).getBoolean("enable", true)) {
            enabledShopIds.add(shopId);
         }
      }

      this.plugin.setShopSections(enabledShopIds);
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
      if (!new File(this.plugin.getDataFolder(), "example.yml").exists()) {
         this.plugin.saveResource("example.yml", false);
      }
   }

   private String stackTraceToString(Exception exception) {
      StringWriter stringWriter = new StringWriter();
      PrintWriter printWriter = new PrintWriter(stringWriter);
      exception.printStackTrace(printWriter);
      return stringWriter.toString();
   }

   /** Handle to one of the config scopes, resolving the right file, config and save call. */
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
            case GUI:
               return "gui.yml";
            case MODULES:
               return "modules.yml";
            case INTEGRATIONS:
               return "integrations.yml";
            case SHOP:
               return "shops/" + this.name + ".yml";
         }
      }

      public Config get() {
         switch (this.type) {
            case CONFIG:
               return ConfigManager.getConfig();
            case GUI:
               return ConfigManager.getGui();
            case MODULES:
               return ConfigManager.getModules();
            case INTEGRATIONS:
               return ConfigManager.getIntegrations();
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
            case GUI:
               ConfigManager.saveGui();
               break;
            case MODULES:
               ConfigManager.saveModules();
               break;
            case INTEGRATIONS:
               ConfigManager.saveIntegrations();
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

      /** Config scope: a root config file, the gui config or a shop file. */
      public static enum Type {
         CONFIG,
         GUI,
         MODULES,
         INTEGRATIONS,
         SHOP;

         private Type() {
         }
      }
   }
}
