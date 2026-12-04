package com.onyxshop.commands.editshop.subcommands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.commands.editshop.subcommands.globalstock.AddStock;
import com.onyxshop.commands.editshop.subcommands.globalstock.ResetStock;
import com.onyxshop.commands.editshop.subcommands.globalstock.SetStock;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop globalstock <set/add/reset> ...} — edits the server-wide stock counters
 * of shop items (shared by every player). Lists its children when none matches.
 */
public class GlobalStock extends SubCommad {
   private final ArrayList<SubCommad> subCommads = new ArrayList<>();

   public GlobalStock(OnyxShop plugin, Methods methods) {
      this.subCommads.add(new AddStock(plugin, methods));
      this.subCommads.add(new SetStock(plugin, methods));
      this.subCommads.add(new ResetStock(plugin, methods));
   }

   @Override
   public void perform(Object sender, String[] args) {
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

   @Override
   public String getName() {
      return "globalstock";
   }

   @Override
   public String getDescription() {
      return ChatColor.GREEN + "Edit global item stock";
   }

   @Override
   public String getSyntax() {
      return ChatColor.GREEN + "/editshop globalstock <set/add> ...";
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
         if (subCommad.hasPermission((CommandSender)sender)
            && (!(sender instanceof ConsoleCommandSender) || !(subCommad instanceof AddHandItem) && !(subCommad instanceof Update))) {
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
