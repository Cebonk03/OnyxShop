package com.onyxshop.providers.requirements.items;

import java.text.ParseException;
import java.util.List;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.RequirementManager;
import com.onyxshop.util.TimeUtils;
import com.onyxshop.util.exceptions.ItemRequirementLoadException;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

/**
 * Requires the player's cumulative playtime statistic to reach a configured duration. The
 * statistic name depends on the server version (minutes vs. ticks).
 */
public class PlaytimeRequirement implements com.onyxshop.providers.requirements.ItemRequirement {
   private final Statistic stat;
   private final int requirement;
   private final String customMSG;
   private final RequirementManager.RequirementLore lore;

   public PlaytimeRequirement(int serverVersion, String playtimeSpec, List<String> loreLines, String customMessage) throws ItemRequirementLoadException {
      this.stat = Statistic.valueOf(serverVersion > 112 ? "PLAY_ONE_MINUTE" : "PLAY_ONE_TICK");

      try {
         this.requirement = (int)TimeUtils.getTime(playtimeSpec) / 50;
      } catch (ParseException exception) {
         throw new ItemRequirementLoadException("Invalid play time requirement found: " + exception.getMessage());
      }

      this.lore = RequirementManager.getLore(loreLines, Lang.PLAYTIME_REQUIREMENT_NOT_MET.get().toString(), playtimeSpec);
      this.customMSG = customMessage;
   }

   @Override
   public boolean isMet(Player player) {
      return player.getStatistic(this.stat) >= this.requirement;
   }

   @Override
   public String[] getLore(Player player, boolean useFastLore, boolean forcePlainLore) {
      return this.lore.get(player, useFastLore, forcePlainLore, "%progress%", TimeUtils.getReadableTime(player.getStatistic(this.stat) * 50L));
   }

   @Override
   public void sendNotMetMessage(Player player) {
      Translatable notMetMessage = this.customMSG != null ? SendMessage.fromConfig(this.customMSG) : Lang.PLAYTIME_REQUIREMENT_NOT_MET.get(player);
      if (!notMetMessage.isEmpty()) {
         SendMessage.chatToPlayer(
            player,
            notMetMessage.replace("%requirement%", TimeUtils.getReadableTime(this.requirement * 50L))
               .replace("%progress%", TimeUtils.getReadableTime(player.getStatistic(this.stat) * 50L))
         );
      }
   }
}
