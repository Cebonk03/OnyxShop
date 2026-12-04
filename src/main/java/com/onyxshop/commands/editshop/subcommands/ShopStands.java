package com.onyxshop.commands.editshop.subcommands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.commands.editshop.subcommands.shopstands.Browse;
import com.onyxshop.commands.editshop.subcommands.shopstands.Destroy;
import com.onyxshop.commands.editshop.subcommands.shopstands.Give;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop shopstands <give/destroy/browse> ...} — manages item display stands used
 * by shop sections. Player-only sub-commands are refused for console senders, and the whole
 * group is unavailable when the shop-stands module is disabled.
 */
public class ShopStands extends SubCommad {
   private final OnyxShop plugin;
   private final ArrayList<SubCommad> subCommads = new ArrayList<>();

   public ShopStands(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.subCommads.add(new Give(plugin, methods));
      this.subCommads.add(new Destroy(plugin, methods));
      this.subCommads.add(new Browse(plugin, methods));
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (!this.plugin.shopStands) {
         SendMessage.warnMessage(sender, Lang.SHOP_STANDS_MODULE_NOT_ENABLED.get());
      } else {
         if (sender instanceof Player) {
            Player player = (Player)sender;
            if (args.length > 1) {
               for (SubCommad subCommad : this.subCommads) {
                  if (args[1].equalsIgnoreCase(subCommad.getName())) {
                     if (subCommad.hasPermission(player)) {
                        subCommad.perform(sender, args);
                     } else {
                        SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS.get());
                     }

                     return;
                  }
               }
            }

            if (this.hasPermission(player)) {
               this.sendAllSyntaxes(sender);
            } else {
               SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS.get());
            }
         } else {
            if (sender instanceof org.bukkit.command.BlockCommandSender) {
               SendMessage.warnMessage(sender, Lang.NO_PERMISSIONS.get());
               return;
            }

            if (args.length > 1) {
               if (args[1].equalsIgnoreCase("browse") || args[1].equalsIgnoreCase("give")) {
                  SendMessage.warnMessage(sender, Lang.REAL_PLAYER.get());
                  return;
               }

               for (SubCommad subCommad : this.subCommads) {
                  if (args[1].equalsIgnoreCase(subCommad.getName())) {
                     subCommad.perform(sender, args);
                     return;
                  }
               }
            }

            this.sendAllSyntaxes(sender);
         }
      }
   }

   @Override
   public String getName() {
      return "shopstands";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_SHOPSTANDS_SUBCOMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_SHOPSTANDS_SUBCOMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return this.subCommads.stream().anyMatch(subCommand -> subCommand.hasPermission(sender));
   }

   private void sendAllSyntaxes(Object sender) {
      SendMessage.sendMessage(sender, Lang.SELLALL_COMMAND_USAGES.get());
      StringBuilder builder = new StringBuilder();

      for (int size = 0; size < this.subCommads.size(); size++) {
         SubCommad subCommad = this.subCommads.get(size);
         if (subCommad.hasPermission((CommandSender)sender) && (!(sender instanceof ConsoleCommandSender) || !(subCommad instanceof Give) && !(subCommad instanceof Browse))) {
            builder.append(ChatColor.WHITE + " - " + ChatColor.RESET);
            builder.append(subCommad.getSyntax()).append(ChatColor.DARK_GRAY).append(" - ").append(ChatColor.RESET).append(subCommad.getDescription());
            if (size != this.subCommads.size()) {
               builder.append("\n");
            }
         }
      }

      SendMessage.sendMessage(sender, builder.toString());
   }

   @Override
   public List<String> getTabCompletion(String[] args) {
      if (args.length != 2) {
         for (SubCommad subCommad : this.subCommads) {
            if (args[1].equalsIgnoreCase(subCommad.getName())) {
               return subCommad.getTabCompletion(args);
            }
         }

         return null;
      } else {
         ArrayList suggestions = new ArrayList();

         for (SubCommad subCommad : this.subCommads) {
            suggestions.add(subCommad.getName());
         }

         if (!args[1].isEmpty()) {
            ArrayList partialMatches = new ArrayList();
            StringUtil.copyPartialMatches(args[1], suggestions, partialMatches);
            Collections.sort(partialMatches);
            return partialMatches;
         } else {
            return suggestions;
         }
      }
   }
}
