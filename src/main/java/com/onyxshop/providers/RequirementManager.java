package com.onyxshop.providers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.providers.requirements.ItemRequirement;
import com.onyxshop.providers.requirements.RequirementType;
import com.onyxshop.providers.requirements.Requirements;
import com.onyxshop.providers.requirements.items.LevelRequirement;
import com.onyxshop.providers.requirements.items.PermissionRequirement;
import com.onyxshop.providers.requirements.items.PlaceholderRequirement;
import com.onyxshop.providers.requirements.items.PlaytimeRequirement;
import com.onyxshop.providers.requirements.items.TimeRequirement;
import com.onyxshop.providers.requirements.items.quest.QuestManager;
import com.onyxshop.providers.requirements.items.quest.QuestRequirement;
import com.onyxshop.providers.requirements.items.region.RegionManager;
import com.onyxshop.providers.requirements.items.region.RegionRequirement;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.Placeholder;
import com.onyxshop.util.exceptions.ItemRequirementLoadException;
import org.bukkit.entity.Player;

/**
 * Parses item requirements from shop config and renders their lore. Requirement instances are
 * created per shop item on load; the manager keeps the quest/region hook singletons alive for the
 * lifetime of the plugin.
 */
public class RequirementManager {
   private final OnyxShop plugin;
   private QuestManager questManager;
   private RegionManager regionManager;

   public RequirementManager(OnyxShop plugin) {
      this.plugin = plugin;
   }

   public Requirements load(String shopSection, String itemId) {
      Requirements requirements = new Requirements();
      int requirementIndex = 0;

      for (String requirementSpec : ConfigManager.getShop(shopSection).getStringList(this.getItemLoc(shopSection, itemId) + ".requirements")) {
         RequirementType requirementType;
         try {
            requirementType = RequirementType.valueOf(requirementSpec.split("::")[0]);
         } catch (IllegalArgumentException exception) {
            SendMessage.warnMessage(Lang.INVALID_ITEM_REQUIREMENT_TYPE.get().replace("%type%", requirementSpec.split("::")[0]));
            SendMessage.errorShops(shopSection, itemId);
            continue;
         }

         try {
            String valueSpec = requirementSpec.split("::")[1];
            requirements.add(
               this.createRequirement(
                  shopSection + "." + itemId,
                  requirementType,
                  valueSpec,
                  this.getLore(requirementType, requirementSpec, valueSpec),
                  this.getCustomMSG(requirementSpec),
                  requirementIndex
               )
            );
         } catch (ItemRequirementLoadException exception) {
            SendMessage.warnMessage(Lang.INVALID_ITEM_REQUIREMENT.get().replace("%requirement%", requirementSpec + ":\n " + exception.getMessage()));
            SendMessage.errorShops(shopSection, itemId);
         }

         requirementIndex++;
      }

      return !requirements.isEmpty() && this.plugin.requirements ? requirements : null;
   }

   private ItemRequirement createRequirement(
      String itemPath, RequirementType requirementType, String valueSpec, List<String> loreLines, String customMessage, int requirementIndex
   ) throws ItemRequirementLoadException {
      switch (requirementType) {
         case TIME:
            return new TimeRequirement(valueSpec, loreLines);
         case LEVEL:
            return new LevelRequirement(valueSpec, loreLines, customMessage);
         case PLAYTIME:
            return new PlaytimeRequirement(this.plugin.version, valueSpec, loreLines, customMessage);
         case PLACEHOLDER:
         case PLACEHOLDER_DIFFERS:
         case PLACEHOLDER_EQUALS:
         case PLACEHOLDER_LARGER:
         case PLACEHOLDER_SMALLER:
            return PlaceholderRequirement.initPlaceholderComparison(requirementType, valueSpec, loreLines, customMessage);
         case QUEST:
            if (this.questManager == null) {
               this.questManager = new QuestManager(this.plugin);
            }

            QuestRequirement questRequirement = new QuestRequirement(this.questManager.getProvider(), valueSpec, loreLines, customMessage);
            return this.questManager.addRequirement(questRequirement, itemPath);
         case REGION:
            if (this.regionManager == null) {
               this.regionManager = new RegionManager(this.plugin);
            }

            RegionRequirement regionRequirement = new RegionRequirement(this.regionManager.getProvider(), valueSpec, loreLines, customMessage);
            return this.regionManager.addRequirement(regionRequirement, itemPath);
         case PERMISSION:
            return new PermissionRequirement(valueSpec, loreLines, customMessage);
         case ITEM:
            return new com.onyxshop.providers.requirements.items.ItemRequirement(valueSpec, loreLines, customMessage, itemPath, requirementIndex);
         default:
            return null;
      }
   }

