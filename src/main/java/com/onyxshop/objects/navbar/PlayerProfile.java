package com.onyxshop.objects.navbar;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.ShopSearch;
import com.onyxshop.providers.UserManager;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.LocalizedItemStack;
import com.onyxshop.util.Placeholder;
import com.onyxshop.util.Replacement;
import com.onyxshop.util.SkullUtil;
import com.onyxshop.util.Transaction;
import com.onyxshop.util.XMaterial;
import com.onyxshop.util.exceptions.ItemLoadException;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
* Navbar entry that displays the viewing player's profile (head, balance, and related
* placeholders) and is optionally paginated.
*/
public class PlayerProfile implements NavItem {
   private static final String[] localPlaceholders = new String[]{
      "%player_name%", "%player_displayname%", "%player_level%", "%player_balance%", "%page%", "%pages%", "%search-method%"
   };
   private LocalizedItemStack navBarItem;
   private NavBar.ItemAction action;
   private boolean disabled;
   private boolean onlyGeyser;
   private boolean onlyMultiplePrices;
   private boolean closeMenu;
   private PlayerProfile.Paginated paginatedItem;
   private List<String> commands;
   private Map<Locale, Map<Integer, Placeholder>> placeholders;
   private String bedrockTexture;

   @Override
   public boolean isDisabled() {
      return this.disabled;
   }

   @Override
   public boolean isCloseMenu() {
      return this.closeMenu;
   }

   @Override
   public boolean isOnlyGeyser() {
      return this.onlyGeyser;
   }

   @Override
   public boolean isStatic(int page, int totalPages) {
      return false;
   }

   @Override
   public NavBar.ItemAction getAction() {
      return this.action;
   }

   @Override
   public NavBar.ItemAction getAction(int page, int totalPages) {
      return this.paginatedItem == null
            || totalPages != 1 && (this.action != NavBar.ItemAction.PAGE_BACK || page != 1) && (this.action != NavBar.ItemAction.PAGE_NEXT || page != totalPages)
         ? this.action
         : this.paginatedItem.getA();
   }

   @Override
   public List<String> getCommands() {
      return this.commands;
   }

   @Override
   public List<String> getCommands(int page) {
      return page == 1 && this.paginatedItem != null && !this.paginatedItem.isDisabled() ? this.paginatedItem.getCommands() : this.commands;
   }

   @Override
   public String getBedrockTexture() {
      return this.bedrockTexture;
   }

   @Override
   public String getBedrockTexture(int page, int totalPages) {
      return this.paginatedItem == null
            || totalPages != 1 && (this.action != NavBar.ItemAction.PAGE_BACK || page != 1) && (this.action != NavBar.ItemAction.PAGE_NEXT || page != totalPages)
         ? this.bedrockTexture
         : this.paginatedItem.getBedrockTexture();
   }

   public PlayerProfile(ConfigurationSection section, ItemStack itemStack) throws ItemLoadException {
      LocalizedItemStack localizedItemStack = OnyxShop.getInstance().createItem.createFillItem(section, null);
      if (localizedItemStack == null || localizedItemStack.getItem().getType().equals(Material.AIR)) {
         this.disabled = true;
      } else if (!localizedItemStack.getItem().getType().equals(XMaterial.PLAYER_HEAD.parseMaterial())) {
         throw new ItemLoadException("Item material needs to be of type PLAYER_HEAD when using option skullowner: %player_name%");
      } else {
         this.placeholders = this.getPlaceholders(localizedItemStack);
         if (section.getBoolean("paginated.enabled")) {
            ConfigurationSection orElseSection = section.getConfigurationSection("paginated.orElse");
            if (orElseSection != null && !orElseSection.getKeys(false).isEmpty()) {
               this.paginatedItem = new PlayerProfile.Paginated(orElseSection);
            } else {
               this.paginatedItem = new PlayerProfile.Paginated(itemStack);
            }
         }

         this.action = this.getAction(section, itemStack);
         this.navBarItem = localizedItemStack;
         this.bedrockTexture = section.getString("bedrock-texture");
      }
   }

