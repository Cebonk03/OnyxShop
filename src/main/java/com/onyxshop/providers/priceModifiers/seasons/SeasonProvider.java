package com.onyxshop.providers.priceModifiers.seasons;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Consumer;
import me.casperge.realisticseasons.api.SeasonChangeEvent;
import me.casperge.realisticseasons.api.SeasonsAPI;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.exceptions.ModifierLoadException;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/**
 * Loads seasonal price modifiers from config and keeps them in sync with the RealisticSeasons
 * plugin. Season changes are handled on the event thread; the loaded modifier map is replaced on
 * reload.
 */
public class SeasonProvider implements Listener {
   private final OnyxShop plugin;
   private final Map<String, SeasonProvider.SeasonModifiers> LOADED_MODIFIERS = new HashMap<>();
   private static final Map<String, Season> LOADED_SEASONS = new HashMap<>();
   private boolean ready = false;
   private SeasonsAPI api;

   public SeasonProvider(OnyxShop plugin) throws ModifierLoadException {
      this.plugin = plugin;
      if (plugin.getServer().getPluginManager().getPlugin("RealisticSeasons") != null) {
         try {
            this.api = SeasonsAPI.getInstance();
            this.loadModifiers(plugin);
            SendMessage.infoMessage(Lang.ENABLED_PLUGIN_HOOK.get().replace("%plugin%", "RealisticSeasons"));
            this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
         } catch (NullPointerException exception) {
            SendMessage.infoMessage("RealisticSeasons found, waiting...");
            Consumer<SeasonsAPI> task = element -> {
               if (element != null) {
                  SendMessage.infoMessage(Lang.ENABLED_PLUGIN_HOOK.get().replace("%plugin%", "RealisticSeasons"));
                  this.api = element;
                  this.loadModifiers(plugin);
                  this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
               } else {
                  SendMessage.warnMessage(Lang.FAILED_PLUGIN_INTEGRATION.get().replace("%plugin%", "RealisticSeasons"));
               }
            };
            plugin.runTaskLater(() -> task.accept(SeasonsAPI.getInstance()), 1L);
         }
      } else {
         throw new ModifierLoadException("Failed to find RealisticSeasons");
      }
   }

   public static Season getSeason(String seasonKey) {
      return LOADED_SEASONS.get(seasonKey);
   }

   private void setSeason(SeasonType seasonType, String worldName) {
      Season season = this.getSeason(seasonType);
      LOADED_SEASONS.put(worldName, season);
   }

   private Season getSeason(SeasonType seasonType) {
      String seasonKey = this.matchConfig(seasonType);
      if (seasonKey == null) {
         return new Season("null", "null", seasonType);
      } else {
         String icon = ConfigManager.getModules().getString("seasonal-pricing.lore-icons." + seasonKey + ".icon", "null");
         String name = ConfigManager.getModules().getString("seasonal-pricing.lore-icons." + seasonKey + ".name", "null");
         return new Season(ChatUtil.formatColors(icon), ChatUtil.formatColors(name), seasonType);
      }
   }

   private void loadModifiers(OnyxShop plugin) {
      SendMessage.infoMessage(Lang.LOADING_SEASON_MODIFIERS.get());

      for (World world : plugin.getServer().getWorlds()) {
         boolean worldHandled = false;
         if (world.getEnvironment() != Environment.NETHER && world.getEnvironment() != Environment.THE_END) {
            SeasonType seasonType = SeasonType.get(this.api.getSeason(world));
            if (seasonType != null && seasonType != SeasonType.DISABLED) {
               String seasonKey = this.matchConfig(seasonType);
               if (seasonKey != null) {
                  this.setSeason(seasonType, world.getName());
                  Map newSeasonModifiers = this.getNewSeasonModifiers(world, seasonType, true);
                  if (newSeasonModifiers == null) {
                     SendMessage.warnMessage(Lang.NO_SEASON_MODIFIERS_FOUND.get().replace("%season%", seasonType.name()));
                     return;
                  }

                  if (!this.plugin.getSections().isEmpty()) {
                     this.enableModifiers(newSeasonModifiers);
                  } else {
                     plugin.runTaskLater(() -> this.enableModifiers(newSeasonModifiers), 1L);
                  }
               }
            }
         }
      }

      this.ready = true;
   }

