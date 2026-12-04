package com.onyxshop.methodes;

import github.scarsz.discordsrv.DiscordSRV;
import java.util.Collections;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.files.lang.TranslatableRaw;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.DiscordSRVProvider;
import com.onyxshop.util.BukkitMeta;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.ReflectUtil;
import com.onyxshop.util.Transaction;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

/**
 * Static facade over the active {@link com.onyxshop.util.MetaUtils} implementation for all
 * plugin-facing messaging: chat, titles, broadcasts, transaction confirmations and debug logs.
 * Holds the plugin reference and the config-derived logging flags; call {@link #init()} once
 * after configuration load. State is static, so this class is not safe to reconfigure while
 * other threads are sending messages.
 */
public class SendMessage {
   private static OnyxShop plugin;
   private static boolean logPlayerTransactions;
   private static boolean logTransactions;
   private static boolean devDebug;
   private static boolean advancedTransactionStore;
   private static boolean onScreenTitle;
   private static boolean debug;
   private static DiscordSRVProvider discordSRV;
   public static final Translatable EMPTY = new TranslatableRaw("");
   private static String RESET;

   public SendMessage(OnyxShop plugin) {
      SendMessage.plugin = plugin;
   }

   /**
    * Builds a translatable from a raw string using the platform-appropriate implementation
    * (Bukkit legacy message on Spigot, Paper component on Paper).
    */
   public static Translatable fromConfig(String rawText) {
      return (Translatable)(plugin.getMetaUtils() instanceof BukkitMeta
         ? new TranslatableRaw(rawText)
         : (Translatable)ReflectUtil.getPaperFeature("files.lang.TranslatableComponent", rawText));
   }

   public static void init() {
      if (ConfigManager.getConfig().getBoolean("log-player-transactions", true)) {
         logPlayerTransactions = true;
      }

      if (ConfigManager.getConfig().getBoolean("transaction-log", true)) {
         logTransactions = true;
      }

      if (ConfigManager.getConfig().getBoolean("advanced-transaction-log", true)) {
         advancedTransactionStore = true;
      }

      if (ConfigManager.getConfig().getBoolean("on-screen-title", true)) {
         onScreenTitle = true;
      }

      if (ConfigManager.getConfig().getBoolean("enable-discordsrv-hook") && plugin.getServer().getPluginManager().getPlugin("DiscordSRV") != null) {
         if (DiscordSRV.isReady) {
            discordSRV = new DiscordSRVProvider(plugin, ConfigManager.getConfig().getConfigurationSection("discordsrv-transactions"));
         } else {
            DiscordSRV.api.subscribe(discordSRV = new DiscordSRVProvider(plugin));
            infoMessage("Waiting for DiscordSRV to initialize...");
         }
      }

      if (ConfigManager.getConfig().getBoolean("debug")) {
         debug = true;
      }

      if (ConfigManager.getConfig().getBoolean("dev-debug")) {
         devDebug = true;
      }

      RESET = ChatUtil.getAdventureUtils() != null ? "<white>" : "§f";
      plugin.getTransactionLog().setup();
   }

   /**
    * @param quantity number of items moved
    * @param amount total money involved for this transaction's single economy type
    * @param commandInvocation selects the {@code *-COMMAND} confirmation wording
    */
   public static void sendTransactionMessage(Player player, int quantity, double amount, ShopItem shopItem, Transaction.Mode mode, Transaction.Type type, boolean commandInvocation) {
      sendTransactionMessage(player, quantity, Collections.singletonMap(shopItem.getEcoType(), amount), shopItem, mode, type, commandInvocation);
   }