   private NavBar.ItemAction getAction(ConfigurationSection section, ItemStack itemStack) {
      if (!section.contains("action")) {
         return NavBar.ItemAction.NONE;
      } else {
         NavBar.ItemAction itemAction = NavBar.ItemAction.getFromString(section.getString("action"));
         switch (itemAction) {
            case COMMAND:
               this.commands = section.getStringList("commands");
               this.closeMenu = section.getBoolean("close-menu");
               break;
            case CYCLE_CURRENCY:
               this.onlyMultiplePrices = section.getBoolean("when-multiple-prices", true);
               break;
            case TOGGLE_MODE:
               this.onlyGeyser = section.getBoolean("onlyEnableForGeyserPlayers", true);
            case PAGE_BACK:
            case PAGE_NEXT:
               if (this.paginatedItem == null && section.getBoolean("paginated.enabled", true)) {
                  this.paginatedItem = new PlayerProfile.Paginated(itemStack);
               }
         }

         return itemAction;
      }
   }

   @Override
   public ItemStack getItem(Player player) {
      ItemStack itemStack;
      if (UserManager.getUser(player).isBedrock()) {
         itemStack = OnyxShop.getInstance().navBar.getCustomPlayerProfile(player);
         if (itemStack == null) {
            itemStack = this.navBarItem.getItem(player);
            if (!itemStack.hasItemMeta()) {
               return itemStack;
            }

            SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
         }
      } else {
         if (this.onlyGeyser) {
            return new ItemStack(Material.AIR);
         }

         itemStack = this.navBarItem.getItem(player);
         if (!itemStack.hasItemMeta()) {
            return itemStack;
         }

         SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
      }

      ItemMeta itemMeta = itemStack.getItemMeta();
      Map placeholdersFor = getPlaceholdersFor(this.placeholders, player);
      if (!placeholdersFor.isEmpty()) {
         this.translateLore(player, null, itemMeta, placeholdersFor);
      }

      itemStack.setItemMeta(itemMeta);
      return itemStack;
   }

   @Override
   public ItemStack getItem(Player player, EcoType ecoType, ShopSearch.QueryMethod queryMethod, int page, int totalPages) {
      if (this.paginatedItem == null
         || totalPages != 1 && (this.action != NavBar.ItemAction.PAGE_BACK || page != 1) && (this.action != NavBar.ItemAction.PAGE_NEXT || page != totalPages)) {
         ItemStack itemStack;
         if (UserManager.getUser(player).isBedrock()) {
            itemStack = OnyxShop.getInstance().navBar.getCustomPlayerProfile(player);
            if (itemStack == null) {
               itemStack = this.navBarItem.getItem(player);
               if (!itemStack.hasItemMeta()) {
                  return itemStack;
               }

               SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
            }
         } else {
            itemStack = this.navBarItem.getItem(player);
            if (!itemStack.hasItemMeta()) {
               return itemStack;
            }

            SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
         }

         ItemMeta itemMeta = itemStack.getItemMeta();
         Map placeholdersFor = getPlaceholdersFor(this.placeholders, player);
         if (!placeholdersFor.isEmpty()) {
            this.translateLore(player, ecoType, itemMeta, placeholdersFor, queryMethod, page, totalPages);
         }

         itemStack.setItemMeta(itemMeta);
         return itemStack;
      } else {
         return this.paginatedItem.getItem(player, ecoType, queryMethod, page, totalPages);
      }
   }

   @Override
   public ItemStack getItem(Player player, EcoType ecoType, int page, int totalPages) {
      if (this.paginatedItem == null
         || totalPages != 1 && (this.action != NavBar.ItemAction.PAGE_BACK || page != 1) && (this.action != NavBar.ItemAction.PAGE_NEXT || page != totalPages)) {
         ItemStack itemStack;
         if (UserManager.getUser(player).isBedrock()) {
            itemStack = OnyxShop.getInstance().navBar.getCustomPlayerProfile(player);
            if (itemStack == null) {
               itemStack = this.navBarItem.getItem(player);
               if (!itemStack.hasItemMeta()) {
                  return itemStack;
               }

               SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
            }
         } else {
            itemStack = this.navBarItem.getItem(player);
            if (!itemStack.hasItemMeta()) {
               return itemStack;
            }

            SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
         }

         ItemMeta itemMeta = itemStack.getItemMeta();
         Map placeholdersFor = getPlaceholdersFor(this.placeholders, player);
         if (!placeholdersFor.isEmpty()) {
            this.translateLore(player, ecoType, itemMeta, placeholdersFor, page, totalPages);
         }

         itemStack.setItemMeta(itemMeta);
         return itemStack;
      } else {
         return this.paginatedItem.getItem(player, ecoType, page, totalPages);
      }
   }

