package com.onyxshop.files.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Guards the comment-preserving writer for the only shipped list-of-maps: {@code spawners.break-tools}.
 * Rendering a map element with {@code Map.toString()} emits {@code {material=...}}, which is not YAML;
 * the written text must still parse and keep every entry.
 */
class CommentedConfigListWriteTest {
   @Test
   void listOfMapsIsWrittenAsValidYaml() {
      File modules = Paths.get("src/main/resources/modules.yml").toFile();
      List<Map<?, ?>> tools = YamlConfiguration.loadConfiguration(modules).getMapList("spawners.break-tools");
      assertEquals(3, tools.size(), "the shipped default must keep its three break tools");

      String yamlText = "spawners:\n" + CommentedConfig.getListAsString(tools, "break-tools", "  ");
      Map<?, ?> parsed = new Yaml().load(yamlText);
      List<Map<?, ?>> reparsed = (List<Map<?, ?>>)((Map<?, ?>)parsed.get("spawners")).get("break-tools");

      assertEquals(tools, reparsed, "writing and re-reading the break-tool list must preserve every entry");
      assertEquals("DIAMOND_PICKAXE", reparsed.get(0).get("material"));
      assertEquals(Collections.singletonList("SILK_TOUCH"), reparsed.get(0).get("enchantments"));
   }
}