   /**
    * Routes a single-item transaction confirmation to chat, the transaction log, DiscordSRV and
    * the optional on-screen title. Side effects run in the caller's thread except the Discord log,
    * which is dispatched asynchronously.
    *
    * @param quantity number of items moved
    * @param pricesByEcoType money per economy type
    * @param commandInvocation selects the {@code *-COMMAND} confirmation wording
    */
   public static void sendTransactionMessage(
      Player player, int quantity, Map<EcoType, Double> pricesByEcoType, ShopItem shopItem, Transaction.Mode mode, Transaction.Type type, boolean commandInvocation
   ) {
      if (shopItem.transactionMessage()) {
         plugin.getMetaUtils().sendTransactionMessage(player, quantity, pricesByEcoType, shopItem, mode, type, commandInvocation);
      }

      Translatable template = Lang.PLAYER_MADE_TRANSACTION.get();
      String lastColors = ChatUtil.getLastColors(template.toString().split("%material%")[0]);
      if (lastColors.isEmpty()) {
         lastColors = RESET;
      }

      String formattedMessage = lastColors;
      logPlayerTransaction(
         template.replace("%playername%", player.getName())
            .replace("%player_displayname%", plugin.getDisplayName(player))
            .replace("%bought/sold%", mode.getName())
            .replace("%amount%", String.valueOf(quantity))
            .replace(
               "%material%",
               shopItem instanceof ShopItem.Shulker
                  ? shopItem.getDisplayname()
                     + formattedMessage
                     + "("
                     + shopItem.getItemPath()
                     + ")"
                     + ((ShopItem.Shulker)shopItem)
                        .getContents()
                        .entrySet()
                        .stream()
                        .map(entry -> entry.getValue() + "x " + entry.getKey().getDisplayname() + formattedMessage + "(" + entry.getKey().getItemPath() + ")")
                        .collect(Collectors.toList())
                  : shopItem.getDisplayname() + formattedMessage + "(" + shopItem.getItemPath() + ")"
            )
            .replace("%amountofmoney%", getCurrencyDisplay(formattedMessage, pricesByEcoType, true))
            .replace("%buy/sell-method%", type.getName())
      );
      if (discordSRV != null && discordSRV.enabled && shopItem.transactionMessage()) {
         plugin.runTaskAsync(
            () -> discordSRV.logTransaction(player, quantity, mode.getName(), shopItem.getDisplayname(), getCurrencyDisplay(formattedMessage, pricesByEcoType, false))
         );
      }

      if (onScreenTitle && (type == Transaction.Type.SELL_ALL_COMMAND || type == Transaction.Type.SELL_GUI_SCREEN || shopItem.isCloseMenu())) {
         sendTitle(player, mode, pricesByEcoType);
      }

      if (advancedTransactionStore) {
         plugin.getTransactionLog().log(player.getUniqueId(), shopItem, pricesByEcoType, quantity, mode, type);
      }

      plugin.getSoundEffects().completeTransaction(player, mode);
   }

   /**
    * Routes a multi-item sell confirmation (bulk sell) to chat, the log, DiscordSRV and the
    * on-screen title.
    *
    * @param pricesByEcoType money per economy type
    * @param itemCounts sold items mapped to their quantities
    */
   public static void sendTransactionMessage(Player player, int quantity, Map<EcoType, Double> pricesByEcoType, Map<ShopItem, Integer> itemCounts, Transaction.Type type) {
      plugin.getMetaUtils().sendTransactionMessage(player, quantity, pricesByEcoType, itemCounts, type);
      Translatable template = Lang.PLAYER_MADE_TRANSACTION_MULTIPLE_ITEMS.get();
      String lastColors = ChatUtil.getLastColors(template.toString().split("%items%")[0]);
      if (lastColors.isEmpty()) {
         lastColors = RESET;
      }

      String formattedMessage = lastColors;
      logPlayerTransaction(
         template.replace("%playername%", player.getName())
            .replace("%player_displayname%", plugin.getDisplayName(player))
            .replace("%bought/sold%", Lang.SOLD.get().toString())
            .replace("%items%", getItemDisplay(formattedMessage, itemCounts, true))
            .replace("%amountofmoney%", getCurrencyDisplay(formattedMessage, pricesByEcoType, true))
            .replace("%buy/sell-method%", type.getName())
      );
      if (discordSRV != null && discordSRV.enabled) {
         plugin.runTaskAsync(
            () -> discordSRV.logTransaction(
                  player, quantity, Lang.SOLD.get().getLegacy(), getItemDisplay(formattedMessage, itemCounts, false), getCurrencyDisplay(formattedMessage, pricesByEcoType, false)
               )
         );
      }

      if (onScreenTitle) {
         sendTitle(player, pricesByEcoType);
      }

      if (advancedTransactionStore) {
         plugin.getTransactionLog().log(player.getUniqueId(), itemCounts, pricesByEcoType, quantity, Transaction.Mode.SELL, type);
      }

      plugin.getSoundEffects().completeTransaction(player, Transaction.Mode.getFromType(type));
   }