   @Override
   public ItemStack getItem(Player player, Transaction.Mode mode, ShopItem shopItem, EcoType ecoType) {
      if ((!this.onlyGeyser || UserManager.getUser(player).isBedrock())
         && (!this.onlyMultiplePrices || (mode != Transaction.Mode.BUY || shopItem.isABuyPricing()) && (mode != Transaction.Mode.SELL || shopItem.isASellPricing()))) {
         ItemStack itemStack;
         if (UserManager.getUser(player).isBedrock()) {
            itemStack = OnyxShop.getInstance().navBar.getCustomPlayerProfile(player);
            if (itemStack == null) {
               itemStack = this.navBarItem.getItem(player);
               if (!itemStack.hasItemMeta()) {
                  return itemStack;
               }

               SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
            }
         } else {
            if (this.onlyGeyser) {
               return new ItemStack(Material.AIR);
            }

            itemStack = this.navBarItem.getItem(player);
            if (!itemStack.hasItemMeta()) {
               return itemStack;
            }

            SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
         }

         ItemMeta itemMeta = itemStack.getItemMeta();
         Map placeholdersFor = getPlaceholdersFor(this.placeholders, player);
         if (!placeholdersFor.isEmpty()) {
            this.translateLore(player, ecoType, itemMeta, placeholdersFor);
         }

         itemStack.setItemMeta(itemMeta);
         return itemStack;
      } else {
         return this.paginatedItem != null ? this.paginatedItem.getItem(player, ecoType, 0, 0) : new ItemStack(Material.AIR);
      }
   }

   private Map<Locale, Map<Integer, Placeholder>> getPlaceholders(LocalizedItemStack localizedItemStack) {
      HashMap map = new HashMap();

      for (Entry entry : localizedItemStack.getVariants().entrySet()) {
         map.put((Locale)entry.getKey(), this.getPlaceholders((ItemStack)entry.getValue()));
      }

      return map;
   }

   private Map<Integer, Placeholder> getPlaceholders(ItemStack itemStack) {
      if (itemStack.hasItemMeta() && (itemStack.getItemMeta().hasDisplayName() || itemStack.getItemMeta().hasLore())) {
         ItemMeta itemMeta = itemStack.getItemMeta();
         HashMap map = new HashMap();
         if (itemMeta.hasDisplayName()) {
            String rawDisplayName = OnyxShop.getInstance().getMetaUtils().getRawDisplayName(itemMeta);
            if (Placeholder.isPlaceholder(rawDisplayName, localPlaceholders)) {
               map.put(-1, new Placeholder(rawDisplayName, localPlaceholders));
            }
         }

         if (itemMeta.hasLore()) {
            int page = 0;

            for (String shopId : OnyxShop.getInstance().getMetaUtils().getRawLore(itemMeta)) {
               if (Placeholder.isPlaceholder(shopId, localPlaceholders)) {
                  map.put(page, new Placeholder(shopId, localPlaceholders));
               }

               page++;
            }
         }

         return map;
      } else {
         return Collections.EMPTY_MAP;
      }
   }

   private static Map<Integer, Placeholder> getPlaceholdersFor(Map<Locale, Map<Integer, Placeholder>> map, Player player) {
      if (map == null) {
         return Collections.EMPTY_MAP;
      } else {
         Map localePlaceholders = (Map)map.get(UserManager.getUser(player).getLocale());
         return localePlaceholders != null ? localePlaceholders : map.getOrDefault(Lang.getDefaultLocale(), Collections.EMPTY_MAP);
      }
   }

   private void translateLore(Player player, EcoType ecoType, ItemMeta itemMeta, Map<Integer, Placeholder> map, ShopSearch.QueryMethod queryMethod, int page, int totalPages) {
      if (map.containsKey(-1)) {
         OnyxShop.getInstance()
            .getMetaUtils()
            .setRawDisplayName(itemMeta, ((Placeholder)map.get(-1)).translate(player, this.getPlaceholders(player, ecoType, page, totalPages, queryMethod)));
      }

      if (itemMeta.hasLore()) {
         List rawLore = OnyxShop.getInstance().getMetaUtils().getRawLore(itemMeta);

         for (Integer placeholderSlot : map.keySet()) {
            if (placeholderSlot != -1) {
               rawLore.set(placeholderSlot, ((Placeholder)map.get(placeholderSlot)).translate(player, this.getPlaceholders(player, ecoType, page, totalPages, queryMethod)));
            }
         }

         OnyxShop.getInstance().getMetaUtils().setRawLore(itemMeta, rawLore);
      }
   }

