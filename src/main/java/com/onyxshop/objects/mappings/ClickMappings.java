package com.onyxshop.objects.mappings;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Map.Entry;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.inventory.ClickType;

/**
* Mapping from click actions and item types to click types, loaded from config. Instances
* are built during startup and then treated as immutable.
*/
public class ClickMappings {
   private final Map<ClickType, ClickAction> mappings = new HashMap<>();

   public ClickMappings(String sectionPrefix) {
      HashMap<ClickAction, ClickType> map = new HashMap<>();
      ClickAction[] clickAction = new ClickAction[]{ClickAction.BUY, ClickAction.SELL, ClickAction.SELL_ALL, ClickAction.GUI_EDITOR};
      ClickType[] clickType = new ClickType[]{ClickType.LEFT, ClickType.SHIFT_LEFT, ClickType.RIGHT, ClickType.SHIFT_RIGHT, ClickType.UNKNOWN};
      ConfigurationSection section = (sectionPrefix != null ? ConfigManager.getSection(sectionPrefix) : ConfigManager.getConfig()).getConfigurationSection("click-mappings");

      for (String actionName : section.getKeys(false)) {
         ClickAction parsedAction = null;
         ClickType parsedClickType = null;

         try {
            parsedAction = ClickAction.valueOf(actionName);
         } catch (IllegalArgumentException exception) {
            SendMessage.warnMessage(
               Lang.INVALID_CLICK_ACTION.get().replace("%click-action%", actionName).replace("%click-mapping%", actionName + ": " + section.getString(actionName))
            );
            if (sectionPrefix != null) {
               SendMessage.errorSections(sectionPrefix, "click-mappings");
            } else {
               SendMessage.errorItemConfig("click-mappings");
            }
         }

         try {
            String clickTypeName = section.getString(actionName, "NONE");
            if (clickTypeName.equals("NONE")) {
               parsedClickType = ClickType.UNKNOWN;
            } else {
               parsedClickType = ClickType.valueOf(section.getString(actionName, "null"));
               ClickType validatedClickType = parsedClickType;
               if (Arrays.stream(clickType).noneMatch(element -> element == validatedClickType)) {
                  throw new IllegalArgumentException();
               }
            }
         } catch (IllegalArgumentException exception) {
            parsedClickType = null;
            SendMessage.warnMessage(
               Lang.INVALID_CLICK_TYPE
                  .get()
                  .replace("%click-type%", section.getString(actionName, "null"))
                  .replace("%click-mapping%", actionName + ": " + section.getString(actionName))
            );
            if (sectionPrefix != null) {
               SendMessage.errorSections(sectionPrefix, "click-mappings");
            } else {
               SendMessage.errorItemConfig("click-mappings");
            }
         }

         ConfigurationSection defaultMappingsSection = ConfigManager.getConfig().getDef().getConfigurationSection("click-mappings");
         if (parsedClickType == null && parsedAction != null) {
            parsedClickType = ClickType.valueOf(ConfigManager.getConfig().getDef().getString("click-mappings." + parsedAction));
         }

         if (parsedAction == null && parsedClickType != null) {
            for (String defaultActionName : defaultMappingsSection.getKeys(false)) {
               if (defaultMappingsSection.getString(defaultActionName).equals(parsedClickType.name())) {
                  parsedAction = ClickAction.valueOf(defaultActionName);
               }
            }
         }

         map.put(parsedAction, parsedClickType);
      }

      if (!map.containsKey(ClickAction.BUY)) {
         map.put(ClickAction.BUY, Arrays.stream(clickType).filter(element -> !map.containsValue(element)).findFirst().orElse(ClickType.UNKNOWN));
      }

      if (!map.containsKey(ClickAction.SELL)) {
         map.put(ClickAction.SELL, Arrays.stream(clickType).filter(element -> !map.containsValue(element)).findFirst().orElse(ClickType.UNKNOWN));
      }

      if (!map.containsKey(ClickAction.SELL_ALL)) {
         map.put(ClickAction.SELL_ALL, Arrays.stream(clickType).filter(element -> !map.containsValue(element)).findFirst().orElse(ClickType.UNKNOWN));
      }

      if (!map.containsKey(ClickAction.GUI_EDITOR)) {
         map.put(ClickAction.GUI_EDITOR, Arrays.stream(clickType).filter(element -> !map.containsValue(element)).findFirst().orElse(ClickType.UNKNOWN));
      }

      for (Entry<ClickAction, ClickType> entry : new HashSet<>(map.entrySet())) {
         if (entry.getValue() == ClickType.UNKNOWN) {
            map.remove(entry.getKey());
         }
      }

      map.forEach((key, value) -> this.mappings.put(value, key));
   }

   public ClickAction getAction(ClickType clickType) {
      return this.mappings.get(clickType);
   }
}
