package com.onyxshop.providers.requirements.items.placeholders;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.RequirementManager;
import com.onyxshop.providers.requirements.items.PlaceholderRequirement;
import com.onyxshop.util.exceptions.ItemRequirementLoadException;
import org.bukkit.entity.Player;

/**
 * Requires a numeric placeholder value to be less than or equal to a configured number.
 */
public class PlaceholderSmaller extends PlaceholderRequirement {
   private final Object value;
   private final boolean staticValue;
   private final String customMSG;
   private final RequirementManager.RequirementLore lore;

   public PlaceholderSmaller(PlaceholderRequirement.ComparisonOperator comparisonOperator, String requirementSpec, List<String> loreLines, String customMessage) throws ItemRequirementLoadException {
      super(requirementSpec.split(comparisonOperator.symbol)[0]);
      Pattern pattern = Pattern.compile("%([^% ]+)%");
      this.staticValue = !pattern.matcher(requirementSpec.split(comparisonOperator.symbol)[1]).find();
      if (this.staticValue) {
         this.value = this.getNumber(requirementSpec.split(comparisonOperator.symbol)[1]);
      } else {
         this.value = requirementSpec.split(comparisonOperator.symbol)[1];
      }

      this.lore = RequirementManager.getLore(loreLines, Lang.PLACEHOLDER_SMALLER_REQUIREMENT_LORE.get().toString());
      this.customMSG = customMessage;
   }

   @Override
   public boolean isMet(Player player) {
      try {
         return this.getNumber(this.getFormatted(player)).compareTo(this.staticValue ? (BigDecimal)this.value : this.getNumber(this.getValue(player))) <= 0;
      } catch (ItemRequirementLoadException exception) {
         SendMessage.errorMessage(exception.getMessage());
         return false;
      }
   }

   private String getValue(Player player) {
      return this.staticValue ? this.value.toString() : PlaceholderAPIHook.translate(player, this.value.toString());
   }

   @Override
   public String[] getLore(Player player, boolean useFastLore, boolean forcePlainLore) {
      return this.lore.get(player, useFastLore, forcePlainLore, "%requirement%", this.getValue(player), "%progress%", this.getFormatted(player));
   }

   @Override
   public void sendNotMetMessage(Player player) {
      Translatable notMetMessage = this.customMSG != null ? SendMessage.fromConfig(this.customMSG) : Lang.PLACEHOLDER_SMALLER_REQUIREMENT_NOT_MET.get(player);
      if (!notMetMessage.isEmpty()) {
         SendMessage.chatToPlayer(
            player, notMetMessage.replace("%requirement%", this.staticValue ? this.value.toString() : this.getValue(player)).replace("%progress%", this.getFormatted(player))
         );
      }
   }

   private BigDecimal getNumber(String rawValue) throws ItemRequirementLoadException {
      if (rawValue.contains("\\.") || rawValue.contains(",")) {
         try {
            return BigDecimal.valueOf(Double.parseDouble(rawValue)).stripTrailingZeros();
         } catch (NumberFormatException exception) {
         }
      }

      try {
         return new BigDecimal(rawValue);
      } catch (NumberFormatException exception) {
         throw new ItemRequirementLoadException("Invalid placeholder value for " + rawValue + ", needs to be a number for PLACEHOLDER_SMALLER requirement!");
      }
   }
}
