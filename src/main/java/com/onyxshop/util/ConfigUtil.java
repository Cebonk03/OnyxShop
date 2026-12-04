package com.onyxshop.util;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import org.bukkit.configuration.MemorySection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.yaml.snakeyaml.Yaml;

/**
 * Yaml persistence helpers: copying configs into {@code backups/} and saving a
 * {@link FileConfiguration} while preserving the comments and key order of the
 * file already on disk.
 *
 * <p>All work is blocking file I/O and must run off the main thread when the
 * server is live. Instances carry no state; every method is static.</p>
 */
public class ConfigUtil {
   public ConfigUtil() {
   }

   /**
    * Backs up a file located relative to the plugin data folder.
    *
    * @param fileName file name relative to {@code plugins/OnyxShop/}
    * @param skipIfExists when true, do nothing if a backup of the same name
    *     already exists; otherwise a numeric suffix is appended
    */
   public static void createBackup(String fileName, boolean skipIfExists) {
      createBackup(Paths.get(OnyxShop.getInstance().getDataFolder().toURI().getPath(), fileName), skipIfExists);
   }

   public static void createBackup(Path path) {
      createBackup(path, false);
   }

   /**
    * Copies {@code path} into {@code backups/} with a timestamped name
    * ({@code <base> yyyy-MM-dd HH-mm-ss[ n].yml}). Failures to create the backup
    * directory or copy a file are logged, not thrown.
    *
    * @param skipIfExists when true, an existing target aborts silently instead
    *     of falling back to a counter suffix
    */
   public static void createBackup(Path path, boolean skipIfExists) {
      String fileName = path.getFileName().toString();
      DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");
      LocalDateTime localDateTime = LocalDateTime.now();
      Path backupDir = Paths.get(OnyxShop.getInstance().getDataFolder() + "/backups/");
      if (!Files.exists(backupDir) || !Files.isDirectory(backupDir)) {
         try {
            Files.createDirectory(backupDir);
         } catch (FileAlreadyExistsException exception) {
         } catch (IOException exception) {
            exception.printStackTrace();
         }
      }

      try {
         try {
            Files.copy(path, Paths.get(backupDir.toString(), fileName.split("\\.")[0] + " " + dateTimeFormatter.format(localDateTime) + ".yml"));
            SendMessage.infoMessage(Lang.CREATING_BACKUP.get().replace("%fileName%", fileName));
         } catch (FileAlreadyExistsException exception) {
            if (skipIfExists) {
               return;
            }

            int suffixCounter = 1;
            String baseName = fileName.split("\\.")[0] + " " + dateTimeFormatter.format(localDateTime);
            String extension = fileName.split("\\.")[1];
            String backupName = baseName + " " + suffixCounter + "." + extension;

            while (new File(backupDir.toString(), backupName).exists()) {
               suffixCounter++;
               backupName = baseName + " " + suffixCounter + "." + extension;
            }

            Files.copy(path, Paths.get(backupDir.toString(), backupName));
         }
      } catch (Exception exception) {
         exception.printStackTrace();
      }
   }