   private void translateLore(Player player, EcoType ecoType, ItemMeta itemMeta, Map<Integer, Placeholder> map, int page, int totalPages) {
      if (map.containsKey(-1)) {
         OnyxShop.getInstance()
            .getMetaUtils()
            .setRawDisplayName(itemMeta, ((Placeholder)map.get(-1)).translate(player, this.getPlaceholders(player, ecoType, page, totalPages)));
      }

      if (itemMeta.hasLore()) {
         List rawLore = OnyxShop.getInstance().getMetaUtils().getRawLore(itemMeta);

         for (Integer placeholderSlot : map.keySet()) {
            if (placeholderSlot != -1) {
               rawLore.set(placeholderSlot, ((Placeholder)map.get(placeholderSlot)).translate(player, this.getPlaceholders(player, ecoType, page, totalPages)));
            }
         }

         OnyxShop.getInstance().getMetaUtils().setRawLore(itemMeta, rawLore);
      }
   }

   private void translateLore(Player player, EcoType ecoType, ItemMeta itemMeta, Map<Integer, Placeholder> map) {
      if (map.containsKey(-1)) {
         OnyxShop.getInstance()
            .getMetaUtils()
            .setRawDisplayName(itemMeta, ((Placeholder)map.get(-1)).translate(player, this.getPlaceholders(player, ecoType, 0, 0)));
      }

      if (itemMeta.hasLore()) {
         List rawLore = OnyxShop.getInstance().getMetaUtils().getRawLore(itemMeta);

         for (Integer page : map.keySet()) {
            if (page != -1) {
               rawLore.set(page, ((Placeholder)map.get(page)).translate(player, this.getPlaceholders(player, ecoType, 0, 0)));
            }
         }

         OnyxShop.getInstance().getMetaUtils().setRawLore(itemMeta, rawLore);
      }
   }

   private Replacement[] getPlaceholders(Player player, EcoType ecoType, int page, int totalPages) {
      return new Replacement[]{
         new Replacement("%player_name%", player::getName),
         new Replacement("%player_displayname%", () -> OnyxShop.getInstance().getDisplayName(player)),
         new Replacement("%player_level%", () -> String.valueOf(player.getLevel())),
         new Replacement(
            "%player_balance%",
            () -> OnyxShop.getInstance().formatPrice(ecoType, OnyxShop.getInstance().getEcoHandler().getEcon(ecoType).getBalance(player))
         ),
         new Replacement("%page%", () -> String.valueOf(page)),
         new Replacement("%pages%", () -> String.valueOf(totalPages))
      };
   }

   private Replacement[] getPlaceholders(Player player, EcoType ecoType, int page, int totalPages, ShopSearch.QueryMethod queryMethod) {
      return new Replacement[]{
         new Replacement("%player_name%", player::getName),
         new Replacement("%player_displayname%", () -> OnyxShop.getInstance().getDisplayName(player)),
         new Replacement("%player_level%", () -> String.valueOf(player.getLevel())),
         new Replacement(
            "%player_balance%",
            () -> OnyxShop.getInstance().formatPrice(ecoType, OnyxShop.getInstance().getEcoHandler().getEcon(ecoType).getBalance(player))
         ),
         new Replacement("%page%", () -> String.valueOf(page)),
         new Replacement("%pages%", () -> String.valueOf(totalPages)),
         new Replacement("%search-method%", queryMethod::getName)
      };
   }

   private Translatable replaceTranslations(String rawText) {
      return SendMessage.fromConfig(
         rawText.replace("%translations-shopsearch-change-search-method%", Lang.SHOPSEARCH_CHANGE_SEARCH_METHOD.get().toString())
            .replace("%translations-previous-page%", Lang.PREVIOUS_PAGE.get().toString())
            .replace(
               "%translations-current-page%",
               Lang.CURRENT_PAGE.get().getLegacy().contains("%page%")
                  ? Lang.CURRENT_PAGE.get().toString()
                  : Lang.CURRENT_PAGE.get().builder().append(" %page%/%pages%").build().toString()
            )
            .replace("%translations-next-page%", Lang.NEXT_PAGE.get().toString())
            .replace("%translations-money%", Lang.MONEY.get().toString())
            .replace("%translations-cancel%", Lang.CANCEL.get().toString())
            .replace("%translations-back%", Lang.BACK.get().toString())
      );
   }

