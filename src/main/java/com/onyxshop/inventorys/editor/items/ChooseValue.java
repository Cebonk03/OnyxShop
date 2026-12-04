package com.onyxshop.inventorys.editor.items;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.inventorys.editor.ItemEditor;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.objects.SectionItem;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.providers.enchantments.SimpleEnchantment;
import com.onyxshop.util.FireworkUtil;
import com.onyxshop.util.ItemBuilder;
import com.onyxshop.util.PotionTypes;
import com.onyxshop.util.XMaterial;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

/**
 * Paged chooser for the value of an item option, filtered by the player's current search
 * query. Renders one page of candidate values (materials, recipes, enchantments, potion
 * types, spawner types, firework colors or sub-sections) and tags each with its index.
 */
public class ChooseValue extends ItemEditor {
   private final ShopItem item;
   private final com.onyxshop.methodes.ItemEditor.Option option;
   private final com.onyxshop.methodes.ItemEditor.Action action;
   private final int index;
   private final int page;
   private int allPages;
   private final String query;

   public ChooseValue(ChooseValue chooseValue, Player player, int pageNumber) {
      this(player, chooseValue.item, chooseValue.option, chooseValue.action, chooseValue.index, pageNumber, chooseValue.query);
   }

   public ChooseValue(
      Player player,
      ShopItem shopItem,
      com.onyxshop.methodes.ItemEditor.Option option,
      com.onyxshop.methodes.ItemEditor.Action action,
      int itemIndex,
      int pageNumber
   ) {
      this(player, shopItem, option, action, itemIndex, pageNumber, "");
   }

   public ChooseValue(
      Player player,
      ShopItem shopItem,
      com.onyxshop.methodes.ItemEditor.Option option,
      com.onyxshop.methodes.ItemEditor.Action action,
      int itemIndex,
      int pageNumber,
      String searchQuery
   ) {
      this.item = shopItem;
      this.option = option;
      this.action = action;
      this.index = itemIndex;
      this.page = pageNumber;
      this.query = searchQuery;
      this.initInventory(player, searchQuery);
      this.fillInventory();
      this.open(player);
   }

   private void initInventory(Player player, String playerName) {
      ItemStack itemStack = this.action != com.onyxshop.methodes.ItemEditor.Action.ADD_ITEM && !this.item.hasItemError()
         ? this.item.getShopItem()
         : null;
      ArrayList<ItemStack> displayItems = new ArrayList<>();
      int pageOffset = this.page * 45 - 45;
      int totalEntries = 0;
      int visibleEntries = 0;
      int addedCount = 0;
      switch (this.option) {
         case MATERIAL:
         case RECIPES:
            List<ItemStack> supportedItems = OnyxShop.getInstance().getSupportedItems();
            if (!playerName.isEmpty()) {
               supportedItems = supportedItems.stream().filter(element -> element.getType().name().toLowerCase(Locale.ROOT).contains(playerName)).collect(Collectors.toList());
            }

            totalEntries = supportedItems.size() - (itemStack == null ? 0 : 1);
            visibleEntries = totalEntries - pageOffset;

            for (int index = 0; index < visibleEntries && addedCount < 45; index++) {
               ItemStack entryItem = (ItemStack)supportedItems.get(pageOffset + index);
               if (itemStack == null || !entryItem.getType().equals(itemStack.getType())) {
                  displayItems.add(entryItem);
                  addedCount++;
               }
            }
            break;
         case ENCHANTMENTS:
            List<SimpleEnchantment> availableEnchants = OnyxShop.getInstance().enchantsProvider.getAvailableEnchants();
            if (!playerName.isEmpty()) {
               availableEnchants = availableEnchants.stream().filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).contains(playerName)).collect(Collectors.toList());
            }

            List<SimpleEnchantment> enchantsOfItem = OnyxShop.getInstance().enchantsProvider.getEnchantsOfItem(itemStack);
            SimpleEnchantment simpleEnchantment = this.itemEditor.getChosenEnchantment(this.item.section, this.item.itemLoc, this.index);
            totalEntries = availableEnchants.size() - enchantsOfItem.size();
            visibleEntries = totalEntries - pageOffset;

            for (int size = 0; size < visibleEntries + enchantsOfItem.size() && addedCount < 45; size++) {
               SimpleEnchantment candidateEnchant = (SimpleEnchantment)availableEnchants.get(pageOffset + size);
               if (enchantsOfItem.isEmpty()
                  || simpleEnchantment != null && simpleEnchantment.getKey().equals(candidateEnchant.getKey())
                  || enchantsOfItem.stream().noneMatch(enchantment -> enchantment.getKey().equals(candidateEnchant.getKey()))) {
                  displayItems.add(candidateEnchant.getBook());
                  addedCount++;
               }
            }
            break;
         case POTIONTYPES:
            List<PotionTypes> instance = OnyxShop.getInstance().supportedPots;
            if (!playerName.isEmpty()) {
               instance = instance.stream().filter(element -> element.name().toLowerCase(Locale.ROOT).contains(playerName)).collect(Collectors.toList());
            }

            List<PotionTypes> potionTypes = PotionTypes.getPotionTypes(itemStack);
            PotionEffect potionEffect = this.itemEditor.getChosenPotionEffectType(this.item.section, this.item.itemLoc, this.index);
            totalEntries = instance.size() - potionTypes.size();
            visibleEntries = totalEntries - pageOffset;

