package com.onyxshop.providers.requirements.items.quest;

import java.util.List;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.RequirementManager;
import com.onyxshop.providers.requirements.ItemRequirement;
import com.onyxshop.util.exceptions.ItemRequirementLoadException;
import org.bukkit.entity.Player;

/**
 * Requires the player to have completed a specific quest from the active quest plugin.
 */
public class QuestRequirement implements ItemRequirement {
   private final String questID;
   private final QuestProvider questProvider;
   private final String customMSG;
   private final RequirementManager.RequirementLore lore;

   public QuestRequirement(QuestProvider questProvider, String questId, List<String> loreLines, String customMessage) throws ItemRequirementLoadException {
      this.questID = questId;
      this.questProvider = questProvider;
      this.lore = RequirementManager.getLore(loreLines, Lang.QUEST_REQUIREMENT_LORE.get().toString());
      this.customMSG = customMessage;
      if (this.questProvider.isReady()) {
         if (!this.questProvider.isLoaded(questId)) {
            throw new ItemRequirementLoadException("Quest using ID '" + questId + "' isn't found");
         }

         this.onLoad();
      }
   }

   public String getQuestID() {
      return this.questID;
   }

   public void onLoad() {
      this.lore.replace("%questName%", this.questProvider.getQuestName(this.questID));
   }

   @Override
   public boolean isMet(Player player) {
      return this.questProvider.hasCompleted(player, this.questID);
   }

   @Override
   public String[] getLore(Player player, boolean useFastLore, boolean forcePlainLore) {
      return this.lore.isReplaced()
         ? this.lore.get(player, useFastLore, forcePlainLore)
         : this.lore.get(player, useFastLore, forcePlainLore, "%questName%", this.questProvider.getQuestName(this.questID));
   }

   @Override
   public void sendNotMetMessage(Player player) {
      Translatable notMetMessage = this.customMSG != null ? SendMessage.fromConfig(this.customMSG) : Lang.QUEST_REQUIREMENT_NOT_MET.get(player);
      if (!notMetMessage.isEmpty()) {
         SendMessage.chatToPlayer(player, notMetMessage.replace("%questName%", this.questProvider.getQuestName(this.questID)));
      }
   }
}
