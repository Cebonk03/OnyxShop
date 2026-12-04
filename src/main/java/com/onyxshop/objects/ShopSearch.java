package com.onyxshop.objects;

import java.util.LinkedList;
import java.util.function.Consumer;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.providers.UserManager;
import com.onyxshop.util.AnvilGUI;
import com.onyxshop.util.QueryBuilder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
* Search results GUI for shop items. Results are resolved asynchronously and then rendered
* into pages with the search navbar, mirroring the regular shop page layout.
*/
public class ShopSearch extends ShopInventory {
   private Player player;
   private Inventory inv;
   private LinkedList<ShopItem> results;
   private int page;
   private int pages;
   private String search;
   private ShopSearch.QueryMethod currentQuery = OnyxShop.getInstance().defaultSearchMode;
   private final int size;

   public int getPage() {
      return this.page;
   }

   public int getPages() {
      return this.pages;
   }

   public int getSize() {
      return this.results.size();
   }

   public ShopSearch(Player player, String query) {
      this.player = player;
      this.search = query;
      this.size = resolveSize();
      this.getResults(this::init, this.currentQuery, this.search);
   }

   private static int resolveSize() {
      int rows = ConfigManager.getConfig().getInt("shop-search-screen.gui-rows", -1);
      return rows < 1 ? -1 : CalculateAmount.getScreenSlots(rows, OnyxShop.getInstance().navBar.isEnableSearchNav());
   }

   private void init(LinkedList<ShopItem> shopItems) {
      OnyxShop.getInstance()
         .runTaskFor(
            () -> {
               this.results = shopItems;
               int inventorySize = size == -1
                  ? CalculateAmount.getInvSlots(UserManager.getUser(this.player), this.results.size())
                  : size;
               this.inv = OnyxShop.getInstance()
                  .getMetaUtils()
                  .createInventory(
                     this,
                     CalculateAmount.ensureNavbarContent(inventorySize, OnyxShop.getInstance().navBar.isEnableSearchNav()),
                     TitleManager.get(TitleManager.Menu.SHOPSEARCH_RESULT, this.player).replace("%search-query%", this.search)
                  );
               this.pages = Math.max(1, (int)Math.ceil((double)this.results.size() / this.getContentSize()));
               this.open(1);
            },
            this.player
         );
   }

   public void open(int page) {
      if (OnyxShop.getInstance().shopSearch) {
         if (!this.inv.isEmpty()) {
            this.inv.clear();
         }

         this.page = page;
         int contentSize = this.getContentSize();
         int startIndex = page * contentSize - contentSize;

         for (int index = 0; index < Math.min(this.results.size() - startIndex, contentSize); index++) {
            ShopItem shopItem = this.results.get(startIndex + index);
            this.inv.setItem(index, OnyxShop.getInstance().getSection(shopItem.section).updateItem(this.player, shopItem));
         }

         OnyxShop.getInstance().navBar.addSearchNavBar(this.inv, this.player, this.currentQuery.cycle(), page, this.pages);
         this.open(this.player, UserManager.getUser(this.player));
      }
   }

   private void open(Player player, User user) {
      user.setOpenNewGUI(true);
      player.openInventory(this.inv);
   }

   public void cycleQueryMethod() {
      this.currentQuery = this.currentQuery.cycle();
   }

   public void newSearch() {
      new AnvilGUI.Builder()
         .onComplete((player, input) -> {
            this.search = input;
            this.getResults(this::init, this.currentQuery, this.search);
            return AnvilGUI.Response.close();
         })
         .onClose(player -> OnyxShop.getInstance().runTaskLaterFor(this.player::updateInventory, this.player, 1L))
         .itemLeft(new ItemStack(Material.PAPER))
         .text(this.search)
         .title(Lang.SHOPSEARCH_TITLE.get(this.player).getLegacy())
         .plugin(OnyxShop.getInstance())
         .open(this.player);
   }

   public ShopItem getShopItemForSlot(int slot) {
      int contentSize = this.getContentSize();
      int offset = this.page * contentSize - contentSize;
      return this.results.get(offset + slot);
   }

   private int getContentSize() {
      int inventorySize = this.inv != null ? this.inv.getSize() : (size == -1 ? 54 : size);
      return Math.max(1, inventorySize - (OnyxShop.getInstance().navBar.isEnableSearchNav() ? 9 : 0));
   }

   private void getResults(Consumer<LinkedList<ShopItem>> task, ShopSearch.QueryMethod queryMethod, String shopId) {
      if (OnyxShop.getInstance().shopSearch) {
         OnyxShop.getInstance().runTaskAsync(() -> {
            LinkedList results = null;
            QueryBuilder queryBuilder = OnyxShop.getInstance().getQueryBuilder();
            switch (queryMethod) {
               case BY_NAME:
                  results = queryBuilder.queryByName(shopId);
                  break;
               case BY_TYPE:
                  results = queryBuilder.queryByType(shopId);
            }

            task.accept(results);
         });
      }
   }

   @Override
   public Inventory getInventory() {
      return this.inv;
   }

   /**
   * Supported search strategies; each knows how to move to the next one.
   */
   public static enum QueryMethod {
      BY_NAME,
      BY_TYPE;

      private QueryMethod() {
      }

      public String getName() {
         String name = "SHOPSEARCH_METHOD_" + this.name();
         return Lang.valueOf(name).get().getLegacy();
      }

      public ShopSearch.QueryMethod cycle() {
         switch (this) {
            case BY_NAME:
               return BY_TYPE;
            case BY_TYPE:
               return BY_NAME;
            default:
               return BY_NAME;
         }
      }
   }
}