   private void enableModifiers(Map<String, SeasonModifier> modifiersByItem) {
      for (String itemPath : modifiersByItem.keySet()) {
         try {
            SeasonModifier seasonModifier = (SeasonModifier)modifiersByItem.get(itemPath);
            if (itemPath.split("\\.").length <= 2) {
               throw new NullPointerException();
            }

            this.plugin.getShopItem(itemPath).addPriceModifier(seasonModifier);
            this.LOADED_MODIFIERS.computeIfAbsent(itemPath, key -> new SeasonProvider.SeasonModifiers()).add(seasonModifier);
         } catch (NullPointerException exception) {
            SendMessage.warnMessage(Lang.CANNOT_LOAD_SEASON_MODIFIER.get().replace("%path%", itemPath));
         }
      }
   }

   private void disableModifiers(String worldName) {
      for (Entry entry : this.LOADED_MODIFIERS.entrySet()) {
         SeasonModifier seasonModifier = ((SeasonProvider.SeasonModifiers)entry.getValue()).getByWorld(worldName);
         if (seasonModifier != null) {
            try {
               if (((String)entry.getKey()).split("\\.").length > 2) {
                  this.plugin.getShopItem((String)entry.getKey()).removePriceModifier(seasonModifier);
               } else {
                  ShopSection section = this.plugin.getSection(((String)entry.getKey()).split("\\.")[0]);
                  section.getShopItems().forEach(shopItem -> shopItem.removePriceModifier(seasonModifier));
               }

               ((SeasonProvider.SeasonModifiers)entry.getValue()).removeByWorld(worldName);
            } catch (NullPointerException exception) {
               SendMessage.warnMessage("Failed to disable season modifier for '" + (String)entry.getKey() + "' because there was no loaded section/item found.");
            }
         }
      }
   }

   private String matchConfig(SeasonType seasonType) {
      for (String sectionId : ConfigManager.getModules().getConfigurationSection("seasonal-pricing.modifiers").getKeys(false)) {
         if (seasonType.name().equalsIgnoreCase(sectionId)) {
            return sectionId;
         }
      }

      return null;
   }

   private int getModifier(String configPath) {
      String rawValue = ConfigManager.getModules().getString(configPath, null);
      if (rawValue == null) {
         SendMessage.errorMessage(Lang.INVALID_SEASON_MODIFIER.get().replace("%path%", configPath).replace("%current%", ConfigManager.getModules().get(configPath) + ""));
         return 0;
      } else {
         rawValue = rawValue.replace("%", "");

         try {
            int parsedModifier = Integer.parseInt(rawValue);
            if (parsedModifier <= 100 && parsedModifier >= -100) {
               return parsedModifier;
            }
         } catch (NumberFormatException exception) {
         }

         SendMessage.errorMessage(Lang.INVALID_SEASON_MODIFIER.get().replace("%path%", configPath).replace("%current%", ConfigManager.getModules().get(configPath) + ""));
         return 0;
      }
   }

   private boolean exists(String itemPath) {
      if (!this.plugin.getShopSections().contains(itemPath.split("\\.")[0])
         || (itemPath.split("\\.").length > 2 ? this.plugin.getShopItem(itemPath) == null : !itemPath.split("\\.")[1].equalsIgnoreCase("all"))) {
         SendMessage.warnMessage(Lang.CANNOT_LOAD_SEASON_MODIFIER.get().replace("%path%", itemPath));
         return false;
      } else {
         return true;
      }
   }

   private boolean existsSoft(String itemPath) {
      String sectionId = itemPath.split("\\.")[0];
      if (this.plugin.getShopSections().contains(sectionId)
         && (
            itemPath.split("\\.").length > 2
               ? this.plugin.getConfigManager().getItemsRaw(sectionId).contains(itemPath.split("\\.", 2)[1])
               : itemPath.split("\\.")[1].equalsIgnoreCase("all")
         )) {
         if (!ConfigManager.getShop(sectionId)
            .contains((this.plugin.getConfigManager().getShopType(sectionId) == ShopType.CATEGORY ? "pages." : "") + itemPath.split("\\.", 2)[1] + ".action")) {
            return true;
         } else {
            SendMessage.warnMessage(Lang.CANNOT_LOAD_SEASON_MODIFIER_ACTION_ITEM.get().replace("%path%", itemPath));
            return false;
         }
      } else {
         SendMessage.warnMessage(Lang.CANNOT_LOAD_SEASON_MODIFIER.get().replace("%path%", itemPath));
         return false;
      }
   }

