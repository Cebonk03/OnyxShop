package com.onyxshop.providers.requirements.items;

import java.util.List;
import java.util.regex.Pattern;
import com.onyxshop.files.Lang;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.requirements.RequirementType;
import com.onyxshop.providers.requirements.items.placeholders.PlaceholderDiffers;
import com.onyxshop.providers.requirements.items.placeholders.PlaceholderEquals;
import com.onyxshop.providers.requirements.items.placeholders.PlaceholderLarger;
import com.onyxshop.providers.requirements.items.placeholders.PlaceholderSmaller;
import com.onyxshop.util.exceptions.ItemRequirementLoadException;
import org.bukkit.entity.Player;

/**
 * Base requirement that renders a PlaceholderAPI placeholder. Concrete comparison subclasses live
 * in the {@code placeholders} package; this base only validates and holds the placeholder text.
 */
public class PlaceholderRequirement implements com.onyxshop.providers.requirements.ItemRequirement {
   private final String placeholder;

   public PlaceholderRequirement(String placeholderSpec) throws ItemRequirementLoadException {
      Pattern pattern = Pattern.compile("%([^% ]+)%");
      if (!pattern.matcher(placeholderSpec).find()) {
         throw new ItemRequirementLoadException("Invalid placeholder for " + placeholderSpec + ", should start and end with a percent symbol");
      } else {
         this.placeholder = placeholderSpec;
      }
   }

   public static PlaceholderRequirement initPlaceholderComparison(RequirementType requirementType, String valueSpec, List<String> loreLines, String customMessage) throws ItemRequirementLoadException {
      PlaceholderRequirement.ComparisonOperator comparisonOperator = PlaceholderRequirement.ComparisonOperator.fromType(requirementType, valueSpec);
      if (comparisonOperator == null) {
         throw new ItemRequirementLoadException("Invalid placeholder requirement, cannot determine comparison operator from value '" + valueSpec + "'");
      } else if (!valueSpec.contains(comparisonOperator.symbol)) {
         throw new ItemRequirementLoadException("Invalid format for placeholder comparison, should be %placeholder%" + comparisonOperator.symbol + "<value>");
      } else {
         switch (comparisonOperator) {
            case EQUALS:
               return new PlaceholderEquals(comparisonOperator, valueSpec, loreLines, customMessage);
            case DIFFERS:
               return new PlaceholderDiffers(comparisonOperator, valueSpec, loreLines, customMessage);
            case LARGER:
               return new PlaceholderLarger(comparisonOperator, valueSpec, loreLines, customMessage);
            case SMALLER:
               return new PlaceholderSmaller(comparisonOperator, valueSpec, loreLines, customMessage);
            default:
               throw new ItemRequirementLoadException(Lang.INVALID_ITEM_REQUIREMENT_TYPE.get().replace("%type%", requirementType.name()));
         }
      }
   }

   public String getFormatted(Player player) {
      return PlaceholderAPIHook.translate(player, this.placeholder);
   }

   @Override
   public boolean isMet(Player player) {
      return false;
   }

   @Override
   public String[] getLore(Player player, boolean useFastLore, boolean forcePlainLore) {
      return new String[0];
   }

   @Override
   public void sendNotMetMessage(Player player) {
   }

   /**
    * Comparison operators recognised in placeholder requirement specs.
    */
   public static enum ComparisonOperator {
      EQUALS("=="),
      DIFFERS("!="),
      LARGER(">="),
      SMALLER("<=");

      public String symbol;

      private ComparisonOperator(String symbol) {
         this.symbol = symbol;
      }

      public static PlaceholderRequirement.ComparisonOperator fromType(RequirementType requirementType, String valueSpec) {
         switch (requirementType) {
            case PLACEHOLDER:
               return fromOperator(valueSpec);
            case PLACEHOLDER_EQUALS:
               return EQUALS;
            case PLACEHOLDER_DIFFERS:
               return DIFFERS;
            case PLACEHOLDER_LARGER:
               return LARGER;
            case PLACEHOLDER_SMALLER:
               return SMALLER;
            default:
               return null;
         }
      }

      public static PlaceholderRequirement.ComparisonOperator fromOperator(String valueSpec) {
         for (PlaceholderRequirement.ComparisonOperator comparisonOperator : values()) {
            if (valueSpec.contains(comparisonOperator.symbol)) {
               return comparisonOperator;
            }
         }

         return null;
      }

      public RequirementType getType() {
         switch (this) {
            case EQUALS:
               return RequirementType.PLACEHOLDER_EQUALS;
            case DIFFERS:
               return RequirementType.PLACEHOLDER_DIFFERS;
            case LARGER:
               return RequirementType.PLACEHOLDER_LARGER;
            case SMALLER:
               return RequirementType.PLACEHOLDER_SMALLER;
            default:
               return RequirementType.PLACEHOLDER;
         }
      }
   }
}
