package com.onyxshop.files.config;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.util.exceptions.ConfigLoadException;
import com.onyxshop.util.exceptions.ConfigSaveException;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.MemorySection;
import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.yaml.snakeyaml.Yaml;

/**
 * {@link Config} subclass that preserves YAML comments and default keys across saves. It parses
 * comments out of the packaged resource and re-emits them line by line, using indentation depth
 * to rebuild nested keys; a save may trigger a reload when defaults had to be merged in.
 */
public class CommentedConfig extends Config {
   /**
    * Roots whose nested keys are re-emitted from the packaged defaults. Anything not listed here
    * keeps the nested keys present in the user's own file, so optional entries such as
    * {@code storage.mysql.use-ssl} or a transaction item's {@code commands}/{@code bedrock-texture}
    * survive a save.
    */
   private final Set<String> specialKeys = new HashSet<>(
      Arrays.asList("lore", "dynamic-pricing", "back-button", "click-mappings", "sounds", "placeholders")
   );
   private final Map<String, String> comments;
   private boolean reload = false;

   public CommentedConfig(OnyxShop plugin, File file, InputStream inputStream) throws ConfigLoadException {
      super(file);
      Object commentMap = new HashMap();

      try {
         BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
         commentMap = this.getComments(bufferedReader.lines().collect(Collectors.toList()));
         bufferedReader.close();
      } catch (FileNotFoundException exception) {
      } catch (IOException exception) {
         throw new ConfigLoadException("A unknown IOE Exception occurred while loading " + file.getName() + "\n" + this.stackTraceToString(exception));
      }

      this.comments = (Map<String, String>)commentMap;
      this.setDef(plugin.loadConfiguration(new BufferedReader(new InputStreamReader(plugin.getResource(file.getName()), StandardCharsets.UTF_8)), file.getName()));
   }

   /** Flattens all loaded and default keys into dotted paths, merging missing defaults. */
   private Set<String> getKeys() {
      LinkedHashSet knownKeys = new LinkedHashSet();
      Set keys = this.getKeys(false);
      keys.removeAll(knownKeys);

      for (String key : this.defaults.getKeys(false)) {
         knownKeys.add(key);
         Object nodeValue = this.get(key);
         if (nodeValue instanceof MemorySection) {
            for (String sectionId : (this.specialKeys.contains(key) ? this.getDef() : this).getConfigurationSection(key).getKeys(true)) {
               knownKeys.add(key + "." + sectionId);
            }
         } else if (nodeValue == null) {
            ConfigurationSection section = this.getDef().getConfigurationSection(key);
            if (section != null) {
               section.getKeys(true).forEach(childKey -> knownKeys.add(key + "." + childKey));
            }

            this.reload = true;
         }
      }

      knownKeys.addAll(keys);
      return knownKeys;
   }

   /** Writes the config back with its original comments, then reloads if defaults were merged. */
   @Override
   public void save() throws ConfigSaveException {
      try {
         File file = new File(this.getFilePath().toString() + ".tmp");
         BufferedWriter bufferedWriter = new BufferedWriter(new OutputStreamWriter(Files.newOutputStream(file.toPath()), StandardCharsets.UTF_8));
         Yaml yaml = new Yaml();

         for (String keyPath : this.getKeys()) {
            String[] segments = keyPath.split("\\.");
            String leafKey = segments[segments.length - 1];
            String comment = this.comments.get(keyPath);
            StringBuilder builder = new StringBuilder();
            int indentLevel = segments.length - 1;
            this.appendPrefixSpaces(builder, indentLevel);
            String indent = builder.toString();
            if (comment != null) {
               bufferedWriter.write(comment);
            }

            Object nodeValue = this.get(keyPath, this.getDef().get(keyPath));
            if (nodeValue instanceof ConfigurationSerializable) {
               bufferedWriter.write(indent + leafKey + ": " + yaml.dump(((ConfigurationSerializable)nodeValue).serialize()));
            } else if (!(nodeValue instanceof String) && !(nodeValue instanceof Character)) {
               if (nodeValue instanceof List) {
                  bufferedWriter.write(getListAsString((List)nodeValue, leafKey, indent));
               } else if (nodeValue instanceof MemorySection) {
                  bufferedWriter.write(indent + leafKey + ":\n");
               } else {
                  bufferedWriter.write(indent + leafKey + ": " + yaml.dump(nodeValue));
               }
            } else if (nodeValue instanceof String && ((String)nodeValue).contains("\n")) {
               bufferedWriter.write(indent + leafKey + ": \"" + ((String)nodeValue).replace("\n", "\\n") + "\"\n");
            } else {
               String dumpedValue = yaml.dump(nodeValue);
               if (!dumpedValue.startsWith("|")) {
                  bufferedWriter.write(indent + leafKey + ": " + dumpedValue);
               } else {
                  String[] dumpLines = dumpedValue.substring(0, dumpedValue.length() - 1).split("\n");
                  bufferedWriter.write(indent + leafKey + ": " + dumpLines[0] + "\n");

                  for (int lineIndex = 1; lineIndex < dumpLines.length; lineIndex++) {
                     bufferedWriter.write(indent + "  " + dumpLines[lineIndex] + "\n");
                  }
               }
            }
         }

         String keyPath = this.comments.get(null);
         if (keyPath != null) {
            bufferedWriter.write(keyPath);
         }

         bufferedWriter.close();
         Files.move(
            file.toPath(),
            this.getFilePath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            java.nio.file.StandardCopyOption.ATOMIC_MOVE
         );
         if (this.reload) {
            this.reload = false;
            this.reload();
         }
      } catch (IOException | ConfigLoadException exception) {
         throw new ConfigSaveException(
            Lang.COULD_NOT_SAVE_CONFIG.get().replace("%fileName%", this.getFilePath().getFileName().toString()) + "\n" + this.stackTraceToString(exception)
         );
      }
   }

