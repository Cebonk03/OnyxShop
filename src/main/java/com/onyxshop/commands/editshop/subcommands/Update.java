package com.onyxshop.commands.editshop.subcommands;

import java.util.List;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.methodes.UpdateHandler;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /editshop update} — triggers an update check against the configured update
 * endpoint, if update checking is enabled and an endpoint is set.
 */
public class Update extends SubCommad {
   public Update() {
   }

   @Override
   public String getName() {
      return "update";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_UPDATE_SUBCOMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_UPDATE_SUBCOMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (sender instanceof Player) {
         if (ConfigManager.getIntegrations() == null
            || !ConfigManager.getIntegrations().getBoolean("update-checker.enabled", false)
            || ConfigManager.getIntegrations().getString("update-checker.endpoint", "").isEmpty()) {
            SendMessage.errorMessage(sender, Lang.UPDATE_DISABLED.get());
            return;
         }

         UpdateHandler.checkForUpdate((Player)sender);
      }
   }

   @Override
   public List<String> getTabCompletion(String[] args) {
      return null;
   }
}
