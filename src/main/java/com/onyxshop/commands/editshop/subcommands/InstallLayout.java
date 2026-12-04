package com.onyxshop.commands.editshop.subcommands;

import java.util.Arrays;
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
 * {@code /editshop installLayout <layoutId> [-unsafe]} — downloads and installs a premade
 * shop layout from the marketplace into this server.
 */
public class InstallLayout extends SubCommad {
   public InstallLayout() {
   }

   @Override
   public String getName() {
      return "installLayout";
   }

   @Override
   public String getDescription() {
      return "§aInstall a custom premade shop layout.";
   }

   @Override
   public String getSyntax() {
      return "§a/editshop installLayout <layoutID>";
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

            new MarketplaceIntegration().downloadLayout((Player)sender, uniqueId.toString(), Arrays.asList(args).contains("-unsafe"));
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
