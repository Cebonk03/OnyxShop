package com.onyxshop.providers.requirements.items.placeholders;

import java.util.List;
import java.util.regex.Pattern;
import com.onyxshop.util.exceptions.ItemRequirementLoadException;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.RequirementManager;
import com.onyxshop.providers.requirements.items.PlaceholderRequirement;
import org.bukkit.entity.Player;

/**
 * Requires a placeholder value to differ from a configured value.
 */
public class PlaceholderDiffers extends PlaceholderRequirement {
   private final String value;
   private final boolean staticValue;
   private final String customMSG;
   private final RequirementManager.RequirementLore lore;

   public PlaceholderDiffers(PlaceholderRequirement.ComparisonOperator comparisonOperator, String requirementSpec, List<String> loreLines, String customMessage) throws ItemRequirementLoadException {
      super(requirementSpec.split(comparisonOperator.symbol)[0]);
      this.value = requirementSpec.split(comparisonOperator.symbol)[1];
      Pattern pattern = Pattern.compile("%([^% ]+)%");
      this.staticValue = !pattern.matcher(this.value).find();
      this.lore = RequirementManager.getLore(loreLines, Lang.PLACEHOLDER_DIFFERS_REQUIREMENT_LORE.get().toString());
      this.customMSG = customMessage;
   }

   @Override
   public boolean isMet(Player player) {
      return !this.getFormatted(player).equals(this.getValue(player));
   }

   private String getValue(Player player) {
      return this.staticValue ? this.value : PlaceholderAPIHook.translate(player, this.value);
   }

   @Override
   public String[] getLore(Player player, boolean useFastLore, boolean forcePlainLore) {
      return this.lore.get(player, useFastLore, forcePlainLore, "%requirement%", this.getValue(player), "%progress%", this.getFormatted(player));
   }

   @Override
   public void sendNotMetMessage(Player player) {
      Translatable notMetMessage = this.customMSG != null ? SendMessage.fromConfig(this.customMSG) : Lang.PLACEHOLDER_DIFFERS_REQUIREMENT_NOT_MET.get(player);
      if (!notMetMessage.isEmpty()) {
         SendMessage.chatToPlayer(player, notMetMessage.replace("%requirement%", this.getValue(player)).replace("%progress%", this.getFormatted(player)));
      }
   }
}
