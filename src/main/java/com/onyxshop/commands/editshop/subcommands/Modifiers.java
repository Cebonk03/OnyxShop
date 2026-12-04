package com.onyxshop.commands.editshop.subcommands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.commands.editshop.subcommands.modifiers.CheckModifier;
import com.onyxshop.commands.editshop.subcommands.modifiers.RemoveModifier;
import com.onyxshop.commands.editshop.subcommands.modifiers.SetModifier;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop modifiers <set/remove/check> <player> ...} — edits or inspects
 * player-specific price modifiers. Lists its children when none matches.
 */
public class Modifiers extends SubCommad {
   private final ArrayList<SubCommad> subCommads = new ArrayList<>();

   public Modifiers(OnyxShop plugin, Methods methods) {
      this.subCommads.add(new SetModifier(plugin, methods));
      this.subCommads.add(new RemoveModifier(plugin, methods));
      this.subCommads.add(new CheckModifier(plugin, methods));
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
      return "modifiers";
   }

   @Override
   public String getDescription() {
      return ChatColor.GREEN + "Edit/check player specific price modifiers";
   }

   @Override
   public String getSyntax() {
      return ChatColor.GREEN + "/editshop modifiers <set/remove/check> <player> ...";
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

   public static enum ModifierLocation {
      SECTION,
      ITEM;

      private ModifierLocation() {
      }
   }
}
