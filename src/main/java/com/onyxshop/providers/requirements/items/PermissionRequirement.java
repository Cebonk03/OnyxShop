package com.onyxshop.providers.requirements.items;

import java.util.List;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.RequirementManager;
import org.bukkit.entity.Player;

/**
 * Requires the player to have (or, with a leading {@code !}, to lack) a permission node.
 */
public class PermissionRequirement implements com.onyxshop.providers.requirements.ItemRequirement {
   private final boolean meetsPerm;
   private final String requirement;
   private final String customMSG;
   private final RequirementManager.RequirementLore lore;

   public PermissionRequirement(String permission, List<String> loreLines, String customMessage) {
      this.meetsPerm = !permission.startsWith("!");
      this.requirement = this.meetsPerm ? permission : permission.substring(1);
      this.lore = RequirementManager.getLore(loreLines, Lang.PERMISSION_REQUIREMENT_LORE.get().toString(), permission);
      this.customMSG = customMessage;
   }

   @Override
   public boolean isMet(Player player) {
      return this.meetsPerm == player.hasPermission(this.requirement);
   }

   @Override
   public String[] getLore(Player player, boolean useFastLore, boolean forcePlainLore) {
      return this.lore.get(player, useFastLore, forcePlainLore);
   }

   @Override
   public void sendNotMetMessage(Player player) {
      Translatable notMetMessage = this.customMSG != null ? SendMessage.fromConfig(this.customMSG) : Lang.PERMISSION_REQUIREMENT_NOT_MET.get(player);
      if (!notMetMessage.isEmpty()) {
         SendMessage.chatToPlayer(player, notMetMessage.replace("%requirement%", this.requirement));
      }
   }
}