   /**
   * Paginated variant of the player-profile entry, with a fallback stack and allowed pages.
   */
   public class Paginated {
      private LocalizedItemStack orElse;
      private NavBar.ItemAction action;
      private boolean skullOwner = false;
      private boolean staticItem = true;
      private boolean disabled = false;
      private List<String> commands;
      private Map<Locale, Map<Integer, Placeholder>> placeholders;
      private String bedrockTexture;

      public Paginated(ItemStack itemStack) {
         if (itemStack == null) {
            this.disabled = true;
            this.orElse = new LocalizedItemStack(new ItemStack(Material.AIR));
         } else {
            this.orElse = new LocalizedItemStack(itemStack);
         }

         this.action = NavBar.ItemAction.NONE;
      }

      public Paginated(ConfigurationSection section) {
         if (section.getString("skullowner").equals("%player_name%")) {
            this.skullOwner = true;
            this.staticItem = false;
         }

         LocalizedItemStack localizedItemStack = OnyxShop.getInstance().createItem.createFillItem(section, null);
         if (localizedItemStack != null && !localizedItemStack.getItem().getType().equals(Material.AIR)) {
            this.placeholders = PlayerProfile.this.getPlaceholders(localizedItemStack);
            if (this.placeholders.values().stream().anyMatch(element -> !element.isEmpty())) {
               this.staticItem = false;
            }

            this.action = PlayerProfile.this.getAction(section, null);
            this.orElse = localizedItemStack;
            this.bedrockTexture = section.getString("bedrock-texture");
         } else {
            this.disabled = true;
         }
      }

      public String getBedrockTexture() {
         return this.bedrockTexture;
      }

      public boolean isDisabled() {
         return this.disabled;
      }

      public NavBar.ItemAction getA() {
         return this.action;
      }

      public List<String> getCommands() {
         return this.commands;
      }

      public ItemStack getItem(Player player, EcoType ecoType, ShopSearch.QueryMethod queryMethod, int page, int totalPages) {
         if (!this.staticItem && this.orElse != null) {
            ItemStack itemStack = this.orElse.getItem(player);
            if (!itemStack.hasItemMeta()) {
               return itemStack;
            } else {
               if (itemStack.getType().equals(XMaterial.PLAYER_HEAD.parseMaterial()) && this.skullOwner) {
                  SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
               }

               ItemMeta itemMeta = itemStack.getItemMeta();
               Map placeholdersFor = PlayerProfile.getPlaceholdersFor(this.placeholders, player);
               if (!placeholdersFor.isEmpty()) {
                  PlayerProfile.this.translateLore(player, ecoType, itemMeta, placeholdersFor, queryMethod, page, totalPages);
               }

               itemStack.setItemMeta(itemMeta);
               return itemStack;
            }
         } else {
            return this.orElse == null ? null : this.orElse.getItem(player);
         }
      }

      public ItemStack getItem(Player player, EcoType ecoType, int page, int totalPages) {
         if (!this.staticItem && this.orElse != null) {
            ItemStack itemStack = this.orElse.getItem(player);
            if (!itemStack.hasItemMeta()) {
               return itemStack;
            } else {
               if (itemStack.getType().equals(XMaterial.PLAYER_HEAD.parseMaterial()) && this.skullOwner) {
                  SkullUtil.setSkullTexture(itemStack, null, player.getName(), true);
               }

               ItemMeta itemMeta = itemStack.getItemMeta();
               Map placeholdersFor = PlayerProfile.getPlaceholdersFor(this.placeholders, player);
               if (!placeholdersFor.isEmpty()) {
                  PlayerProfile.this.translateLore(player, ecoType, itemMeta, placeholdersFor, page, totalPages);
               }

               itemStack.setItemMeta(itemMeta);
               return itemStack;
            }
         } else {
            return this.orElse == null ? null : this.orElse.getItem(player);
         }
      }
   }
}
