package com.onyxshop.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.files.lang.TranslatableRaw;
import com.onyxshop.objects.ShopItem;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.HoverEvent.Action;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Legacy-Bukkit {@link MetaUtils} implementation. Uses {@code ChatColor} strings
 * for chat output and the classic {@link ItemMeta} setters for names and lore;
 * this is the fallback when the Paper data-component API is not available.
 *
 * <p>The cached config prefix is refreshed by {@link #update()} and read on the
 * server thread only. Transaction messages support Spigot hover components when
 * {@code plugin.spigot} is set, otherwise they degrade to plain legacy text.</p>
 */
public class BukkitMeta implements MetaUtils {
   private static final BukkitMeta.Config config = new BukkitMeta.Config();
   private final ConsoleCommandSender logger;
   private final OnyxShop plugin;

   public BukkitMeta(OnyxShop plugin) {
      this.plugin = plugin;
      this.logger = plugin.getServer().getConsoleSender();
   }

   @Override
   public void update() {
      config.update();
   }

   @Override
   public void send(Player player, Translatable text) {
      player.sendMessage(config.prefix + text.get());
   }

   @Override
   public void send(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         this.send((Player)recipient, text);
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage((String)text.get());
      }
   }

   @Override
   public void send(Translatable text) {
      this.logger.sendMessage((String)text.get());
   }

   @Override
   public void sendLegacy(Player player, String playerName) {
      player.sendMessage(config.prefix + playerName);
   }

   @Override
   public void sendLegacy(Object recipient, String message) {
      if (recipient instanceof Player) {
         this.sendLegacy((Player)recipient, config.prefix + message);
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage(message);
      }
   }

   @Override
   public void sendLegacy(String text) {
      this.logger.sendMessage(text);
   }

   private void send(Player player, TextComponent textComponent) {
      TextComponent prefixedComponent = new TextComponent(TextComponent.fromLegacyText((String)Lang.SHOP_PREFIX.get().get()));
      prefixedComponent.addExtra(textComponent);
      player.spigot().sendMessage(prefixedComponent);
   }

   @Override
   public void sendTransactionMessage(Player player, int itemAmount, double price, ShopItem shopItem, Transaction.Mode mode, Transaction.Type type, boolean fromCommand) {
      this.sendTransactionMessage(player, itemAmount, Collections.singletonMap(shopItem.getEcoType(), price), shopItem, mode, type, fromCommand);
   }

   @Override
   public void sendTransactionMessage(
      Player player, int itemAmount, Map<EcoType, Double> prices, ShopItem shopItem, Transaction.Mode mode, Transaction.Type type, boolean fromCommand
   ) {
      String message = (String)(
         mode == Transaction.Mode.BUY
            ? (fromCommand ? Lang.PAY_CONFIRMATION_COMMAND.get(player).get() : Lang.PAY_CONFIRMATION.get(player).get())
            : (fromCommand ? Lang.SELL_CONFIRMATION_COMMAND.get(player).get() : Lang.SELL_CONFIRMATION.get(player).get())
      );
      this.sendLegacy(
         player,
         message.replace("%amount%", String.valueOf(itemAmount))
            .replace(
               "%material%",
               shopItem instanceof ShopItem.Shulker
                  ? shopItem.getDisplayname()
                     + ChatColor.GRAY
                     + ((ShopItem.Shulker)shopItem)
                        .getContents()
                        .entrySet()
                        .stream()
                        .map(contentEntry -> contentEntry.getValue() + "x " + contentEntry.getKey().getDisplayname() + ChatColor.GRAY)
                        .collect(Collectors.toList())
                  : shopItem.getDisplayname()
            )
            .replace("%amounttopay%", this.getCurrencyDisplay(message.split("%amounttopay%")[0], prices, false))
      );
   }

   @Override
   public void sendTransactionMessage(Player player, int itemAmount, Map<EcoType, Double> prices, Map<ShopItem, Integer> items, Transaction.Type type) {
      String itemDisplay = this.getItemDisplay(items, false);
      String template = (String)Lang.SELL_CONFIRMATION_MULTIPLE_ITEMS.get(player).get();
      String message = template.replace("%items%", (CharSequence)itemDisplay)
         .replace("%amount%", String.valueOf(itemAmount))
         .replace("%amounttopay%", this.getCurrencyDisplay(template.split("%amountofmoney%")[0], prices, false));
      TextComponent textComponent = new TextComponent(TextComponent.fromLegacyText(message));
      textComponent.setHoverEvent(new HoverEvent(Action.SHOW_TEXT, TextComponent.fromLegacyText(ChatColor.GRAY + itemDisplay)));
      if (this.plugin.spigot) {
         this.send(player, textComponent);
      } else {
         this.sendLegacy(player, message);
      }
   }

   private String getItemDisplay(Map<ShopItem, Integer> items, boolean withoutGraySuffix) {
      return this.getItemDisplay(items, withoutGraySuffix, false);
   }

   private String getItemDisplay(Map<ShopItem, Integer> items, boolean withoutGraySuffix, boolean includeItemPath) {
      StringBuilder builder = new StringBuilder();
      int itemIndex = 0;

      for (Entry<ShopItem, Integer> entry : items.entrySet()) {
         if (entry.getKey() instanceof ShopItem.Shulker) {
            Map<ShopItem, Integer> contents = ((ShopItem.Shulker)entry.getKey()).getContents();
            builder.append(entry.getValue()).append("x ").append(((ShopItem)entry.getKey()).getDisplayname());
            builder.append(contents.entrySet().stream().map(contentEntry -> contentEntry.getValue() + "x " + ((ShopItem)contentEntry.getKey()).getDisplayname()).collect(Collectors.toList()));
         } else {
            builder.append(entry.getValue()).append("x ").append(((ShopItem)entry.getKey()).getDisplayname());
         }

         builder.append("§r");
         if (includeItemPath) {
            builder.append("(").append(((ShopItem)entry.getKey()).getItemPath()).append(")");
         }

         if (!withoutGraySuffix) {
            builder.append("§7");
         }

         if (itemIndex != items.size() - 1) {
            builder.append(", ");
         }

         itemIndex++;
      }

      return builder.toString();
   }

   private String getCurrencyDisplay(String separator, Map<EcoType, Double> prices, boolean withoutColorSuffix) {
      String lastColors = ChatColor.getLastColors(separator);
      StringBuilder builder = new StringBuilder();
      int priceIndex = 0;

      for (Entry<EcoType, Double> entry : prices.entrySet()) {
         builder.append(this.plugin.formatPrice((EcoType)entry.getKey(), (Double)entry.getValue()));
         builder.append("§r");
         if (!withoutColorSuffix) {
            builder.append(lastColors);
         }

         if (priceIndex != prices.size() - 1) {
            builder.append(", ");
         }

         priceIndex++;
      }

      return builder.toString();
   }

   @Override
   public Inventory createInventory(InventoryHolder holder, int size, Translatable title) {
      return Bukkit.createInventory(holder, size, (String)title.get());
   }

   @Override
   public void setRawDisplayName(ItemMeta itemMeta, String name) {
      itemMeta.setDisplayName(name);
   }

   @Override
   public void setDisplayName(ItemMeta itemMeta, Translatable displayName) {
      itemMeta.setDisplayName((String)displayName.get());
   }

   @Override
   public String getRawDisplayName(ItemMeta itemMeta) {
      return itemMeta.getDisplayName();
   }

   @Override
   public Translatable getDisplayName(ItemMeta itemMeta) {
      return new TranslatableRaw(itemMeta.getDisplayName());
   }

   @Override
   public String getRawItemName(ItemMeta itemMeta) {
      return itemMeta.getItemName();
   }

   @Override
   public void setRawLore(ItemMeta itemMeta, List<String> loreLines) {
      itemMeta.setLore(loreLines);
   }

   @Override
   public void setLore(ItemMeta itemMeta, List<Translatable> lore) {
      itemMeta.setLore(lore.stream().map(element -> (String)element.get()).collect(Collectors.toList()));
   }

   @Override
   public void addLore(ItemMeta itemMeta, Translatable line) {
      List<String> loreLines = itemMeta.hasLore() ? itemMeta.getLore() : new ArrayList<>();
      loreLines.add(line.getLegacy());
      itemMeta.setLore((List)loreLines);
   }

   @Override
   public List<String> getRawLore(ItemMeta itemMeta) {
      return itemMeta.getLore();
   }

   @Override
   public List<Translatable> getLore(ItemMeta itemMeta) {
      return itemMeta.getLore().stream().map(TranslatableRaw::new).collect(Collectors.toList());
   }

   @Override
   public void broadcast(Translatable message) {
      this.plugin.getServer().broadcastMessage(config.prefix + message.get());
   }

   @Override
   public void logDevDebugMessage(Translatable message) {
      this.logger.sendMessage("§8[§6DEBUG§8]§r: " + message.get());
   }

   @Override
   public void logPlayerTransaction(Translatable message) {
      this.logger.sendMessage(config.prefix + message.get());
   }

   @Override
   public void logPlayerTransaction(String playerName) {
      this.logger.sendMessage(config.prefix + playerName);
   }

   @Override
   public void infoMessage(Translatable message) {
      this.logger.sendMessage("§8[§3OnyxShop§8]§r " + "§8[§7INFO§8]§r: " + message.get());
   }

   @Override
   public void logDebugMessage(Translatable message) {
      this.logger.sendMessage("§8[§3OnyxShop§8]§r " + "§8[§6DEBUG§8]§r: " + message.get());
   }

   @Override
   public void warnMessage(Translatable message) {
      this.logger.sendMessage("§8[§3OnyxShop§8]§r " + "§8[§cWARN§8]§r: " + message.get());
   }

   @Override
   public void errorMessage(Translatable message) {
      this.logger.sendMessage("§8[§3OnyxShop§8]§r " + "§8[§4ERROR§8]§r: " + message.get());
   }

   @Override
   public void infoLegacyMessage(String message) {
      this.logger.sendMessage("§8[§3OnyxShop§8]§r " + "§8[§7INFO§8]§r: " + message);
   }

   @Override
   public void logLegacyDebugMessage(String message) {
      this.logger.sendMessage("§8[§3OnyxShop§8]§r " + "§8[§6DEBUG§8]§r: " + message);
   }

   @Override
   public void warnLegacyMessage(String message) {
      this.logger.sendMessage("§8[§3OnyxShop§8]§r " + "§8[§cWARN§8]§r: " + message);
   }

   @Override
   public void errorLegacyMessage(String message) {
      this.logger.sendMessage("§8[§3OnyxShop§8]§r " + "§8[§4ERROR§8]§r: " + message);
   }

   @Override
   public void infoMessage(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         this.sendLegacy((Player)recipient, ChatColor.GREEN.toString() + text.get());
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage("§8[§3OnyxShop§8]§r " + "§8[§7INFO§8]§r: " + text.get());
      }
   }

   @Override
   public void warnMessage(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         this.sendLegacy((Player)recipient, ChatColor.RED.toString() + text.get());
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage("§8[§3OnyxShop§8]§r " + "§8[§cWARN§8]§r: " + text.get());
      }
   }

   @Override
   public void errorMessage(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         this.sendLegacy((Player)recipient, ChatColor.RED.toString() + text.get());
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage("§8[§3OnyxShop§8]§r " + "§8[§4ERROR§8]§r: " + text.get());
      }
   }

   @Override
   public void infoLegacyMessage(Object recipient, String message) {
      if (recipient instanceof Player) {
         this.sendLegacy((Player)recipient, ChatColor.GREEN + message);
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage("§8[§3OnyxShop§8]§r " + "§8[§7INFO§8]§r: " + message);
      }
   }

   @Override
   public void infoLegacyMessageWithoutPrefix(Object recipient, String message) {
      if (recipient instanceof Player) {
         ((Player)recipient).sendMessage(ChatColor.GREEN + message);
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage((String)message);
      }
   }

   @Override
   public void warnLegacyMessage(Object recipient, String message) {
      if (recipient instanceof Player) {
         this.sendLegacy((Player)recipient, ChatColor.RED + message);
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage("§8[§3OnyxShop§8]§r " + "§8[§cWARN§8]§r: " + message);
      }
   }

   @Override
   public void errorLegacyMessage(Object recipient, String message) {
      if (recipient instanceof Player) {
         this.sendLegacy((Player)recipient, ChatColor.RED + message);
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage("§8[§3OnyxShop§8]§r " + "§8[§4ERROR§8]§r: " + message);
      }
   }

   /** Cached chat prefix; refreshed by {@link #update()} from the language file. */
   private static final class Config {
      public final String info = "§8[§7INFO§8]§r: ";
      public final String debug = "§8[§6DEBUG§8]§r: ";
      public final String warn = "§8[§cWARN§8]§r: ";
      public final String error = "§8[§4ERROR§8]§r: ";
      public final String consolePrefix = "§8[§3OnyxShop§8]§r ";
      public String prefix;

      private Config() {
      }

      public void update() {
         this.prefix = Lang.SHOP_PREFIX.get().get() + "§r";
      }
   }
}