   /**
    * Formats sold items as {@code <count>x <display name>}. Shulker boxes also list their
    * contents, and when {@code showItemPaths} is set the config path is appended for debugging.
    */
   private static String getItemDisplay(String colorPrefix, Map<ShopItem, Integer> itemCounts, boolean showItemPaths) {
      StringBuilder builder = new StringBuilder();
      int itemIndex = 0;

      for (Entry<ShopItem, Integer> entry : itemCounts.entrySet()) {
         if (entry.getKey() instanceof ShopItem.Shulker) {
            Map<ShopItem, Integer> contents = ((ShopItem.Shulker)entry.getKey()).getContents();
            builder.append(entry.getValue()).append("x ").append(((ShopItem)entry.getKey()).getDisplayname());
            builder.append(
               contents.entrySet()
                  .stream()
                  .map(contentEntry -> contentEntry.getValue() + "x " + ((ShopItem)contentEntry.getKey()).getDisplayname())
                  .collect(Collectors.toList())
            );
         } else {
            builder.append(entry.getValue()).append("x ").append(((ShopItem)entry.getKey()).getDisplayname());
         }

         if (showItemPaths) {
            if (colorPrefix != null) {
               builder.append(colorPrefix);
            }

            builder.append("(").append(((ShopItem)entry.getKey()).getItemPath()).append(")");
         }

         if (itemIndex != itemCounts.size() - 1) {
            builder.append(", ");
         }

         itemIndex++;
      }

      return builder.toString();
   }

   /**
    * Formats prices per economy type. When {@code appendColorCodes} is set, {@code colorPrefix}
    * is re-inserted after each formatted price so subsequent message keeps the chat colour.
    */
   private static String getCurrencyDisplay(String colorPrefix, Map<EcoType, Double> pricesByEcoType, boolean appendColorCodes) {
      StringBuilder builder = new StringBuilder();
      int priceIndex = 0;

      for (Entry entry : pricesByEcoType.entrySet()) {
         builder.append(plugin.formatPrice((EcoType)entry.getKey(), (Double)entry.getValue()));
         if (appendColorCodes) {
            builder.append(colorPrefix);
         }

         if (priceIndex != pricesByEcoType.size() - 1) {
            builder.append(", ");
         }

         priceIndex++;
      }

      return builder.toString();
   }

   private static void sendTitle(Player player, Map<EcoType, Double> pricesByEcoType) {
      sendTitle(player, null, pricesByEcoType);
   }

   private static void sendTitle(Player player, Transaction.Mode mode, Map<EcoType, Double> pricesByEcoType) {
      String title = mode != null && mode != Transaction.Mode.SELL
         ? Lang.ON_SCREEN_TITLE_BOUGHT.get(player).getLegacy()
         : Lang.ON_SCREEN_TITLE_SOLD.get(player).getLegacy();
      String lastColors = ChatColor.getLastColors(title.split("%price%")[0]);
      if (lastColors.isEmpty()) {
         lastColors = "§r";
      }

      player.sendTitle(title.replace("%price%", getCurrencyDisplay(lastColors, pricesByEcoType, true)), "");
   }

   public static void sendMessage(Object recipient, Translatable message) {
      plugin.getMetaUtils().send(recipient, message);
   }

   public static void sendMessage(Object recipient, String message) {
      plugin.getMetaUtils().sendLegacy(recipient, message);
   }

   public static void chatToPlayer(Player player, Translatable message) {
      plugin.getMetaUtils().send(player, message.get(player));
   }