   private String stackTraceToString(Exception exception) {
      StringWriter stringWriter = new StringWriter();
      PrintWriter printWriter = new PrintWriter(stringWriter);
      exception.printStackTrace(printWriter);
      return stringWriter.toString();
   }

   /** Maps each dotted key to the comment block that precedes it; the {@code null} key holds the footer. */
   private Map<String, String> getComments(List<String> lines) {
      HashMap commentsByKey = new HashMap();
      StringBuilder builder = new StringBuilder();
      StringBuilder keyBuilder = new StringBuilder();
      int depth = 0;

      for (String line : lines) {
         if (line == null || !line.trim().startsWith("-")) {
            if (line != null && !line.trim().equals("") && !line.trim().startsWith("#")) {
               depth = this.setFullKey(keyBuilder, line, depth);
               if (keyBuilder.length() > 0) {
                  commentsByKey.put(keyBuilder.toString(), builder.toString());
                  builder.setLength(0);
               }
            } else {
               builder.append(line).append("\n");
            }
         }
      }

      if (builder.length() > 0) {
         commentsByKey.put(null, builder.toString());
      }

      return commentsByKey;
   }

   /** Renders a YAML list without losing readable quoting/indentation. */
   static String getListAsString(List elements, String key, String indent) {
      StringBuilder builder = new StringBuilder(indent).append(key).append(":");
      if (elements.isEmpty()) {
         builder.append(" []\n");
         return builder.toString();
      } else {
         builder.append("\n");

         for (int size = 0; size < elements.size(); size++) {
            Object elementValue = elements.get(size);
            if (elementValue instanceof String || elementValue instanceof Character) {
               String element = elementValue.toString();
               if (element.contains("\"") || element.contains("'")) {
                  element = element.replace("'", "''");
               }

               builder.append(indent).append("- '").append(element).append("'");
            } else if (elementValue instanceof List) {
               builder.append(indent).append("- ").append(new Yaml().dump(elementValue));
            } else if (elementValue instanceof Map) {
               String dumped = new Yaml().dump(elementValue);
               String[] dumpedLines = dumped.substring(0, dumped.length() - 1).split("\n");
               builder.append(indent).append("- ").append(dumpedLines[0]);

               for (int lineIndex = 1; lineIndex < dumpedLines.length; lineIndex++) {
                  builder.append("\n").append(indent).append("  ").append(dumpedLines[lineIndex]);
               }
            } else {
               builder.append(indent).append("- ").append(elementValue);
            }

            if (size != elements.size()) {
               builder.append("\n");
            }
         }

         return builder.toString();
      }
   }

   /** Appends {@code key} to the dotted path, using the indentation depth to backtrack. */
   private int setFullKey(StringBuilder builder, String key, int depth) {
      int indentWidth = this.countIndents(key);
      String bareKey = key.trim().split(":")[0];
      if (builder.length() == 0) {
         builder.append(bareKey);
      } else if (indentWidth == depth) {
         this.removeLastKey(builder);
         if (builder.length() > 0) {
            builder.append(".");
         }

         builder.append(bareKey);
      } else if (indentWidth > depth) {
         builder.append(".").append(bareKey);
      } else {
         int levelsUp = depth - indentWidth;

         for (int index = 0; index < levelsUp + 1; index++) {
            this.removeLastKey(builder);
         }

         if (builder.length() > 0) {
            builder.append(".");
         }

         builder.append(bareKey);
      }

      return indentWidth;
   }

   private int countIndents(String line) {
      int indentWidth = 0;

      for (char character : line.toCharArray()) {
         if (character != ' ') {
            break;
         }

         indentWidth++;
      }

      return indentWidth / 2;
   }

   private void removeLastKey(StringBuilder builder) {
      String path = builder.toString();
      String[] segments = path.split("\\.");
      if (segments.length == 1) {
         builder.setLength(0);
      } else {
         path = path.substring(0, path.length() - segments[segments.length - 1].length() - 1);
         builder.setLength(path.length());
      }
   }

   private String getPrefixSpaces(int depth) {
      StringBuilder builder = new StringBuilder();

      for (int level = 0; level < depth; level++) {
         builder.append("  ");
      }

      return builder.toString();
   }

   private void appendPrefixSpaces(StringBuilder builder, int depth) {
      builder.append(this.getPrefixSpaces(depth));
   }

   /** Holds the packaged default configuration for comment-preserving saves. */
   private final class ConfigurationDefaults {
      public Configuration defaults;

      public ConfigurationDefaults(Configuration configuration) {
         this.defaults = configuration;
      }
   }
}
