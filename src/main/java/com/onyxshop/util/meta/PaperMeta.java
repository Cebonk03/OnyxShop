package com.onyxshop.util.meta;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.files.lang.TranslatableComponent;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.AdventureUtil;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.MetaUtils;
import com.onyxshop.util.ServerInfo;
import com.onyxshop.util.Transaction;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Paper-native {@link MetaUtils} implementation. Dispatches item-name, lore and
 * inventory operations either to the Paper data-component API or to the legacy
 * Bukkit meta API, depending on {@code use-paper-meta} and the server version.
 *
 * <p>The backend is chosen once by {@link #update()}; after that both the
 * Paper and Bukkit delegates are effectively immutable. Chat output goes through
 * Adventure components, with {@link #COLOR_MAP} translating legacy color codes
 * to hex colors for the component path.</p>
 */
public class PaperMeta implements MetaUtils {
   public static final Map<Character, TextColor> COLOR_MAP = new HashMap<>();
   private static final Component RESET = ((TextComponent)((TextComponent)Component.text("").color(null)).decoration(TextDecoration.BOLD, false))
      .decoration(TextDecoration.ITALIC, false);
   private static final PaperMeta.Config config = new PaperMeta.Config();
   private final ConsoleCommandSender logger;
   private final OnyxShop plugin;
   private PaperMeta.Utils utils;

   public PaperMeta(OnyxShop plugin) {
      this.logger = plugin.getServer().getConsoleSender();
      this.plugin = plugin;
   }

   @Override
   public void update() {
      if (ConfigManager.getConfig().getBoolean("performance.use-paper-meta", true) && ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.v1_21_R2)) {
         this.utils = new PaperMeta.PaperUtils();
         this.plugin.paperMeta = true;
      } else {
         this.utils = new PaperMeta.BukkitUtils();
         this.plugin.paperMeta = false;
      }

      config.update();
   }

   private void send(Player player, Component component) {
      player.sendMessage(config.prefix.append(component));
   }

   @Override
   public void send(Player player, Translatable text) {
      player.sendMessage(config.prefix.append((Component)text.get()));
   }

   @Override
   public void send(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         ((Player)recipient).sendMessage(config.prefix.append((Component)text.get()));
      } else {
         ((CommandSender)recipient).sendMessage((Component)text.get());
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
      this.logger.sendMessage(text);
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
      String lastColors = ChatUtil.getAdventureUtils().getLastColors(template.toString().split("%amounttopay%")[0]);
      HoverEvent hoverEvent = HoverEvent.showText(ChatUtil.getAdventureUtils().formatLegacyAndMini("§7" + this.getItemDisplay("§7", items))).asHoverEvent();
      this.send(
         player,
         ((Component)template.replace("%items%", this.getItemDisplay(lastColors, items))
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
      return this.utils.createInventory(holder, size, title);
   }

   @Override
   public void setRawDisplayName(ItemMeta itemMeta, String name) {
      this.utils.setRawDisplayName(itemMeta, name);
   }

   @Override
   public void setDisplayName(ItemMeta itemMeta, Translatable displayName) {
      this.utils.setDisplayName(itemMeta, displayName);
   }

   @Override
   public String getRawDisplayName(ItemMeta itemMeta) {
      return this.utils.getRawDisplayName(itemMeta);
   }

   @Override
   public String getRawItemName(ItemMeta itemMeta) {
      return this.utils.getRawItemName(itemMeta);
   }

   @Override
   public Translatable getDisplayName(ItemMeta itemMeta) {
      return this.utils.getDisplayName(itemMeta);
   }

   /** Sets the item name component from a serialized Adventure JSON string. */
   public static ItemStack setDisplayname(ItemStack itemStack, String serializedComponent) {
      itemStack.setData(DataComponentTypes.ITEM_NAME, AdventureUtil.fromGson(serializedComponent).decoration(TextDecoration.ITALIC, false));
      return itemStack;
   }

   @Override
   public void setRawLore(ItemMeta itemMeta, List<String> loreLines) {
      this.utils.setRawLore(itemMeta, loreLines);
   }

   @Override
   public void setLore(ItemMeta itemMeta, List<Translatable> lore) {
      this.utils.setLore(itemMeta, lore);
   }

   @Override
   public void addLore(ItemMeta itemMeta, Translatable line) {
      this.utils.addLore(itemMeta, line);
   }

   @Override
   public List<String> getRawLore(ItemMeta itemMeta) {
      return this.utils.getRawLore(itemMeta);
   }

   @Override
   public List<Translatable> getLore(ItemMeta itemMeta) {
      return this.utils.getLore(itemMeta);
   }

   /** Replaces the lore with already-serialized Adventure JSON lines. */
   public static ItemStack setLore(ItemStack itemStack, ArrayList<String> serializedLores) {
      itemStack.setData(
         DataComponentTypes.LORE,
         ItemLore.lore(serializedLores.stream().map(element -> AdventureUtil.fromGson(element).decoration(TextDecoration.ITALIC, false)).collect(Collectors.toList()))
      );
      return itemStack;
   }

   /** Replaces the lore with legacy {@code §}-coded lines. */
   public static ItemStack setRawLore(ItemStack itemStack, ArrayList<String> legacyLores) {
      itemStack.setData(
         DataComponentTypes.LORE,
         ItemLore.lore(
            legacyLores.stream()
               .map(element -> ChatUtil.getAdventureUtils().formatLegacyAndMini(element).decoration(TextDecoration.ITALIC, false))
               .collect(Collectors.toList())
         )
      );
      return itemStack;
   }

   @Override
   public void broadcast(Translatable message) {
      this.plugin.getServer().broadcast(config.prefix.append((Component)message.get()));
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
         ((Player)recipient).sendMessage(config.prefix.color(COLOR_MAP.get('a')).append((Component)text.get()));
      } else {
         ((CommandSender)recipient).sendMessage(config.consolePrefix.append(config.info).append((Component)text.get()));
      }
   }

   @Override
   public void warnMessage(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         ((Player)recipient).sendMessage(config.prefix.color(COLOR_MAP.get('c')).append((Component)text.get()));
      } else {
         ((CommandSender)recipient).sendMessage(config.consolePrefix.append(config.warn).append((Component)text.get()));
      }
   }

   @Override
   public void errorMessage(Object recipient, Translatable text) {
      if (recipient instanceof Player) {
         ((Player)recipient).sendMessage(config.prefix.color(COLOR_MAP.get('c')).append((Component)text.get()));
      } else {
         ((CommandSender)recipient).sendMessage(config.consolePrefix.append(config.error).append((Component)text.get()));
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

   /** Legacy-meta backend used when the Paper data-component API is unavailable. */
   private static final class BukkitUtils implements PaperMeta.Utils {
      private BukkitUtils() {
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
         this.prefix = ((Component)Lang.SHOP_PREFIX.get().get()).append(PaperMeta.RESET);
      }
   }

   /**
    * Paper data-component backend. The reflective handles are resolved in the
    * static initializer; methods are thin wrappers around them.
    */
   private static final class PaperUtils implements PaperMeta.Utils {
      private static final Method GET_DISPLAYNAME;
      private static final Method SET_DISPLAYNAME;
      private static final Method GET_ITEMNAME;
      private static final Method GET_LORE;
      private static final Method SET_LORE;

      private PaperUtils() {
      }

      @Override
      public Inventory createInventory(InventoryHolder holder, int size, Translatable title) {
         return Bukkit.createInventory(holder, size, (Component)title.get());
      }

      @Override
      public void setRawDisplayName(ItemMeta itemMeta, String name) {
         try {
            SET_DISPLAYNAME.invoke(itemMeta, ChatUtil.getAdventureUtils().formatLegacyAndMini(name).decoration(TextDecoration.ITALIC, false));
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
         }
      }

      @Override
      public void setDisplayName(ItemMeta itemMeta, Translatable displayName) {
         try {
            SET_DISPLAYNAME.invoke(itemMeta, ((Component)displayName.get()).decoration(TextDecoration.ITALIC, false));
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
         }
      }

      @Override
      public String getRawDisplayName(ItemMeta itemMeta) {
         try {
            return AdventureUtil.serialize((Component)GET_DISPLAYNAME.invoke(itemMeta));
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
            return null;
         }
      }

      @Override
      public Translatable getDisplayName(ItemMeta itemMeta) {
         try {
            return new TranslatableComponent((Component)GET_DISPLAYNAME.invoke(itemMeta));
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
            return null;
         }
      }

      @Override
      public String getRawItemName(ItemMeta itemMeta) {
         try {
            return AdventureUtil.serialize((Component)GET_ITEMNAME.invoke(itemMeta));
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
            return null;
         }
      }

      @Override
      public void setRawLore(ItemMeta itemMeta, List<String> loreLines) {
         try {
            SET_LORE.invoke(
               itemMeta,
               loreLines.stream()
                  .map(element -> ChatUtil.getAdventureUtils().formatLegacyAndMini(element).decoration(TextDecoration.ITALIC, false))
                  .collect(Collectors.toList())
            );
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
         }
      }

      @Override
      public void setLore(ItemMeta itemMeta, List<Translatable> lore) {
         try {
            SET_LORE.invoke(itemMeta, lore.stream().map(element -> ((Component)element.get()).decoration(TextDecoration.ITALIC, false)).collect(Collectors.toList()));
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
         }
      }

      @Override
      public void addLore(ItemMeta itemMeta, Translatable line) {
         try {
            List<Component> lore = (List<Component>)GET_LORE.invoke(itemMeta);
            if (lore == null) {
               lore = new ArrayList();
            }

            lore.add(((Component)line.get()).decoration(TextDecoration.ITALIC, false));
            SET_LORE.invoke(itemMeta, lore);
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
         }
      }

      @Override
      public List<String> getRawLore(ItemMeta itemMeta) {
         try {
            List<Component> lore = (List<Component>)GET_LORE.invoke(itemMeta);
            if (lore == null) {
               lore = new ArrayList<>();
            }

            return lore.stream().map(element -> AdventureUtil.serialize(element)).collect(Collectors.toList());
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
            return null;
         }
      }

      @Override
      public List<Translatable> getLore(ItemMeta itemMeta) {
         try {
            List<Component> lore = (List<Component>)GET_LORE.invoke(itemMeta);
            if (lore == null) {
               lore = new ArrayList<>();
            }

            return lore.stream().map(TranslatableComponent::new).collect(Collectors.toList());
         } catch (InvocationTargetException | IllegalAccessException exception) {
            exception.printStackTrace();
            return null;
         }
      }

      static {
         try {
            SET_DISPLAYNAME = ItemMeta.class.getDeclaredMethod("displayName", Component.class);
            SET_DISPLAYNAME.setAccessible(true);
            GET_DISPLAYNAME = ItemMeta.class.getDeclaredMethod("displayName");
            GET_DISPLAYNAME.setAccessible(true);
            GET_ITEMNAME = ItemMeta.class.getDeclaredMethod("itemName");
            SET_LORE = ItemMeta.class.getDeclaredMethod("lore", List.class);
            SET_LORE.setAccessible(true);
            GET_LORE = ItemMeta.class.getDeclaredMethod("lore");
            GET_LORE.setAccessible(true);
         } catch (NoSuchMethodException exception) {
            throw new RuntimeException(exception);
         }
      }
   }

   /** Backend contract implemented by {@link BukkitUtils} and {@link PaperUtils}. */
   private interface Utils {
      Inventory createInventory(InventoryHolder holder, int size, Translatable title);

      void setRawDisplayName(ItemMeta itemMeta, String name);

      void setDisplayName(ItemMeta itemMeta, Translatable displayName);

      String getRawDisplayName(ItemMeta itemMeta);

      Translatable getDisplayName(ItemMeta itemMeta);

      String getRawItemName(ItemMeta itemMeta);

      void setRawLore(ItemMeta itemMeta, List<String> loreLines);

      void setLore(ItemMeta itemMeta, List<Translatable> lore);

      void addLore(ItemMeta itemMeta, Translatable line);

      List<String> getRawLore(ItemMeta itemMeta);

      List<Translatable> getLore(ItemMeta itemMeta);
   }
}
