package com.onyxshop.providers;

import java.util.HashSet;
import java.util.Set;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.config.Config;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.shops.ShopType;
import org.apache.commons.codec.binary.Base64;
import org.bukkit.configuration.ConfigurationSection;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineCustomSkullsEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPreInitializeEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineCustomSkullsEvent.SkullTextureType;

/**
 * Registers custom player-head textures with Geyser so bedrock clients see the same skull icons as
 * Java players. Texture owners and base64 textures are scraped from the shop configuration when
 * Geyser fires its custom-skull event.
 */
public class GeyserModule implements EventRegistrar {
   private final OnyxShop plugin;

   public GeyserModule(OnyxShop plugin) {
      this.plugin = plugin;
      GeyserApi.api().eventBus().register(this, this);
      GeyserApi.api().eventBus().subscribe(this, GeyserPreInitializeEvent.class, this::onPreInitialize);
      GeyserApi.api().eventBus().subscribe(this, GeyserDefineCustomSkullsEvent.class, this::onDefineCustomSkulls);
   }

   public void onPreInitialize(GeyserPreInitializeEvent event) {
      SendMessage.infoMessage("Enabling Geyser module...");
   }

   public void onDefineCustomSkulls(GeyserDefineCustomSkullsEvent event) {
      GeyserModule.SkullTextures skullTextures = this.scrapeSkullTextures();
      SendMessage.infoMessage("Registering " + skullTextures.getSize() + " player head texture(s) for bedrock players...");

      for (String texture : skullTextures.getTextures()) {
         event.register(texture, SkullTextureType.PROFILE);
      }

      for (String owner : skullTextures.getOwners()) {
         event.register(owner, SkullTextureType.USERNAME);
      }
   }

   private GeyserModule.SkullTextures scrapeSkullTextures() {
      GeyserModule.SkullTextures skullTextures = new GeyserModule.SkullTextures();
      this.getNavBarTextures(skullTextures, "navigation-bars.main");
      this.getNavBarTextures(skullTextures, "navigation-bars.shops");
      this.getNavBarTextures(skullTextures, "navigation-bars.transactions");
      this.getNavBarTextures(skullTextures, "navigation-bars.sellgui");
      this.getNavBarTextures(skullTextures, "navigation-bars.search");
      this.getNavBarTextures(skullTextures, "transaction-screens.buy");
      this.getNavBarTextures(skullTextures, "transaction-screens.sell");
      this.getNavBarTextures(skullTextures, "transaction-screens.buy-stacks");

      for (String shopId : ConfigManager.getShops()) {
         if (ConfigManager.getShop(shopId).getBoolean("enable", true)) {
            Config config = ConfigManager.getShop(shopId);
            if (config != null) {
               this.getShopNavBarTextures(skullTextures, shopId);
               ShopType shopType = this.plugin.getConfigManager().getShopType(shopId);

               for (String itemId : this.plugin.getConfigManager().getItemsRaw(shopId)) {
                  String itemPath = shopType == ShopType.ROTATING ? itemId : "pages." + itemId;
                  String owner = config.getString(itemPath + ".skullowner");
                  if (owner != null && !owner.isEmpty() && owner.matches("[a-zA-Z0-9_]{3,16}")) {
                     skullTextures.addOwner(owner);
                  } else {
                     String texture = config.getString(itemPath + ".skull-texture");
                     if (texture != null && !texture.isEmpty() && Base64.isBase64(texture)) {
                        skullTextures.addTexture(texture);
                     }
                  }
               }
            }
         }
      }

      return skullTextures;
   }

   private void getShopNavBarTextures(GeyserModule.SkullTextures skullTextures, String shopId) {
      if (!ConfigManager.getShop(shopId).getString("nav-bar.mode", "INHERIT").equalsIgnoreCase("DISABLED")) {
         ConfigurationSection section = ConfigManager.getShop(shopId).getConfigurationSection("nav-bar.items");
         if (section != null && !section.getKeys(false).isEmpty()) {
            for (String itemKey : section.getKeys(false)) {
               String itemPath = "nav-bar.items." + itemKey;
               String owner = ConfigManager.getShop(shopId).getString(itemPath + ".skullowner");
               if (owner != null && !owner.isEmpty() && owner.matches("[a-zA-Z0-9_]{3,16}")) {
                  skullTextures.addOwner(owner);
               } else {
                  String texture = ConfigManager.getShop(shopId).getString(itemPath + ".skull-texture");
                  if (texture != null && !texture.isEmpty() && Base64.isBase64(texture)) {
                     skullTextures.addTexture(texture);
                  }
               }
            }
         }
      }
   }

   private void getNavBarTextures(GeyserModule.SkullTextures skullTextures, String navBarPath) {
      if (ConfigManager.getGui().getBoolean(navBarPath + ".enabled", true)) {
         ConfigurationSection section = ConfigManager.getGui().getConfigurationSection(navBarPath + ".items");
         if (section != null && !section.getKeys(false).isEmpty()) {
            for (String itemKey : section.getKeys(false)) {
               String itemPath = navBarPath + ".items." + itemKey;
               String owner = ConfigManager.getGui().getString(itemPath + ".skullowner");
               if (owner != null && !owner.isEmpty() && owner.matches("[a-zA-Z0-9_]{3,16}")) {
                  skullTextures.addOwner(owner);
               } else {
                  String texture = ConfigManager.getGui().getString(itemPath + ".skull-texture");
                  if (texture != null && !texture.isEmpty() && Base64.isBase64(texture)) {
                     skullTextures.addTexture(texture);
                  }
               }
            }
         }
      }
   }

   private class SkullTextures {
      final Set<String> customTextures = new HashSet<>();
      final Set<String> skullOwners = new HashSet<>();

      public SkullTextures() {
      }

      public void addTexture(String texture) {
         this.customTextures.add(texture);
      }

      public void addOwner(String owner) {
         this.skullOwners.add(owner);
      }

      public int getSize() {
         return this.customTextures.size() + this.skullOwners.size();
      }

      public Set<String> getTextures() {
         return this.customTextures;
      }

      public Set<String> getOwners() {
         return this.skullOwners;
      }
   }
}
