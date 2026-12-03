package com.onyxshop.commands.editshop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Guards non-contiguous page ids: the next page must fill the first gap, not overwrite a page. */
class MethodsPageNumberTest {
   @Test
   void choosesFirstFreePageNumber() {
      YamlConfiguration config = new YamlConfiguration();
      config.createSection("pages.page1");
      config.createSection("pages.page3");

      assertEquals(2, Methods.getNextPageNumber(config.getConfigurationSection("pages")));
   }

   @Test
   void startsAtOneAndHandlesMissingPages() {
      YamlConfiguration config = new YamlConfiguration();
      assertEquals(1, Methods.getNextPageNumber(config.getConfigurationSection("pages")));

      config.createSection("pages.page1");
      config.createSection("pages.page2");
      assertEquals(3, Methods.getNextPageNumber(config.getConfigurationSection("pages")));
   }
}
