package com.onyxshop.commands.editshop.subcommands.modifiers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.commands.editshop.subcommands.Modifiers;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.PlayerPriceModifier;
import com.onyxshop.objects.PriceModifierData;
import com.onyxshop.objects.PriceModifierType;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop modifiers check <player> [<section/item> ...]} — reports the stored
 * section/item price modifiers for a player, including which narrower modifier overrides a
 * broader one. Output is sent asynchronously and split across chat messages.
 */
public class CheckModifier extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;

   public CheckModifier(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "check";
   }

   @Override
   public String getDescription() {
      return ChatColor.GREEN + "Check all price modifiers for a specific player";
   }

   @Override
   public String getSyntax() {
      return ChatColor.GREEN + "/editshop modifiers check <player> [section/item/type] [section] [item]";
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.modifiers." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (args.length > 2) {
         OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(args[2]);
         Modifiers.ModifierLocation modifierLocation = null;
         PriceModifierType priceModifierType = null;
         if (args.length > 3) {
            try {
               modifierLocation = Modifiers.ModifierLocation.valueOf(args[3].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
               try {
                  priceModifierType = PriceModifierType.valueOf(args[3].toUpperCase(Locale.ROOT));
               } catch (IllegalArgumentException typeParseException) {
                  SendMessage.warnMessage(sender, ChatColor.RED + "Invalid type, should be SECTION, ITEM, BOTH, BUY or SELL");
                  return;
               }
            }
         }

         String sectionId = null;
         if (modifierLocation != null && args.length > 4) {
            sectionId = this.methods.getSection(sender, args[4]);
            if (sectionId == null) {
               return;
            }
         }

         String itemLoc = null;
         if (sectionId != null && modifierLocation == Modifiers.ModifierLocation.ITEM && args.length > 5) {
            itemLoc = this.methods.getShopItemLoc(sender, sectionId, args[5]);
            if (itemLoc == null) {
               return;
            }
         }

         Modifiers.ModifierLocation capturedLocation = modifierLocation;
         PriceModifierType modifierType = priceModifierType;
         String sectionIdCopy = sectionId;
         String itemLocCopy = itemLoc;
         this.plugin
            .runTaskAsync(
               () -> {
                  PlayerPriceModifier playerPriceModifier = this.plugin.getModifierManager().loadCommandModifiersForPlayer(offlinePlayer.getUniqueId());
                  if (playerPriceModifier == null) {
                     SendMessage.infoMessage(sender, ChatColor.RED + "No modifiers found for this player");
                  } else {
                     int modifierCount = 0;

                     for (String modifierSectionId : playerPriceModifier.getSectionModifiers().keySet()) {
                        modifierCount += playerPriceModifier.getSectionModifiers().get(modifierSectionId).keySet().size();
                     }

                     for (String itemId : playerPriceModifier.getItemModifiers().keySet()) {
                        modifierCount += playerPriceModifier.getItemModifiers().get(itemId).keySet().size();
                     }

                     SendMessage.infoMessage(
                        sender,
                        Lang.CHECK_PLAYER_PRICE_MODIFIERS
                           .get()
                           .replace("%player_name%", offlinePlayer.getName() == null ? "null" : offlinePlayer.getName())
                           .replace("%player_uuid%", offlinePlayer.getUniqueId().toString())
                           .replace("%amount%", String.valueOf(modifierCount))
                     );
                     this.printModifiers(sender, playerPriceModifier, capturedLocation, sectionIdCopy, itemLocCopy, modifierType);
                  }
               }
            );
      } else {
         SendMessage.sendMessage(sender, this.getSyntax());
      }
   }

   private void printModifiers(Object sender, PlayerPriceModifier playerPriceModifier, Modifiers.ModifierLocation modifierLocation, String sectionId, String itemLoc, PriceModifierType priceModifierType) {
      StringBuilder builder = new StringBuilder();
      if ((modifierLocation == null || modifierLocation == Modifiers.ModifierLocation.SECTION) && !playerPriceModifier.getSectionModifiers().isEmpty()) {
         builder.append(ChatColor.GOLD + "=== SECTION modifiers ===\n");

         for (Entry entry : playerPriceModifier.getSectionModifiers().entrySet()) {
            if (sectionId == null || ((String)entry.getKey()).equalsIgnoreCase(sectionId)) {
               builder.append(ChatColor.YELLOW + (String)entry.getKey() + ":\n");
               PriceModifierData priceModifierData = (PriceModifierData)entry.getValue();
               Double bothAmount = priceModifierData.get(PriceModifierType.BOTH);
               Double buyAmount = priceModifierData.get(PriceModifierType.BUY);
               Double sellAmount = priceModifierData.get(PriceModifierType.SELL);

               for (PriceModifierType modifierType : priceModifierData.keySet()) {
                  if (priceModifierType == null || modifierType == priceModifierType) {
                     String overrideNote = "";
                     double displayAmount = priceModifierData.get(modifierType) - 100.0;
                     if (modifierType == PriceModifierType.BOTH) {
                        if (buyAmount != null && bothAmount != null && bothAmount >= buyAmount) {
                           overrideNote = " (overrides BUY)";
                        } else if (sellAmount != null && bothAmount != null && bothAmount >= sellAmount) {
                           overrideNote = " (overrides SELL)";
                        }
                     } else if (modifierType == PriceModifierType.BUY) {
                        if (bothAmount != null && buyAmount >= bothAmount) {
                           overrideNote = " (overrides BOTH)";
                        }
                     } else if (modifierType == PriceModifierType.SELL && bothAmount != null && sellAmount >= bothAmount) {
                        overrideNote = " (overrides BOTH)";
                     }

                     builder.append(
                        ChatColor.GREEN
                           + "  - "
                           + modifierType.name()
                           + ": "
                           + (displayAmount < 0.0 ? ChatColor.RED : ChatColor.GREEN + "+")
                           + displayAmount
                           + "%"
                           + ChatColor.GRAY
                           + overrideNote
                           + "\n"
                     );
                  }
               }

               builder.append("\n");
            }
         }
      }

      if ((modifierLocation == null || modifierLocation == Modifiers.ModifierLocation.ITEM) && !playerPriceModifier.getItemModifiers().isEmpty()) {
         builder.append(ChatColor.GOLD + "=== ITEM modifiers ===\n");

         for (Entry entry : playerPriceModifier.getItemModifiers().entrySet()) {
            if ((sectionId == null || ((String)entry.getKey()).startsWith(sectionId)) && (itemLoc == null || ((String)entry.getKey()).equalsIgnoreCase(itemLoc))) {
               builder.append(ChatColor.YELLOW + (String)entry.getKey() + ":\n");
               PriceModifierData priceModifierData = (PriceModifierData)entry.getValue();
               Double bothAmount = priceModifierData.get(PriceModifierType.BOTH);
               Double buyAmount = priceModifierData.get(PriceModifierType.BUY);
               Double sellAmount = priceModifierData.get(PriceModifierType.SELL);

               for (PriceModifierType modifierType : priceModifierData.keySet()) {
                  if (priceModifierType == null || modifierType == priceModifierType) {
                     String overrideNote = "";
                     double displayAmount = priceModifierData.get(modifierType) - 100.0;
                     boolean sectionOverride = false;
                     if (playerPriceModifier.getSectionModifiers().containsKey(((String)entry.getKey()).split("\\.", 2)[0])) {
                        PriceModifierData sectionModifierData = playerPriceModifier.getSectionModifiers().get(((String)entry.getKey()).split("\\.", 2)[0]);
                        if (sectionModifierData != null && (modifierType == PriceModifierType.BOTH || sectionModifierData.keySet().contains(modifierType))) {
                           sectionOverride = true;
                        }
                     }

                     if (sectionOverride) {
                        overrideNote = " (overrides SECTION modifier)";
                     } else if (modifierType == PriceModifierType.BOTH) {
                        if (buyAmount != null && bothAmount != null && bothAmount >= buyAmount) {
                           overrideNote = " (overrides BUY)";
                        } else if (sellAmount != null && bothAmount != null && bothAmount >= sellAmount) {
                           overrideNote = " (overrides SELL)";
                        }
                     } else if (modifierType == PriceModifierType.BUY) {
                        if (bothAmount != null && buyAmount >= bothAmount) {
                           overrideNote = " (overrides BOTH)";
                        }
                     } else if (modifierType == PriceModifierType.SELL && bothAmount != null && sellAmount >= bothAmount) {
                        overrideNote = " (overrides BOTH)";
                     }

                     builder.append(
                        ChatColor.GREEN
                           + "  - "
                           + modifierType.name()
                           + ": "
                           + (displayAmount < 0.0 ? ChatColor.RED : ChatColor.GREEN + "+")
                           + displayAmount
                           + "%"
                           + ChatColor.GRAY
                           + overrideNote
                           + "\n"
                     );
                  }
               }

               builder.append("\n");
            }
         }
      }

      SendMessage.infoMessageWithoutPrefix(sender, builder.toString());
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
            List prices = Arrays.stream(PriceModifierType.values()).map(Enum::name).collect(Collectors.toList());
            prices.addAll(Arrays.stream(Modifiers.ModifierLocation.values()).map(Enum::name).collect(Collectors.toList()));
            if (!args[3].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(args[3], prices, suggestions);
               Collections.sort(suggestions);
               return suggestions;
            }

            return prices;
         case 5:
            try {
               Modifiers.ModifierLocation.valueOf(args[3].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
               return null;
            }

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
         default:
            return null;
      }
   }
}