   /**
    * Ensures {@code config.yml} exists and merges the keys of the shipped
    * resource version over the on-disk values, then reloads the plugin config.
    * An unreadable config is marked through {@link ConfigManager#badYaml} and
    * reported in chat instead of being replaced.
    *
    * @return true when the config is usable, false when it could not be read
    */
   public static boolean loadConfig() {
      if (new File(OnyxShop.getInstance().getDataFolder(), "config.yml").exists()) {
         try {
            YamlConfiguration config = OnyxShop.getInstance()
               .loadConfiguration(new File(OnyxShop.getInstance().getDataFolder(), "config.yml"), "config.yml");
            if (config == null) {
               return false;
            }

            BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(OnyxShop.getInstance().getResource("config.yml"), StandardCharsets.UTF_8));
            List<String> defaultLines = bufferedReader.lines().collect(Collectors.toList());
            bufferedReader.close();
            StringBuilder builder = new StringBuilder();

            for (String line : defaultLines) {
               builder.append(line).append("\n");
            }

            Files.write(
               Paths.get(OnyxShop.getInstance().getDataFolder() + "/config.yml"),
               builder.toString().getBytes(),
               StandardOpenOption.WRITE,
               StandardOpenOption.TRUNCATE_EXISTING
            );
            File file = new File(OnyxShop.getInstance().getDataFolder(), "config.yml");
            YamlConfiguration mergedConfig = OnyxShop.getInstance().loadConfiguration(file, "config.yml");

            for (String key : config.getKeys(false)) {
               mergedConfig.set(key, config.get(key));
            }

            save(mergedConfig, file);
            OnyxShop.getInstance().reloadConfig();
            if (ConfigManager.badYaml != null && ConfigManager.badYaml.equals("config.yml")) {
               ConfigManager.badYaml = null;
            }
         } catch (IOException exception) {
            SendMessage.errorMessage(
               "Cannot read config.yml config because it is mis-configured, use a online Yaml parser with the error underneath here to find out the cause of the problem and to solve it. If you cannot find the cause yourself, join our discord support server that can be found at a plugin page of OnyxShop."
            );
            exception.printStackTrace();
            ConfigManager.badYaml = "config.yml";
            return false;
         }
      } else {
         OnyxShop.getInstance().saveDefaultConfig();
      }