   private List<String> getLore(RequirementType requirementType, String requirementSpec, String valueSpec) {
      return requirementSpec.split("::").length >= 3
         ? Arrays.stream(requirementSpec.split("::")[2].split("\n")).map(ChatUtil::formatColors).collect(Collectors.toList())
         : ConfigManager.getConfig().getStringList(requirementType.getLorePath(valueSpec));
   }

   private String getCustomMSG(String requirementSpec) {
      return requirementSpec.split("::").length >= 4 ? ChatUtil.formatColors(requirementSpec.split("::")[3]) : null;
   }

   public static RequirementManager.RequirementLore getLore(List<String> loreLines, String fallbackLore, String... placeholders) {
      return (RequirementManager.RequirementLore)(OnyxShop.getInstance().paperMeta
         ? new RequirementManager.CompRequirementLore(loreLines, fallbackLore, placeholders)
         : new RequirementManager.BukkitRequirementLore(loreLines, fallbackLore, placeholders));
   }

   private static String translateLocal(String line, String... placeholders) {
      if (placeholders.length == 1) {
         if (line.contains("%requirement%")) {
            line = line.replace("%requirement%", placeholders[0]);
         }
      } else if (placeholders.length == 2) {
         if (line.contains("%minTime%")) {
            line = line.replace("%minTime%", placeholders[0]);
         }

         if (line.contains("%maxTime%")) {
            line = line.replace("%maxTime%", placeholders[1]);
         }
      }

      return line;
   }

   private static RequirementManager.LocalizedLore getLocalized(Map<Locale, RequirementManager.LocalizedLore> overrideLoreByLocale, Player player) {
      RequirementManager.LocalizedLore localizedLore = (RequirementManager.LocalizedLore)overrideLoreByLocale.get(UserManager.getUser(player).getLocale());
      return localizedLore != null ? localizedLore : (RequirementManager.LocalizedLore)overrideLoreByLocale.get(Lang.getDefaultLocale());
   }

   private static List<String> translate(List<String> lines, Locale locale) {
      if (lines.isEmpty()) {
         return lines;
      } else {
         ArrayList translatedLines = new ArrayList();

         for (String line : lines) {
            if (line.contains("%translations-")) {
               try {
                  Lang lang = Lang.valueOf(line.split("%translations-")[1].split("%")[0].toUpperCase(Locale.ENGLISH).replace("-", "_"));
                  line = line.replace("%translations-" + lang.getKey() + "%", lang.getRaw(locale).replace("\\n", "\n"));
               } catch (IllegalArgumentException exception) {
               }
            }

            for (String loreLine : line.split("\n")) {
               translatedLines.add(OnyxShop.getInstance().paperMeta ? ChatUtil.getAdventureUtils().formatLegacyToMini(loreLine) : ChatUtil.formatColors(loreLine));
            }
         }

         return translatedLines;
      }
   }

   private static String translate(String line, Locale locale) {
      if (line == null) {
         return "";
      } else {
         if (line.contains("%translations-")) {
            try {
               Lang lang = Lang.valueOf(line.split("%translations-")[1].split("%")[0].toUpperCase(Locale.ENGLISH).replace("-", "_"));
               line = line.replace("%translations-" + lang.getKey() + "%", lang.getRaw(locale));
            } catch (IllegalArgumentException exception) {
            }
         }

         return OnyxShop.getInstance().paperMeta ? ChatUtil.getAdventureUtils().formatLegacyToMini(line) : ChatUtil.formatColors(line);
      }
   }

   private static boolean isEmpty(List<String> lines) {
      return lines.stream().allMatch(element -> element.trim().isEmpty());
   }

   private String getItemLoc(String shopSection, String itemPath) {
      return (this.plugin.getShopType(shopSection) == ShopType.CATEGORY ? "pages." : "") + itemPath;
   }

   private static final class BukkitRequirementLore implements RequirementManager.RequirementLore {
      private final RequirementManager.LocalizedLore lore;
      private final Map<Locale, RequirementManager.LocalizedLore> localizedLore;
      private boolean replaced = false;

      public BukkitRequirementLore(List<String> overrideLore, String fallbackLore, String... placeholders) {
         String[] formattedLines = overrideLore != null
            ? (
               !RequirementManager.isEmpty(overrideLore)
                  ? RequirementManager.translate(overrideLore, Lang.getDefaultLocale())
                     .stream()
                     .map(element -> RequirementManager.translateLocal(element, placeholders))
                     .collect(Collectors.toList())
                     .toArray(new String[overrideLore.size()])
                  : new String[0]
            )
            : RequirementManager.translate(RequirementManager.translateLocal(fallbackLore, placeholders), Lang.getDefaultLocale()).split("\n");
         String[] nbtLines = Arrays.stream(formattedLines).map(element -> OnyxShop.getInstance().versionHandler.toNBT(element)).toArray(String[]::new);
         this.lore = !OnyxShop.getInstance().perPlayerLanguages ? new RequirementManager.LocalizedLore(formattedLines, nbtLines) : null;
         this.localizedLore = OnyxShop.getInstance().perPlayerLanguages ? this.getLocalizedLore(overrideLore, fallbackLore, placeholders) : null;
      }

