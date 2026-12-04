package com.onyxshop.util;

import java.util.Locale;
import java.util.Optional;
import org.bukkit.entity.EntityType;

/**
 * Resolves entity type names from config, tolerating the pre-1.13 names that
 * changed during the flattening.
 */
public class EntityTypes {
   public EntityTypes() {
   }

   public static Optional<EntityType> matchEntityType(String entityName) {
      entityName = entityName.replace(" ", "_").toUpperCase(Locale.ENGLISH);
      if (ServerInfo.supportsComponents()) {
         switch (entityName) {
            case "MUSHROOM_COW":
               entityName = "MOOSHROOM";
               break;
            case "SNOWMAN":
               entityName = "SNOW_GOLEM";
         }
      }

      try {
         return Optional.of(EntityType.valueOf(entityName));
      } catch (IllegalArgumentException exception) {
         return Optional.empty();
      }
   }
}