      return true;
   }

   /**
    * Writes {@code fileConfiguration} to {@code file} key by key, re-attaching
    * the comments parsed from the file's previous contents. A null
    * configuration only emits an error message.
    */
   public static void save(FileConfiguration fileConfiguration, File file) {
      if (fileConfiguration == null) {
         SendMessage.errorMessage(Lang.COULD_NOT_SAVE_CONFIG.get().replace("%fileName%", file.getName()));
      } else {
         try {
            BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
            Map comments = getComments(bufferedReader.lines().collect(Collectors.toList()));
            bufferedReader.close();
            BufferedWriter bufferedWriter = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8));

            for (String keyPath : fileConfiguration.getKeys(true)) {
               String[] keyParts = keyPath.split("\\.");
               String leafKey = keyParts[keyParts.length - 1];
               String comment = (String)comments.remove(keyPath);
               StringBuilder builder = new StringBuilder();
               int depth = keyParts.length - 1;
               appendPrefixSpaces(builder, depth);
               String indentPrefix = builder.toString();
               if (comment != null) {
                  bufferedWriter.write(comment);
               }

               Object configValue = fileConfiguration.get(keyPath);
               if (configValue instanceof ConfigurationSerializable) {
                  bufferedWriter.write(indentPrefix + leafKey + ": " + new Yaml().dump(((ConfigurationSerializable)configValue).serialize()));
               } else if (!(configValue instanceof String) && !(configValue instanceof Character)) {
                  if (configValue instanceof List) {
                     bufferedWriter.write(getListAsString((List)configValue, leafKey, indentPrefix));
                  } else if (configValue instanceof MemorySection) {
                     bufferedWriter.write(indentPrefix + leafKey + ":\n");
                  } else {
                     bufferedWriter.write(indentPrefix + leafKey + ": " + new Yaml().dump(configValue));
                  }
               } else {
                  if (configValue instanceof String) {
                     String rawString = (String)configValue;
                     configValue = rawString.replace("\n", "\\n");
                  }

                  bufferedWriter.write(indentPrefix + leafKey + ": " + new Yaml().dump(configValue).replace("\n ", ""));
               }
            }

            String trailingComment = (String)comments.get(null);
            if (trailingComment != null) {
               bufferedWriter.write(trailingComment);
            }

            bufferedWriter.close();
         } catch (IOException exception) {
            SendMessage.errorMessage(Lang.COULD_NOT_SAVE_CONFIG.get().replace("%fileName%", file.getName()));
            exception.printStackTrace();
         }
      }
   }

   /**
    * Rebuilds the comment blocks of a yaml file and keys them by their dotted
    * configuration path. Comments preceding the first key are stored under a
    * null key.
    */
   private static Map<String, String> getComments(List<String> lines) {
      HashMap commentsByPath = new HashMap();
      StringBuilder pendingComment = new StringBuilder();
      StringBuilder keyBuilder = new StringBuilder();
      int indentLevel = 0;

      for (String line : lines) {
         if (line == null || !line.trim().startsWith("-")) {
            if (line != null && !line.trim().equals("") && !line.trim().startsWith("#")) {
               indentLevel = setFullKey(keyBuilder, line, indentLevel);
               if (keyBuilder.length() > 0) {
                  commentsByPath.put(keyBuilder.toString(), pendingComment.toString());
                  pendingComment.setLength(0);
               }
            } else {
               pendingComment.append(line).append("\n");
            }
         }
      }

      if (pendingComment.length() > 0) {
         commentsByPath.put(null, pendingComment.toString());
      }

      return commentsByPath;
   }

   /**
    * Updates the dotted path in {@code keyBuilder} for one yaml line according
    * to its indentation, and returns that indentation level.
    */
   private static int setFullKey(StringBuilder keyBuilder, String line, int parentIndent) {
      int indent = countIndents(line);
      String leafKey = line.trim().split(":")[0];
      if (keyBuilder.length() == 0) {
         keyBuilder.append(leafKey);
      } else if (indent == parentIndent) {
         removeLastKey(keyBuilder);
         if (keyBuilder.length() > 0) {
            keyBuilder.append(".");
         }

         keyBuilder.append(leafKey);
      } else if (indent > parentIndent) {
         keyBuilder.append(".").append(leafKey);
      } else {
         int parentsToDrop = parentIndent - indent;

         for (int level = 0; level < parentsToDrop + 1; level++) {
            removeLastKey(keyBuilder);
         }

         if (keyBuilder.length() > 0) {
            keyBuilder.append(".");
         }

         keyBuilder.append(leafKey);
      }

      return indent;
   }

   private static String getListAsString(List entries, String key, String indentPrefix) {
      StringBuilder builder = new StringBuilder(indentPrefix).append(key).append(":");
      if (entries.isEmpty()) {
         builder.append(" []\n");
         return builder.toString();
      } else {
         builder.append("\n");

         for (int elementIndex = 0; elementIndex < entries.size(); elementIndex++) {
            Object entry = entries.get(elementIndex);
            if (entry instanceof String || entry instanceof Character) {
               String elementText = entry.toString();
               if (elementText.contains("\"") || elementText.contains("'")) {
                  elementText = elementText.replace("'", "''");
               }

               builder.append(indentPrefix).append("- '").append(elementText).append("'");
            } else if (entry instanceof List) {
               builder.append(indentPrefix).append("- ").append(new Yaml().dump(entry));
            } else {
               builder.append(indentPrefix).append("- ").append(entry);
            }

            if (elementIndex != entries.size()) {
               builder.append("\n");
            }
         }

         return builder.toString();
      }
   }

   /** Counts leading spaces and converts them to two-space indent levels. */
   private static int countIndents(String line) {
      int indentChars = 0;

      for (char character : line.toCharArray()) {
         if (character != ' ') {
            break;
         }

         indentChars++;
      }

      return indentChars / 2;
   }

   /** Removes the last dotted segment from {@code builder}, or clears it. */
   private static void removeLastKey(StringBuilder builder) {
      String path = builder.toString();
      String[] segments = path.split("\\.");
      if (segments.length == 1) {
         builder.setLength(0);
      } else {
         path = path.substring(0, path.length() - segments[segments.length - 1].length() - 1);
         builder.setLength(path.length());
      }
   }

   private static String getPrefixSpaces(int depth) {
      StringBuilder builder = new StringBuilder();

      for (int level = 0; level < depth; level++) {
         builder.append("  ");
      }

      return builder.toString();
   }

   private static void appendPrefixSpaces(StringBuilder builder, int depth) {
      builder.append(getPrefixSpaces(depth));
   }
}
