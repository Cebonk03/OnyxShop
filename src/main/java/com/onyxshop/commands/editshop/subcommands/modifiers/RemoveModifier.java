package com.onyxshop.commands.editshop.subcommands.modifiers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.commands.editshop.subcommands.Modifiers;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.PriceModifierType;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop modifiers remove <player> <section|item> ... <type>} — removes a stored
 * price modifier for a player at section or item scope.
 */
public class RemoveModifier extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;

   public RemoveModifier(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "remove";
   }

   @Override
   public String getDescription() {
      return ChatColor.GREEN + "Remove a price modifier for a player for a specific shop or item";
   }

   @Override
   public String getSyntax() {
      return ChatColor.GREEN + "/editshop modifiers remove <player> <section/item> <section> [item] <type>";
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.modifiers." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (args.length > 2) {
         OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(args[2]);
         if (args.length > 3) {
            Modifiers.ModifierLocation modifierLocation;
            try {
               modifierLocation = Modifiers.ModifierLocation.valueOf(args[3].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
               SendMessage.warnMessage(sender, ChatColor.RED + "Invalid location, should be SECTION or ITEM");
               return;
            }

            if (args.length > 4) {
               String section = this.methods.getSection(sender, args[4]);
               if (section != null) {
                  String sectionId = null;
                  if (modifierLocation == Modifiers.ModifierLocation.ITEM) {
                     if (args.length <= 5) {
                        SendMessage.sendMessage(sender, this.getSyntax());
                        return;
                     }

                     sectionId = this.methods.getShopItemLoc(sender, section, args[5]);
                     if (sectionId == null) {
                        return;
                     }
                  }

                  if (args.length > (modifierLocation == Modifiers.ModifierLocation.SECTION ? 5 : 6)) {
                     PriceModifierType priceModifierType;
                     try {
                        priceModifierType = PriceModifierType.valueOf(args[modifierLocation == Modifiers.ModifierLocation.SECTION ? 5 : 6].toUpperCase(Locale.ROOT));
                     } catch (IllegalArgumentException exception) {
                        SendMessage.warnMessage(sender, ChatColor.RED + "Invalid modifier type, should be BOTH, BUY or SELL");
                        return;
                     }

                     boolean removed = false;
                     if (modifierLocation == Modifiers.ModifierLocation.SECTION) {
                        removed = this.plugin.getModifierManager().removeCommandSectionModifier(offlinePlayer.getUniqueId(), section, priceModifierType);
                     } else if (modifierLocation == Modifiers.ModifierLocation.ITEM) {
                        removed = this.plugin.getModifierManager().removeCommandItemModifier(offlinePlayer.getUniqueId(), section + "." + sectionId, priceModifierType);
                     }

                     if (removed) {
                        SendMessage.sendMessage(
                           sender,
                           Lang.PLAYER_PRICE_MODIFIER_REMOVED
                              .get()
                              .replace("%location%", modifierLocation.name())
                              .replace("%player_name%", offlinePlayer.getName() == null ? "null" : offlinePlayer.getName())
                              .replace("%player_uuid%", offlinePlayer.getUniqueId().toString())
                              .replace("%type%", priceModifierType == PriceModifierType.BOTH ? "BUY and SELL" : priceModifierType.name())
                        );
                     } else if (this.plugin.getModifierManager().getCommandModifiersForPlayer(offlinePlayer.getUniqueId()) == null) {
                        SendMessage.sendMessage(sender, Lang.NO_PLAYER_PRICE_MODIFIERS.get());
                     } else {
                        SendMessage.sendMessage(sender, Lang.NO_PLAYER_PRICE_MODIFIERS_FOR_FILTERS.get());
                     }
                  } else {
                     SendMessage.sendMessage(sender, this.getSyntax());
                  }
               }
            } else {
               SendMessage.sendMessage(sender, this.getSyntax());
            }
         } else {
            SendMessage.sendMessage(sender, this.getSyntax());
         }
      } else {
         SendMessage.sendMessage(sender, this.getSyntax());
      }
   }

   @Override
   public List<String> getTabCompletion(String[] args) {
      switch (args.length) {
         case 3:
            if (!args[2].isEmpty()) {
               List playerNames = this.plugin.getServer().getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList());
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[2], playerNames, suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getServer().getOnlinePlayers().stream().<String>map(Player::getName).collect(Collectors.toList());
         case 4:
            if (!args[3].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[3], Arrays.stream(Modifiers.ModifierLocation.values()).map(Enum::name).collect(Collectors.toList()), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return Arrays.stream(Modifiers.ModifierLocation.values()).map(Enum::name).collect(Collectors.toList());
         case 5:
            if (!args[4].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[4], this.plugin.getShopSections(), suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getShopSections();
         case 6:
            Modifiers.ModifierLocation modifierLocation;
            try {
               modifierLocation = Modifiers.ModifierLocation.valueOf(args[3].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
               return null;
            }

            if (modifierLocation == Modifiers.ModifierLocation.ITEM && !this.plugin.getShopSections().contains(args[4])) {
               return null;
            } else {
               if (!args[5].isEmpty()) {
                  ArrayList suggestions = new ArrayList();
                  StringUtil.copyPartialMatches(
                     args[5],
                     (Iterable)(modifierLocation == Modifiers.ModifierLocation.SECTION
                        ? Arrays.stream(PriceModifierType.values()).map(Enum::name).collect(Collectors.toList())
                        : this.plugin.getSection(args[4]).getShopItemLocs()),
                     suggestions
                  );
                  Collections.sort(suggestions);
                  return suggestions;
               }

               return modifierLocation == Modifiers.ModifierLocation.SECTION
                  ? Arrays.stream(PriceModifierType.values()).map(Enum::name).collect(Collectors.toList())
                  : this.plugin.getSection(args[4]).getShopItemLocs();
            }
         case 7:
            Modifiers.ModifierLocation parsedLocation;
            try {
               parsedLocation = Modifiers.ModifierLocation.valueOf(args[3].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
               return null;
            }

            return parsedLocation == Modifiers.ModifierLocation.SECTION ? null : Arrays.stream(PriceModifierType.values()).map(Enum::name).collect(Collectors.toList());
         default:
            return null;
      }
   }
}