      private Map<Locale, RequirementManager.LocalizedLore> getLocalizedLore(List<String> overrideLore, String fallbackLore, String... placeholders) {
         HashMap localizedByLocale = new HashMap();

         for (Locale locale : Lang.getLocales()) {
            String[] formattedLines = overrideLore != null
               ? (
                  !RequirementManager.isEmpty(overrideLore)
                     ? RequirementManager.translate(overrideLore, locale).stream().map(element -> RequirementManager.translateLocal(element, placeholders)).toArray(String[]::new)
                     : new String[0]
               )
               : RequirementManager.translate(RequirementManager.translateLocal(fallbackLore, placeholders), locale).split("\n");
            String[] nbtLines = Arrays.stream(formattedLines).map(element -> OnyxShop.getInstance().versionHandler.toNBT(element)).toArray(String[]::new);
            localizedByLocale.put(locale, new RequirementManager.LocalizedLore(formattedLines, nbtLines));
         }

         return localizedByLocale;
      }

      @Override
      public boolean isReplaced() {
         return this.replaced;
      }

      @Override
      public void replace(String target, String replacement) {
         if (this.lore != null) {
            for (int index = 0; index < this.lore.lore.length; index++) {
               if (this.lore.lore[index].contains(target)) {
                  this.lore.lore[index] = this.lore.lore[index].replace(target, replacement);
                  this.lore.fastLore[index] = this.lore.fastLore[index].replace(target, replacement);
                  this.replaced = true;
               }
            }
         } else {
            for (RequirementManager.LocalizedLore localizedLore : this.localizedLore.values()) {
               for (int index = 0; index < localizedLore.lore.length; index++) {
                  if (localizedLore.lore[index].contains(target)) {
                     localizedLore.lore[index] = localizedLore.lore[index].replace(target, replacement);
                     localizedLore.fastLore[index] = localizedLore.fastLore[index].replace(target, replacement);
                     this.replaced = true;
                  }
               }
            }
         }
      }

      @Override
      public String[] get(Player player, boolean useFastLore, boolean forcePlainLore, String... placeholders) {
         RequirementManager.LocalizedLore localizedLore = this.localizedLore != null ? RequirementManager.getLocalized(this.localizedLore, player) : this.lore;
         String[] loreLines = (String[])(useFastLore && !forcePlainLore ? localizedLore.fastLore : localizedLore.lore).clone();

         for (Entry<Integer, Placeholder> entry : localizedLore.placeholders.entrySet()) {
            loreLines[entry.getKey()] = ((Placeholder)entry.getValue()).translate(loreLines[entry.getKey()], player, placeholders);
         }

         return loreLines;
      }

      @Override
      public String[] get(Player player, boolean useFastLore, boolean forcePlainLore) {
         RequirementManager.LocalizedLore localizedLore = this.localizedLore != null ? RequirementManager.getLocalized(this.localizedLore, player) : this.lore;
         if (localizedLore.placeholders.isEmpty()) {
            return useFastLore && !forcePlainLore ? localizedLore.fastLore : localizedLore.lore;
         } else {
            String[] loreLines = (String[])(useFastLore && !forcePlainLore ? localizedLore.fastLore : localizedLore.lore).clone();

            for (Entry<Integer, Placeholder> entry : localizedLore.placeholders.entrySet()) {
               loreLines[entry.getKey()] = ((Placeholder)entry.getValue()).translate(player, new String[0]);
            }

            return loreLines;
         }
      }
   }

   private static final class CompRequirementLore implements RequirementManager.RequirementLore {
      private final RequirementManager.LocalizedLore lore;
      private final Map<Locale, RequirementManager.LocalizedLore> localizedLore;
      private boolean replaced = false;

