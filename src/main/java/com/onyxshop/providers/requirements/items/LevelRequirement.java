package com.onyxshop.providers.requirements.items;

import java.util.List;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.RequirementManager;
import com.onyxshop.util.exceptions.ItemRequirementLoadException;
import org.bukkit.entity.Player;

/**
 * Requires the player to be at least a given experience level.
 */
public class LevelRequirement implements com.onyxshop.providers.requirements.ItemRequirement {
   private final int requirement;
   private final String customMSG;
   private final RequirementManager.RequirementLore lore;

   public LevelRequirement(String levelSpec, List<String> loreLines, String customMessage) throws ItemRequirementLoadException {
      try {
         this.requirement = Integer.parseInt(levelSpec);
      } catch (NumberFormatException exception) {
         throw new ItemRequirementLoadException("Invalid level for " + levelSpec + ", should be number");
      }

      this.lore = RequirementManager.getLore(loreLines, Lang.LEVEL_REQUIREMENT_LORE.get().toString(), levelSpec);
      this.customMSG = customMessage;
   }

   @Override
   public boolean isMet(Player player) {
      return player.getLevel() >= this.requirement;
   }

   @Override
   public String[] getLore(Player player, boolean useFastLore, boolean forcePlainLore) {
      return this.lore.get(player, useFastLore, forcePlainLore, "%progress%", String.valueOf(player.getLevel()));
   }

   @Override
   public void sendNotMetMessage(Player player) {
      Translatable notMetMessage = this.customMSG != null ? SendMessage.fromConfig(this.customMSG) : Lang.LEVEL_REQUIREMENT_NOT_MET.get(player);
      if (!notMetMessage.isEmpty()) {
         SendMessage.chatToPlayer(player, notMetMessage.replace("%requirement%", String.valueOf(this.requirement)).replace("%progress%", String.valueOf(player.getLevel())));
      }
   }
}