   public static void chatToPlayer(Player player, String message) {
      plugin.getMetaUtils().sendLegacy(player, message);
   }

   public static void chatToPlayer(Player player, TextComponent textComponent) {
      TextComponent prefixedComponent = new TextComponent(TextComponent.fromLegacyText(Lang.SHOP_PREFIX.get(player).getLegacy()));
      prefixedComponent.addExtra(textComponent);
      player.spigot().sendMessage(prefixedComponent);
   }

   public static void broadcastMessage(Translatable message) {
      plugin.getMetaUtils().broadcast(message);
   }

   public static void logDebugMessage(String message) {
      if (debug) {
         plugin.getMetaUtils().logLegacyDebugMessage(message);
      }
   }

   public static void logDebugMessage(Translatable message) {
      if (debug) {
         plugin.getMetaUtils().logDebugMessage(message);
      }
   }

   public static void logDevDebugMessage(String message) {
      if (devDebug) {
         plugin.getMetaUtils().logLegacyDebugMessage(message);
      }
   }

   public static void logDevDebugMessage(Translatable message) {
      if (devDebug) {
         plugin.getMetaUtils().logDevDebugMessage(message);
      }
   }

   public static void logPlayerTransaction(Translatable message) {
      if (logPlayerTransactions) {
         plugin.getMetaUtils().logPlayerTransaction(message);
      }

      if (logTransactions) {
         plugin.getTransactionLog().log(ChatUtil.stripColor(message.toString()));
      }
   }

   public static void infoMessage(String message) {
      plugin.getMetaUtils().infoLegacyMessage(message);
   }

   public static void infoMessage(Translatable message) {
      plugin.getMetaUtils().infoMessage(message);
   }

   public static void infoMessage(Object recipient, String message) {
      plugin.getMetaUtils().infoLegacyMessage(recipient, message);
   }

   public static void infoMessageWithoutPrefix(Object recipient, String message) {
      plugin.getMetaUtils().infoLegacyMessageWithoutPrefix(recipient, message);
   }

   public static void infoMessage(Object recipient, Translatable message) {
      plugin.getMetaUtils().infoMessage(recipient, message);
   }

   public static void warnMessage(String message) {
      plugin.getMetaUtils().warnLegacyMessage(message);
   }

   public static void warnMessage(Translatable message) {
      plugin.getMetaUtils().warnMessage(message);
   }

   public static void warnMessage(Object recipient, String message) {
      plugin.getMetaUtils().warnLegacyMessage(recipient, message);
   }

   public static void warnMessage(Object recipient, Translatable message) {
      plugin.getMetaUtils().warnMessage(recipient, message);
   }

   public static void errorMessage(String message) {
      plugin.getMetaUtils().errorLegacyMessage(message);
   }

   public static void errorMessage(Translatable message) {
      plugin.getMetaUtils().errorMessage(message);
   }

   public static void errorMessage(Object recipient, String message) {
      plugin.getMetaUtils().errorLegacyMessage(recipient, message);
   }

   public static void errorMessage(Object recipient, Translatable message) {
      plugin.getMetaUtils().errorMessage(recipient, message);
   }

   public static void errorItemShops(String itemId) {
      if (debug) {
         warnMessage(Lang.ITEMS_PATH_IN_SHOPS_CONFIG.get().replace("%location%", itemId));
      }
   }

   public static void errorShops(String section, String location) {
      warnMessage(Lang.ITEMS_LOCATION_IN_SHOPS.get().replace("%section%", section).replace("%location%", location));
   }

   public static void errorItemConfig(String itemId) {
      warnMessage(Lang.ITEMS_PATH_IN_CONFIG.get().replace("%location%", itemId));
   }

   public static void errorItemSections(String itemId) {
      if (debug) {
         warnMessage(Lang.ITEMS_PATH_IN_SECTIONS_CONFIG.get().replace("%location%", itemId));
      }
   }

   public static void errorSections(String section, String location) {
      warnMessage(Lang.ITEMS_LOCATION_IN_SECTIONS.get().replace("%section%", section).replace("%location%", location));
   }
}
