package com.onyxshop.providers;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.api.Subscribe;
import github.scarsz.discordsrv.api.events.DiscordReadyEvent;
import github.scarsz.discordsrv.dependencies.jda.api.entities.EmbedType;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed.AuthorInfo;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed.Footer;
import github.scarsz.discordsrv.util.DiscordUtil;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * Embeds transaction notifications in Discord through DiscordSRV when the plugin is present.
 * Configuration is read from the {@code discord-srv.transactions} section of integrations.yml; when DiscordSRV is not
 * installed the provider stays disabled and every method is a no-op.
 */
public class DiscordSRVProvider {
   private final OnyxShop plugin;
   private TextChannel transactionChannel;
   public boolean enabled;
   private String raw;
   private String title;
   private String description;
   private String authorTitle;
   private String authorImage;
   private String footerTitle;
   private String footerImage;
   private String skinURL;
   private ArrayList<DiscordSRVProvider.Field> fields;
   private int color;

   public DiscordSRVProvider(OnyxShop plugin) {
      this.plugin = plugin;
   }

   public DiscordSRVProvider(OnyxShop plugin, ConfigurationSection section) {
      this.plugin = plugin;
      this.enabled = this.init(section);
   }

   public boolean init(ConfigurationSection section) {
      TextChannel textChannel = null;
      String channelInput = section.getString("channel");
      if (channelInput != null && !channelInput.isEmpty()) {
         if (!channelInput.chars().allMatch(Character::isDigit)) {
            textChannel = DiscordSRV.getPlugin().getDestinationTextChannelForGameChannelName(channelInput);
         } else {
            textChannel = DiscordUtil.getTextChannelById(channelInput);
         }
      }

      if (textChannel != null) {
         this.transactionChannel = textChannel;
         if (section.contains("embed.color")) {
            this.color = this.getRGBColor();
         }

         if (section.contains("embed.title")) {
            this.title = section.getString("embed.title");
         }

         if (section.contains("embed.description")) {
            this.description = section.getString("embed.description");
         }

         if (section.contains("embed.author.title")) {
            this.authorTitle = section.getString("embed.author.title");
         }

         if (section.contains("embed.author.image-url")) {
            this.authorImage = section.getString("embed.author.image-url");
         }

         if (section.contains("embed.footer.title")) {
            this.footerTitle = section.getString("embed.footer.title");
         }

         if (section.contains("embed.footer.image-url")) {
            this.footerImage = section.getString("embed.footer.image-url");
         }

         ArrayList fieldList = new ArrayList();
         ConfigurationSection fieldsSection = ConfigManager.getIntegrations().getConfigurationSection("discord-srv.transactions.embed.fields");
         if (fieldsSection != null) {
            for (String fieldKey : fieldsSection.getKeys(false)) {
               ConfigurationSection fieldSection = ConfigManager.getIntegrations().getConfigurationSection("discord-srv.transactions.embed.fields." + fieldKey);
               fieldList.add(new DiscordSRVProvider.Field(fieldSection.getString("title"), fieldSection.getString("message")));
            }
         }

         this.fields = fieldList;
         if (section.contains("raw")) {
            this.raw = section.getString("raw");
         }

         SendMessage.infoMessage("Successfully enabled discordSRV hook, transactions will be logged to #" + this.transactionChannel);
         return true;
      } else {
         SendMessage.warnMessage(
            "Failed to hook into DiscordSRV because no game channel with name '" + section.getString("channel") + "' was found inside the DiscordSRV config."
         );
         return false;
      }
   }

   @Subscribe
   public void discordReadyEvent(DiscordReadyEvent event) {
      this.enabled = this.init(ConfigManager.getIntegrations().getConfigurationSection("discord-srv.transactions"));
   }

   private int getRGBColor() {
      String colorHex = ConfigManager.getIntegrations().getString("discord-srv.transactions.embed.color");
      colorHex = colorHex.replace("#", "");
      if (!colorHex.startsWith("0x")) {
         colorHex = "0x" + colorHex;
      }

      try {
         return Color.decode(colorHex).getRGB();
      } catch (NumberFormatException exception) {
         SendMessage.logDebugMessage(Lang.RGB_COLOR_FORMATTED_WRONG.get().replace("%path%", "discord-srv.transactions.embed.color"));
         SendMessage.errorItemConfig("discord-srv.transactions.embed.color");
         return 255;
      }
   }

   private String translateMessage(String message, Player player, int amount, String mode, String items, String price) {
      return PlaceholderAPIHook.translate(
         player,
         message.replace("%translations-discord-srv-transaction%", Lang.DISCORD_SRV_PLAYER_TRANSACTION.get().getLegacy())
            .replace("%player_name%", player.getName())
            .replace("%player_displayname%", ChatColor.stripColor(this.plugin.getDisplayName(player)))
            .replace("%amount%", String.valueOf(amount))
            .replace("%bought/sold%", mode)
            .replace("%items%", ChatUtil.stripColor(items))
            .replace("%price%", ChatColor.stripColor(price))
      );
   }

   private List<github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed.Field> getFields(
      Player player, int amount, String mode, String items, String price
   ) {
      ArrayList valueList = new ArrayList();
      if (this.fields == null) {
         return valueList;
      } else {
         for (DiscordSRVProvider.Field field : this.fields) {
            String fieldTitle = this.translateMessage(field.title, player, amount, mode, items, price);
            String fieldMessage = this.translateMessage(field.message, player, amount, mode, items, price);
            valueList.add(new github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed.Field(fieldTitle, fieldMessage, false));
         }

         return valueList;
      }
   }

   public void logTransaction(Player player, int amount, String mode, String items, String price) {
      if (this.raw != null && !this.raw.isEmpty()) {
         this.transactionChannel.sendMessage(this.translateMessage(this.raw, player, amount, mode, items, price)).queue();
      } else {
         this.transactionChannel
            .sendMessageEmbeds(
               new MessageEmbed(
                  null,
                  this.title != null ? this.translateMessage(this.title, player, amount, mode, items, price) : null,
                  this.description != null && !this.description.isEmpty() ? this.translateMessage(this.description, player, amount, mode, items, price) : null,
                  EmbedType.RICH,
                  null,
                  this.color,
                  null,
                  null,
                  this.authorTitle != null && !this.authorTitle.isEmpty()
                     ? new AuthorInfo(this.translateMessage(this.authorTitle, player, amount, mode, items, price), null, this.getAuthorImage(player), null)
                     : null,
                  null,
                  this.footerTitle != null && !this.footerTitle.isEmpty()
                     ? new Footer(this.translateMessage(this.footerTitle, player, amount, mode, items, price), this.getFooterImage(player), null)
                     : null,
                  null,
                  this.getFields(player, amount, mode, items, price)
               ),
               new MessageEmbed[0]
            )
            .queue();
      }
   }

   private String getFooterImage(Player player) {
      return this.footerImage.replace("%player_name%", player.getName());
   }

   private String getAuthorImage(Player player) {
      return this.authorImage.replace("%player_name%", player.getName());
   }

   private class Field {
      final String title;
      final String message;

      public Field(String title, String message) {
         this.title = title;
         this.message = message;
      }
   }
}