            for (int index = 0; index < visibleEntries + potionTypes.size() && addedCount <= 45; index++) {
               PotionTypes potionEntry = (PotionTypes)instance.get(pageOffset + index);
               if (potionTypes.isEmpty() || potionEffect != null && potionEffect.equals(potionEntry.parsePotionEffect()) || !potionTypes.contains(potionEntry)) {
                  displayItems.add(potionEntry.getPotion());
                  addedCount++;
               }
            }
            break;
         case SPAWNERTYPE:
            List<ItemStack> spawnerEntities = OnyxShop.getInstance().supportedEntities;
            if (!playerName.isEmpty()) {
               spawnerEntities = spawnerEntities.stream()
                  .filter(element -> element.getItemMeta().getDisplayName().toLowerCase(Locale.ROOT).contains(playerName))
                  .collect(Collectors.toList());
            }

            String spawnedType = OnyxShop.getInstance().getSpawnerManager().getProvider().getSpawnedType(itemStack);
            totalEntries = spawnerEntities.size() - (spawnedType == null ? 0 : 1);
            visibleEntries = totalEntries - pageOffset;

            for (int index = 0; index < visibleEntries && addedCount <= 45; index++) {
               ItemStack entryItem = (ItemStack)spawnerEntities.get(pageOffset + index);
               if (itemStack != null && !entryItem.getItemMeta().getDisplayName().equalsIgnoreCase(spawnedType)) {
                  displayItems.add(entryItem);
                  addedCount++;
               }
            }
            break;
         case FIREWORK_COLORS:
         case FIREWORK_FADE_COLORS:
            List<FireworkUtil.FireworkColor> availableColors = Arrays.asList(FireworkUtil.FireworkColor.values());
            if (!playerName.isEmpty()) {
               availableColors = availableColors.stream().filter(color -> color.name().toLowerCase(Locale.ROOT).contains(playerName)).collect(Collectors.toList());
            }

            List<FireworkUtil.FireworkColor> selectedColors = FireworkUtil.FireworkColor.matchColorsNames(
               ConfigManager.getShop(this.item.section).getStringList("pages." + this.item.itemLoc + "." + this.option.getKey())
            );
            totalEntries = 16 - selectedColors.size();
            visibleEntries = totalEntries;

            for (FireworkUtil.FireworkColor fireworkColor : availableColors) {
               if (!selectedColors.contains(fireworkColor)) {
                  ItemBuilder itemBuilder = new ItemBuilder(XMaterial.matchXMaterial("WOOL:" + fireworkColor.getId()).get().parseItem())
                     .withDisplayName(
                        OnyxShop.getInstance().version >= 116
                           ? ChatColor.of(fireworkColor.getColor()) + OnyxShop.getInstance().getMaterialName(fireworkColor.name())
                           : OnyxShop.getInstance().getMaterialName(fireworkColor.name())
                     );
                  displayItems.add(itemBuilder.build());
               }
            }
            break;
         case SUB_SECTION:
            Collection<SectionItem> sections = OnyxShop.getInstance().getSectionItems().values();
            if (!playerName.isEmpty()) {
               sections = sections.stream().filter(section -> section.section.toLowerCase(Locale.ROOT).contains(playerName)).collect(Collectors.toList());
            }

            totalEntries = sections.size() - (this.item.isLinked() ? 1 : 0);
            visibleEntries = totalEntries;

            for (SectionItem sectionItem : sections) {
               displayItems.add(
                  OnyxShop.getInstance().versionHandler.setNBTString(new ItemBuilder(sectionItem.getItem(player)).removeLore().build(), "section", sectionItem.section)
               );
            }
      }

      this.allPages = (int)Math.ceil(totalEntries / 45.0);
      int slots = CalculateAmount.getSlots(visibleEntries);
      this.inv = OnyxShop.getInstance().getMetaUtils().createInventory(this, slots, TitleManager.get(TitleManager.Menu.ITEM_EDITOR_CHOOSE_VALUE, player));

      for (ItemStack displayItem : displayItems) {
         this.inv.addItem(new ItemStack[]{displayItem});
      }

      this.inv.setItem(slots - 5, this.getCompass());
      this.inv.setItem(slots - 9, OnyxShop.getInstance().createItem.getPlayerReminder(player, false));
      this.inv.setItem(slots - 1, new ItemBuilder(Material.BARRIER).withDisplayName(Lang.BACK.get()).build());
      this.inv.setItem(slots - 6, new ItemBuilder(XMaterial.RED_STAINED_GLASS_PANE.parseItem()).withDisplayName(Lang.PREVIOUS_PAGE.get()).build());
      this.inv.setItem(slots - 4, new ItemBuilder(XMaterial.LIGHT_BLUE_STAINED_GLASS_PANE.parseItem()).withDisplayName(Lang.NEXT_PAGE.get()).build());
   }

   private ItemStack getCompass() {
      ItemStack itemStack = new ItemBuilder(XMaterial.COMPASS.parseItem())
         .withDisplayName(Lang.CURRENT_PAGE.get().getLegacy() + " " + this.page + "/" + this.allPages)
         .build();
      ItemBuilder itemBuilder = new ItemBuilder(itemStack).addLore(org.bukkit.ChatColor.GREEN + "Click to search by name");
      if (!this.query.isEmpty()) {
         itemBuilder.addLore(org.bukkit.ChatColor.BLUE + "Current search: " + org.bukkit.ChatColor.WHITE + this.query);
      }

      return itemBuilder.build();
   }

   public ShopItem getItem() {
      return this.item;
   }

   public com.onyxshop.methodes.ItemEditor.Option getOption() {
      return this.option;
   }

   public com.onyxshop.methodes.ItemEditor.Action getAction() {
      return this.action;
   }

   public int getIndex() {
      return this.index;
   }

   public int getPage() {
      return this.page;
   }

   public int getAllPages() {
      return this.allPages;
   }

   public String getQuery() {
      return this.query;
   }
}