      public CompRequirementLore(List<String> overrideLore, String fallbackLore, String... placeholders) {
         String[] formattedLines = overrideLore != null
            ? (
               !RequirementManager.isEmpty(overrideLore)
                  ? RequirementManager.translate(overrideLore, Lang.getDefaultLocale())
                     .stream()
                     .map(element -> RequirementManager.translateLocal(element, placeholders))
                     .collect(Collectors.toList())
                     .toArray(new String[overrideLore.size()])
                  : new String[0]
            )
            : RequirementManager.translate(RequirementManager.translateLocal(fallbackLore, placeholders), Lang.getDefaultLocale()).split("\n");
         String[] componentLines = Arrays.stream(formattedLines).map(ChatUtil::getGsonComponent).toArray(String[]::new);
         this.lore = !OnyxShop.getInstance().perPlayerLanguages ? new RequirementManager.LocalizedLore(formattedLines, componentLines) : null;
         this.localizedLore = OnyxShop.getInstance().perPlayerLanguages ? this.getLocalizedLore(overrideLore, fallbackLore, placeholders) : null;
      }

      private Map<Locale, RequirementManager.LocalizedLore> getLocalizedLore(List<String> overrideLore, String fallbackLore, String... placeholders) {
         HashMap localizedByLocale = new HashMap();

         for (Locale locale : Lang.getLocales()) {
            String[] formattedLines = overrideLore != null
               ? (
                  !RequirementManager.isEmpty(overrideLore)
                     ? RequirementManager.translate(overrideLore, locale).stream().map(element -> RequirementManager.translateLocal(element, placeholders)).toArray(String[]::new)
                     : new String[0]
               )
               : RequirementManager.translate(RequirementManager.translateLocal(fallbackLore, placeholders), locale).split("\n");
            String[] componentLines = Arrays.stream(formattedLines).map(ChatUtil::getGsonComponent).toArray(String[]::new);
            localizedByLocale.put(locale, new RequirementManager.LocalizedLore(formattedLines, componentLines));
         }

         return localizedByLocale;
      }

      @Override
      public boolean isReplaced() {
         return this.replaced;
      }

      @Override
      public void replace(String target, String replacement) {
         if (this.lore != null) {
            for (int index = 0; index < this.lore.lore.length; index++) {
               if (this.lore.lore[index].contains(target)) {
                  this.lore.lore[index] = this.lore.lore[index].replace(target, replacement);
                  this.lore.fastLore[index] = this.lore.fastLore[index].replace(target, replacement);
                  this.replaced = true;
               }
            }
         } else {
            for (RequirementManager.LocalizedLore localizedLore : this.localizedLore.values()) {
               for (int index = 0; index < localizedLore.lore.length; index++) {
                  if (localizedLore.lore[index].contains(target)) {
                     localizedLore.lore[index] = localizedLore.lore[index].replace(target, replacement);
                     localizedLore.fastLore[index] = localizedLore.fastLore[index].replace(target, replacement);
                     this.replaced = true;
                  }
               }
            }
         }
      }

      @Override
      public String[] get(Player player, boolean useFastLore, boolean forcePlainLore, String... placeholders) {
         RequirementManager.LocalizedLore localizedLore = this.localizedLore != null ? RequirementManager.getLocalized(this.localizedLore, player) : this.lore;
         String[] loreLines = (String[])(useFastLore && !forcePlainLore ? localizedLore.fastLore : localizedLore.lore).clone();

         for (Entry<Integer, Placeholder> entry : localizedLore.placeholders.entrySet()) {
            loreLines[entry.getKey()] = ((Placeholder)entry.getValue()).translate(loreLines[entry.getKey()], player, placeholders);
         }

         return loreLines;
      }

      @Override
      public String[] get(Player player, boolean useFastLore, boolean forcePlainLore) {
         RequirementManager.LocalizedLore localizedLore = this.localizedLore != null ? RequirementManager.getLocalized(this.localizedLore, player) : this.lore;
         return useFastLore ? localizedLore.fastLore : localizedLore.lore;
      }
   }

   private static final class LocalizedLore {
      private final Map<Integer, Placeholder> placeholders = new HashMap<>();
      private String[] lore;
      private String[] fastLore;

      private LocalizedLore(String[] overrideLore, String[] fastLore) {
         this.lore = overrideLore;
         this.fastLore = fastLore;
         int lineIndex = 0;

         for (String line : overrideLore) {
            if (Placeholder.isPlaceholder(line, "%requirement%", "%progress%")) {
               this.placeholders.put(lineIndex, new Placeholder(line, "%requirement%", "%progress%"));
            }

            lineIndex++;
         }
      }
   }

   /**
    * Renders the requirement lore; {@code useFastLore} selects the pre-serialized (NBT/JSON)
    * form and {@code forcePlainLore} keeps plain text even when it is requested.
    */
   public interface RequirementLore {
      boolean isReplaced();

      void replace(String target, String replacement);

      String[] get(Player player, boolean useFastLore, boolean forcePlainLore, String... placeholders);

      String[] get(Player player, boolean useFastLore, boolean forcePlainLore);
   }
}
