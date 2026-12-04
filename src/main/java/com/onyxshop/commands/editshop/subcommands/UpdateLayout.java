package com.onyxshop.commands.editshop.subcommands;

import java.util.List;
import java.util.UUID;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.methodes.MarketplaceIntegration;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /editshop updateLayout <layoutId>} — updates an already-installed marketplace shop
 * layout to a new version.
 */
public class UpdateLayout extends SubCommad {
   public UpdateLayout() {
   }

   @Override
   public String getName() {
      return "updateLayout";
   }

   @Override
   public String getDescription() {
      return "§aUpdate an existing shop layout.";
   }

   @Override
   public String getSyntax() {
      return "§a/editshop updateLayout <layoutID>";
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (sender instanceof Player) {
         if (args.length > 1) {
            UUID uniqueId;
            try {
               uniqueId = UUID.fromString(args[1]);
            } catch (IllegalArgumentException exception) {
               SendMessage.sendMessage(sender, ChatColor.RED + "Invalid layout ID for " + args[1]);
               return;
            }

            new MarketplaceIntegration().startUpdate((Player)sender, uniqueId.toString());
         } else {
            SendMessage.sendMessage(sender, this.getSyntax());
         }
      }
   }

   @Override
   public List<String> getTabCompletion(String[] args) {
      return null;
   }
}
