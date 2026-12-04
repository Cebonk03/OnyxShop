package com.onyxshop.util.meta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.files.lang.TranslatableComponent;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.AdventureUtil;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.MetaUtils;
import com.onyxshop.util.Transaction;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.platform.bukkit.BukkitAudiences;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Adventure-based {@link MetaUtils} implementation. All chat output goes through
 * {@link BukkitAudiences} as Adventure components; item names and lore are still
 * written through the legacy {@link ItemMeta} setters.
 *
 * <p>{@link BukkitAudiences} is created in the constructor and must be closed on
 * plugin disable by the owner. The {@link #COLOR_MAP} legacy-to-hex table is
 * populated once in the static initializer.</p>
 */
public class AdventureMeta implements MetaUtils {
   public static final Map<Character, TextColor> COLOR_MAP = new HashMap<>();
   private static final Component RESET = ((TextComponent)((TextComponent)Component.text("").color(null)).decoration(TextDecoration.BOLD, false))
      .decoration(TextDecoration.ITALIC, false);
   private static final AdventureMeta.Config config = new AdventureMeta.Config();
   private final BukkitAudiences audiences;
   private final Audience logger;
   private final OnyxShop plugin;

   public AdventureMeta(OnyxShop plugin) {
      this.audiences = BukkitAudiences.create(plugin);
      this.logger = this.audiences.sender(plugin.getServer().getConsoleSender());
      this.plugin = plugin;
   }

   @Override
   public void update() {
      config.update();
   }

   private void send(Player player, Component component) {
      this.audiences.player(player).sendMessage(config.prefix.append(component));
   }

   @Override
   public void send(Player player, Translatable text) {
      this.audiences.player(player).sendMessage(config.prefix.append((Component)text.get()));
   }

   @Override
   public void send(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         this.audiences.player((Player)recipient).sendMessage(config.prefix.append((Component)text.get()));
      } else {
         this.audiences.sender((CommandSender)recipient).sendMessage((Component)text.get());
      }
   }

   @Override
   public void send(Translatable text) {
      this.logger.sendMessage((Component)text.get());
   }

   @Override
   public void sendLegacy(Player player, String playerName) {
      player.sendMessage(AdventureUtil.toLegacy(config.prefix) + playerName);
   }

   @Override
   public void sendLegacy(Object recipient, String message) {
      if (recipient instanceof Player) {
         ((Player)recipient).sendMessage(AdventureUtil.toLegacy(config.prefix) + message);
      } else {
         ((CommandSender)recipient).sendMessage(message);
      }
   }

   @Override
   public void sendLegacy(String text) {
      this.plugin.getServer().getConsoleSender().sendMessage(text);
   }

   @Override
   public void sendTransactionMessage(Player player, int itemAmount, double price, ShopItem shopItem, Transaction.Mode mode, Transaction.Type type, boolean fromCommand) {
      this.sendTransactionMessage(player, itemAmount, Collections.singletonMap(shopItem.getEcoType(), price), shopItem, mode, type, fromCommand);
   }

   @Override
   public void sendTransactionMessage(
      Player player, int itemAmount, Map<EcoType, Double> prices, ShopItem shopItem, Transaction.Mode mode, Transaction.Type type, boolean fromCommand
   ) {
      Translatable template = mode == Transaction.Mode.BUY
         ? (fromCommand ? Lang.PAY_CONFIRMATION_COMMAND.get(player) : Lang.PAY_CONFIRMATION.get(player))
         : (fromCommand ? Lang.SELL_CONFIRMATION_COMMAND.get(player) : Lang.SELL_CONFIRMATION.get(player));
      String lastColors = ChatUtil.getAdventureUtils().getLastColors(template.toString().split("%material%")[0]);
      this.send(
         player,
         (Component)template.replace("%amounttopay%", this.getCurrencyDisplay(lastColors, prices))
            .replace("%amount%", String.valueOf(itemAmount))
            .replace(
               "%material%",
               (
                     shopItem instanceof ShopItem.Shulker
                        ? this.translate(shopItem)
                           + ChatColor.GRAY
                           + ((ShopItem.Shulker)shopItem)
                              .getContents()
                              .entrySet()
                              .stream()
                              .map(contentEntry -> contentEntry.getValue() + "x " + this.translate(contentEntry.getKey()) + ChatColor.GRAY)
                              .collect(Collectors.toList())
                        : this.translate(shopItem)
                  )
                  + lastColors
            )
            .get()
      );
   }

   private String translate(ShopItem shopItem) {
      return shopItem.hasCustomName() ? shopItem.getDisplayname() : "<lang:" + shopItem.getTranslationKey() + ">";
   }

   @Override
   public void sendTransactionMessage(Player player, int itemAmount, Map<EcoType, Double> prices, Map<ShopItem, Integer> items, Transaction.Type type) {
      Translatable template = Lang.SELL_CONFIRMATION_MULTIPLE_ITEMS.get(player);
      String lastColors = ChatUtil.getAdventureUtils().getLastColors(template.toString().split("%items%")[0]);
      String itemDisplay = this.getItemDisplay(lastColors, items);
      HoverEvent hoverEvent = HoverEvent.showText(ChatUtil.getAdventureUtils().formatLegacyAndMini("§7" + this.getItemDisplay("§7", items))).asHoverEvent();
      this.send(
         player,
         ((Component)template.replace("%items%", itemDisplay)
               .replace("%amount%", String.valueOf(itemAmount))
               .replace("%amounttopay%", this.getCurrencyDisplay(lastColors, prices))
               .get())
            .hoverEvent(hoverEvent)
      );
   }

   private String getItemDisplay(String separator, Map<ShopItem, Integer> items) {
      StringBuilder builder = new StringBuilder();
      int itemIndex = 0;

      for (Entry<ShopItem, Integer> entry : items.entrySet()) {
         if (entry.getKey() instanceof ShopItem.Shulker) {
            Map<ShopItem, Integer> contents = ((ShopItem.Shulker)entry.getKey()).getContents();
            builder.append(entry.getValue()).append("x ").append(this.translate((ShopItem)entry.getKey()));
            builder.append(contents.entrySet().stream().map(contentEntry -> contentEntry.getValue() + "x " + this.translate((ShopItem)contentEntry.getKey())).collect(Collectors.toList()));
         } else {
            builder.append(entry.getValue()).append("x ").append(this.translate((ShopItem)entry.getKey()));
         }

         builder.append(separator);
         if (itemIndex != items.size() - 1) {
            builder.append(", ");
         }

         itemIndex++;
      }

      return builder.toString();
   }

   private String getCurrencyDisplay(String separator, Map<EcoType, Double> prices) {
      StringBuilder builder = new StringBuilder();
      int priceIndex = 0;

      for (Entry<EcoType, Double> entry : prices.entrySet()) {
         builder.append(this.plugin.formatPrice(entry.getKey(), entry.getValue()));
         builder.append(separator);
         if (priceIndex != prices.size() - 1) {
            builder.append(", ");
         }

         priceIndex++;
      }

      return builder.toString();
   }

   @Override
   public Inventory createInventory(InventoryHolder holder, int size, Translatable title) {
      return Bukkit.createInventory(holder, size, title.getLegacy());
   }

   @Override
   public void setRawDisplayName(ItemMeta itemMeta, String name) {
      itemMeta.setDisplayName(name);
   }

   @Override
   public void setDisplayName(ItemMeta itemMeta, Translatable displayName) {
      itemMeta.setDisplayName(displayName.getLegacy());
   }

   @Override
   public String getRawDisplayName(ItemMeta itemMeta) {
      return itemMeta.getDisplayName();
   }

   @Override
   public Translatable getDisplayName(ItemMeta itemMeta) {
      return new TranslatableComponent(itemMeta.getDisplayName());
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
      itemMeta.setLore(lore.stream().map(Translatable::getLegacy).collect(Collectors.toList()));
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
      return itemMeta.getLore().stream().map(TranslatableComponent::new).collect(Collectors.toList());
   }

   @Override
   public void broadcast(Translatable message) {
      this.audiences.all().sendMessage(config.prefix.append((Component)message.get()));
   }

   @Override
   public void logDevDebugMessage(Translatable message) {
      this.logger.sendMessage(config.consolePrefix.append(config.debug).append((Component)message.get()));
   }

   @Override
   public void logPlayerTransaction(Translatable message) {
      this.logger.sendMessage(config.prefix.append((Component)message.get()));
   }

   @Override
   public void logPlayerTransaction(String playerName) {
      this.logger.sendMessage(config.prefix.append(Component.text(playerName)));
   }

   @Override
   public void infoMessage(Translatable message) {
      this.logger.sendMessage(config.consolePrefix.append(config.info).append((Component)message.get()));
   }

   @Override
   public void logDebugMessage(Translatable message) {
      this.logger.sendMessage(config.consolePrefix.append(config.debug).append((Component)message.get()));
   }

   @Override
   public void warnMessage(Translatable message) {
      this.logger.sendMessage(config.consolePrefix.append(config.warn).append((Component)message.get()));
   }

   @Override
   public void errorMessage(Translatable message) {
      this.logger.sendMessage(config.consolePrefix.append(config.error).append((Component)message.get()));
   }

   @Override
   public void infoLegacyMessage(String message) {
      this.logger.sendMessage(config.consolePrefix.append(config.info).append(Component.text(message)));
   }

   @Override
   public void logLegacyDebugMessage(String message) {
      this.logger.sendMessage(config.consolePrefix.append(config.debug).append(Component.text(message)));
   }

   @Override
   public void warnLegacyMessage(String message) {
      this.logger.sendMessage(config.consolePrefix.append(config.warn).append(Component.text(message)));
   }

   @Override
   public void errorLegacyMessage(String message) {
      this.logger.sendMessage(config.consolePrefix.append(config.error).append(Component.text(message)));
   }

   @Override
   public void infoMessage(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         this.audiences.player((Player)recipient).sendMessage(config.prefix.color(COLOR_MAP.get('a')).append((Component)text.get()));
      } else {
         this.audiences.sender((CommandSender)recipient).sendMessage(config.consolePrefix.append(config.info).append((Component)text.get()));
      }
   }

   @Override
   public void warnMessage(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         this.audiences.player((Player)recipient).sendMessage(config.prefix.color(COLOR_MAP.get('c')).append((Component)text.get()));
      } else {
         this.audiences.sender((CommandSender)recipient).sendMessage(config.consolePrefix.append(config.warn).append((Component)text.get()));
      }
   }

   @Override
   public void errorMessage(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         this.audiences.player((Player)recipient).sendMessage(config.prefix.color(COLOR_MAP.get('c')).append((Component)text.get()));
      } else {
         this.audiences.sender((CommandSender)recipient).sendMessage(config.consolePrefix.append(config.error).append((Component)text.get()));
      }
   }

   @Override
   public void infoLegacyMessage(Object recipient, String message) {
      if (recipient instanceof Player) {
         ((Player)recipient).sendMessage(AdventureUtil.toLegacy(config.prefix) + ChatColor.GREEN + message);
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage(AdventureUtil.toLegacy(config.consolePrefix.append(config.info)) + message);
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
         ((Player)recipient).sendMessage(AdventureUtil.toLegacy(config.prefix) + ChatColor.RED + message);
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage(AdventureUtil.toLegacy(config.consolePrefix.append(config.warn)) + message);
      }
   }

   @Override
   public void errorLegacyMessage(Object recipient, String message) {
      if (recipient instanceof Player) {
         ((Player)recipient).sendMessage(AdventureUtil.toLegacy(config.prefix) + ChatColor.RED + message);
      } else if (recipient instanceof CommandSender) {
         ((CommandSender)recipient).sendMessage(AdventureUtil.toLegacy(config.consolePrefix.append(config.error)) + message);
      }
   }

   static {
      COLOR_MAP.put('0', TextColor.fromHexString("#000000"));
      COLOR_MAP.put('1', TextColor.fromHexString("#0000AA"));
      COLOR_MAP.put('2', TextColor.fromHexString("#00AA00"));
      COLOR_MAP.put('3', TextColor.fromHexString("#00AAAA"));
      COLOR_MAP.put('4', TextColor.fromHexString("#AA0000"));
      COLOR_MAP.put('5', TextColor.fromHexString("#AA00AA"));
      COLOR_MAP.put('6', TextColor.fromHexString("#FFAA00"));
      COLOR_MAP.put('7', TextColor.fromHexString("#A9A9A9"));
      COLOR_MAP.put('8', TextColor.fromHexString("#555555"));
      COLOR_MAP.put('9', TextColor.fromHexString("#5555FF"));
      COLOR_MAP.put('a', TextColor.fromHexString("#55FF55"));
      COLOR_MAP.put('b', TextColor.fromHexString("#55FFFF"));
      COLOR_MAP.put('c', TextColor.fromHexString("#FF5555"));
      COLOR_MAP.put('d', TextColor.fromHexString("#FF55FF"));
      COLOR_MAP.put('e', TextColor.fromHexString("#FFFF55"));
      COLOR_MAP.put('f', TextColor.fromHexString("#FFFFFF"));
   }

   /** Cached chat prefixes; refreshed by {@link #update()} from the language file. */
   private static final class Config {
      public final Component info = ChatUtil.getAdventureUtils().formatLegacyAndMini("§8[§7INFO§8]§r: ");
      public final Component debug = ChatUtil.getAdventureUtils().formatLegacyAndMini("§8[§6DEBUG§8]§r: ");
      public final Component warn = ChatUtil.getAdventureUtils().formatLegacyAndMini("§8[§cWARN§8]§r: ");
      public final Component error = ChatUtil.getAdventureUtils().formatLegacyAndMini("§8[§4ERROR§8]§r: ");
      public final Component consolePrefix = ChatUtil.getAdventureUtils().formatLegacyAndMini("§8[§3OnyxShop§8]§r ");
      public Component prefix;

      private Config() {
      }

      public void update() {
         this.prefix = ((Component)Lang.SHOP_PREFIX.get().get()).append(AdventureMeta.RESET);
      }
   }
}