   private Map<String, SeasonModifier> getNewSeasonModifiers(World world, SeasonType seasonType, boolean lenient) {
      String seasonKey = this.matchConfig(seasonType);
      if (seasonKey == null) {
         return null;
      } else {
         LinkedHashMap modifiersByItem = new LinkedHashMap();
         int loadedCount = 0;

         for (String sectionId : ConfigManager.getModules().getConfigurationSection("seasonal-pricing.modifiers." + seasonKey).getKeys(false)) {
            for (String price : ConfigManager.getModules().getConfigurationSection("seasonal-pricing.modifiers." + seasonKey + "." + sectionId).getKeys(false)) {
               String itemPath = sectionId + "." + price.replace(":", ".");
               if (lenient ? this.existsSoft(itemPath) : this.exists(itemPath)) {
                  int modifier = this.getModifier("seasonal-pricing.modifiers." + seasonKey + "." + sectionId + "." + price);
                  if (modifier != 0) {
                     loadedCount++;
                     SeasonModifier seasonModifier = new SeasonModifier(world.getName(), modifier);
                     if (price.equalsIgnoreCase("all")) {
                        this.plugin.getSection(sectionId).getShopItems().forEach(item -> modifiersByItem.put(item.getItemPath(), seasonModifier));
                     } else {
                        modifiersByItem.put(itemPath, seasonModifier);
                     }
                  }
               }
            }
         }

         if (loadedCount != 0) {
            SendMessage.infoMessage(
               Lang.LOADED_SEASON_MODIFIERS.get().replace("%total%", String.valueOf(loadedCount)).replace("%season%", seasonType.name()).replace("%world%", world.getName())
            );
         } else {
            SendMessage.warnMessage(Lang.NO_SEASON_MODIFIERS_FOUND.get().replace("%season%", seasonType.name()));
         }

         return modifiersByItem;
      }
   }

   public void reloadModifiers() {
      this.LOADED_MODIFIERS.clear();
      LOADED_SEASONS.clear();
      this.loadModifiers(this.plugin);
   }

   @EventHandler
   public void onSeasonChange(SeasonChangeEvent event) {
      if (!event.isCancelled()) {
         World world = event.getWorld();
         SeasonType seasonType = SeasonType.get(event.getNewSeason());
         SendMessage.infoMessage(Lang.SEASON_CHANGE.get().replace("%world%", world.getName()).replace("%season%", event.getNewSeason().name()));
         this.disableModifiers(world.getName());
         this.setSeason(seasonType, world.getName());
         if (seasonType != SeasonType.DISABLED) {
            Map newSeasonModifiers = this.getNewSeasonModifiers(world, seasonType, false);
            if (newSeasonModifiers == null) {
               SendMessage.warnMessage(Lang.NO_SEASON_MODIFIERS_FOUND.get().replace("%season%", seasonType.name()));
            } else {
               this.enableModifiers(newSeasonModifiers);
            }
         }
      }
   }

   private class SeasonModifiers extends ArrayList<SeasonModifier> {
      public SeasonModifiers() {
      }

      public SeasonProvider.SeasonModifiers append(SeasonModifier seasonModifier) {
         this.add(seasonModifier);
         return this;
      }

      public SeasonModifier getByWorld(String worldName) {
         for (SeasonModifier seasonModifier : this) {
            if (seasonModifier.getWorld().equals(worldName)) {
               return seasonModifier;
            }
         }

         return null;
      }

      public boolean removeByWorld(String worldName) {
         for (SeasonModifier seasonModifier : this) {
            if (seasonModifier.getWorld().equals(worldName)) {
               return this.remove(seasonModifier);
            }
         }

         return false;
      }
   }
}
