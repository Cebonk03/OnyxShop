package com.onyxshop;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.math.RoundingMode;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import com.onyxshop.api.OnyxShopHook;
import com.onyxshop.commands.SellGUI;
import com.onyxshop.commands.Sellall;
import com.onyxshop.commands.Shop;
import com.onyxshop.commands.ShopGive;
import com.onyxshop.commands.Sreload;
import com.onyxshop.commands.editshop.CommandManager;
import com.onyxshop.events.JoinEvent;
import com.onyxshop.events.LevelEvent;
import com.onyxshop.events.LocaleChangeEvent;
import com.onyxshop.events.MenuHandler;
import com.onyxshop.events.delayed.DelayedLoadListener;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.ScheduleCache;
import com.onyxshop.files.TransactionLog;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.methodes.CreateItem;
import com.onyxshop.methodes.ItemEditor;
import com.onyxshop.methodes.ProviderManager;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.methodes.StartupReload;
import com.onyxshop.methodes.UpdateChecker;
import com.onyxshop.metrics.Metrics;
import com.onyxshop.objects.DisplayItem;
import com.onyxshop.objects.LoreFormatter;
import com.onyxshop.objects.SectionItem;
import com.onyxshop.objects.ShopInventory;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.ShopSearch;
import com.onyxshop.objects.bedrock.BedrockInventorys;
import com.onyxshop.objects.mappings.ClickMappings;
import com.onyxshop.objects.navbar.NavBar;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.objects.shops.types.RotatingShop;
import com.onyxshop.providers.DelayedCommandProvider;
import com.onyxshop.providers.DynamicPricingProvider;
import com.onyxshop.providers.EconomyProvider;
import com.onyxshop.providers.EnchantCostProvider;
import com.onyxshop.providers.EnchantsProvider;
import com.onyxshop.providers.GeyserModule;
import com.onyxshop.providers.ItemManager;
import com.onyxshop.providers.JobPoolProvider;
import com.onyxshop.providers.LimitedSellProvider;
import com.onyxshop.providers.LimitedStockProvider;
import com.onyxshop.providers.ModifierManager;
import com.onyxshop.providers.PermissionManager;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.RequirementManager;
import com.onyxshop.providers.ScheduleManager;
import com.onyxshop.providers.SpawnerManager;
import com.onyxshop.providers.StandProvider;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.providers.UserManager;
import com.onyxshop.providers.placeholders.handler.PlaceholderProvider;
import com.onyxshop.util.BukkitMeta;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.CommandHelper;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.EconomyHandler;
import com.onyxshop.util.EconomyType;
import com.onyxshop.util.InventoryUtil;
import com.onyxshop.util.MetaUtils;
import com.onyxshop.util.PotionTypes;
import com.onyxshop.util.QueryBuilder;
import com.onyxshop.util.ReflectUtil;
import com.onyxshop.util.ServerInfo;
import com.onyxshop.util.SkullUtil;
import com.onyxshop.util.SoundEffects;
import com.onyxshop.util.XEnchantment;
import com.onyxshop.util.XMaterial;
import com.onyxshop.util.exceptions.ConfigLoadException;
import com.onyxshop.util.scheduler.ScheduledTask;
import com.onyxshop.util.scheduler.ServerScheduler;
import com.onyxshop.util.scheduler.schedulers.BukkitScheduler;
import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.permission.Permission;
import org.apache.commons.lang.Validate;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.command.CommandMap;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Plugin bootstrap and global service locator: enabling loads configuration and item data, wires
 * the economy/item providers and registers commands and listeners, while the getters expose those
 * shared services to menus, commands and the public API. It also provides a scheduler facade that
 * delegates to the Folia scheduler when present and to the Bukkit scheduler otherwise, so callers
 * must keep the returned tasks and avoid blocking work.
 */
public final class OnyxShop extends JavaPlugin {
   public final int version = ServerInfo.getVersion().getVersion();
   public final boolean spigot = this.isSpigotServer();
   private Map<String, SectionItem> sectionItems = new HashMap<>();
   private Map<Integer, String> mainMenuItemSlots = new HashMap<>();
   private Map<String, ShopSection> sections = new HashMap<>();
   private List<String> shopSections = new ArrayList<>();
   private Map<String, Translatable> sectionTitles = new HashMap<>();
   private Map<String, Translatable> bedrockSectionTitles = new HashMap<>();
   public final List<String> supportedMatNames = this.setSupportedMatNames();
   public final List<ItemStack> supportedItems = this.setSupportedItems();
   public final List<Enchantment> supportedEnchants = this.setSupportedEnchantments();
   public final List<PotionTypes> supportedPots = PotionTypes.getSupportedPotions();
   public final List<ItemStack> supportedEntities = this.setSupportedEntities();
   public final Map<String, List<ShopItem>> shopItemsByMaterialName = new HashMap<>();
   public List<String> ignoredNBTData;
   public List<GameMode> bannedGamemodes = new ArrayList<>();
   private final Map<String, HashMap<String, Double>> sellMultipliers = new HashMap<>();
   private final Map<String, HashMap<String, Double>> discounts = new HashMap<>();
   public Map<EntityType, Translatable> spawnerNames = new HashMap<>();
   private final EconomyHandler ecoHandler = new EconomyHandler(this);
   public Permission permissions;
   private Locale locale;
   public boolean itemStock;
   public boolean itemStockLore;
   public boolean boughtItemsLore;
   public boolean commandItems = true;
   public boolean dropItemsOnGround;
   public boolean allowIllegalStacks;
   public boolean useItemEditor = true;
   public boolean shopSearch;
   public boolean nbtItems = true;
   public boolean rotatingShops = true;
   public int maxShopSize;
   public int mainMenuSize;
   public boolean dynamicPricing;
   public boolean bedrock;
   public boolean resizeGUI;
   public boolean bedrockMenus;
   public boolean sellLimits;
   public boolean sellShulkers;
   public boolean placeholders = true;
   public boolean MMB;
   public boolean permissionLore;
   public boolean permissionRankName;
   public boolean requirements = true;
   public boolean aPrices = true;
   public boolean seasonalLore;
   public boolean displayCache;
   public boolean matchMeta;
   public boolean paperMeta;
   public boolean perPlayerLanguages;
   public ShopSearch.QueryMethod defaultSearchMode;
   public boolean allowUnsafeEnchants;
   public boolean allowEnchanted;
   public boolean discountsActive;
   public boolean multipliers;
   public boolean useItemName;
   public boolean prefixSuffix = true;
   public boolean shopStands;
   public boolean shopSigns;
   private static OnyxShop instance;
   public VersionHandler versionHandler;
   public StartupReload startupReload = new StartupReload(this);
   private SendMessage sendMessage = new SendMessage(this);
   public CalculateAmount calculateAmount = new CalculateAmount(this);
   public CreateItem createItem = new CreateItem(this);
   public ItemEditor itemEditor = new ItemEditor(this);
   public EnchantsProvider enchantsProvider = new EnchantsProvider();
   private final EnchantCostProvider enchantCostManager = new EnchantCostProvider(this);
   public PermissionManager permissionManager;
   public NavBar navBar = new NavBar(this);
   public MenuHandler menuHandler;
   private JoinEvent joinEvent;
   private final OnyxShopHook api = new OnyxShopHook(this);
   private CommandMap commandMap;
   private final List<org.bukkit.command.Command> registeredCommands = new ArrayList<>();
   public UpdateChecker updateChecker;
   private final TitleManager titleManager = new TitleManager();
   private final TransactionLog transactionLog = new TransactionLog(this);
   private final SoundEffects soundEffects = new SoundEffects(this);
   private final UserManager userManager = new UserManager(this);
   private final ConfigManager configManager = new ConfigManager(this);
   private final ScheduleManager scheduleManager = new ScheduleManager(this);
   private final RequirementManager requirementManager = new RequirementManager(this);
   private final DelayedCommandProvider delayedCommandProvider = new DelayedCommandProvider(this);
   private final ProviderManager providerManager = new ProviderManager(this);
   private final CommandHelper cmdHelper = new CommandHelper(this);
   private final JobPoolProvider jobPoolProvider = new JobPoolProvider(this);
   private BedrockInventorys bedrockInventorys;
   private GeyserModule geyserModule;
   private PlaceholderProvider placeholderProvider;
   private QueryBuilder queryBuilder = new QueryBuilder(this);
   private LoreFormatter loreFormatter;
   private ModifierManager modifierManager;
   private PlaceholderAPIHook papiHook;
   private ScheduleCache scheduleCache;
   private StandProvider standProvider;
   private final ItemManager itemManager = new ItemManager(this);
   private final SkullUtil skullUtil = new SkullUtil(this);
   private final ServerScheduler scheduler = this.getScheduler();
   private MetaUtils metaUtils;
   private ClickMappings mappings;
   private Chat chat;
   private final SpawnerManager spawnerManager = new SpawnerManager(this);

   public OnyxShop() {
   }

   public static OnyxShop getInstance() {
      return instance;
   }

   public void onEnable() {
      long startTime = System.currentTimeMillis();
      instance = this;
      this.loadMetaUtils();
      this.getConfigManager().loadConfig();
      this.getConfigManager().loadGui();
      this.getConfigManager().loadModules();
      this.getConfigManager().loadIntegrations();
      Lang.CONFIGS_RELOADED.reload();
      this.metaUtils.update();
      this.getConfigManager().init();
      this.getConfigManager().validate();
      this.enableGeyserExtension();
      this.enableBedrockMenus();
      if (ConfigManager.badYaml == null) {
         this.startupReload.setupPluginVersion();
         SendMessage.init();
         OnyxShopHook.setPlugin(this);
         this.itemManager.registerHooks();
         if (!this.ecoHandler.registerPaymentSolutions()) {
            this.getServer().getPluginManager().disablePlugin(this);
            return;
         }

         this.mappings = new ClickMappings(null);
         this.spawnerManager.init();
         this.setPapiHook(new PlaceholderAPIHook());
         if (!this.itemManager.doWait() && !this.spawnerManager.doWait() && !this.ecoHandler.doWait() && !this.papiHook.doWait()) {
            this.setPermManager(new PermissionManager(this));
            this.setModifierManager(new ModifierManager(this));
            this.setScheduleCache(new ScheduleCache(this));
            this.delayedCommandProvider.loadDelayedCommands();
            this.userManager.init();
            this.enchantsProvider.init();
            this.spawnerManager.initDelayed();
            this.setupPlaceholderStore();
            this.jobPoolProvider.init();
            this.startupReload.checkDebugMode();
            this.startupReload.loadInventoryTitles();
            this.providerManager.reloadProviders();
            // The transaction log persists through the provider database, so it must be built
            // only after reloadProviders() has assigned one.
            this.getTransactionLog().setup();
            this.startupReload.loadItems(false);
            this.soundEffects.reload();
            this.registerPermissions();
            SendMessage.infoMessage(Lang.DONE.get().replace("%millis%", String.valueOf(System.currentTimeMillis() - startTime)));
         } else {
            DelayedLoadListener delayedLoadListener = new DelayedLoadListener(
               this, this::loadDelayed, this.itemManager.doWait(), this.spawnerManager.doWait(), this.ecoHandler.doWait(), this.papiHook.doWait()
            );
            this.getServer().getPluginManager().registerEvents(delayedLoadListener, this);
         }

         this.updateChecker = new UpdateChecker();
      } else {
         SendMessage.errorMessage("Skipping all settings and item loading because the configuration files could not be loaded...");
      }

      if (this.checkForGson() && ConfigManager.getIntegrations() != null) {
         int bstatsId = ConfigManager.getIntegrations().getInt("bstats-id", 0);
         if (bstatsId > 0) {
            new Metrics(this, (short)bstatsId);
         }
      }

      this.registerEvents();
      this.registerCommands();
      this.reloadPlayerData();
   }

   private void loadDelayed() {
      this.setPermManager(new PermissionManager(this));
      this.setModifierManager(new ModifierManager(this));
      this.setScheduleCache(new ScheduleCache(this));
      this.delayedCommandProvider.loadDelayedCommands();
      this.userManager.init();
      this.enchantsProvider.init();
      this.spawnerManager.initDelayed();
      this.setupPlaceholderStore();
      this.startupReload.checkDebugMode();
      this.startupReload.loadInventoryTitles();
      this.providerManager.reloadProviders();
      this.getTransactionLog().setup();
      this.startupReload.loadItems(false);
      this.soundEffects.reload();
      this.registerPermissions();
      SendMessage.infoMessage("Completed delayed loading.");
   }

   public void onDisable() {
      if (this.commandMap != null) {
         for (org.bukkit.command.Command command : this.registeredCommands) {
            command.unregister(this.commandMap);
         }

         this.registeredCommands.clear();
      }

      OnyxShopHook.clear();
      this.closeOpenGUIS();
      this.transactionLog.saveUnsaved();
      if (this.skullUtil != null) {
         this.skullUtil.saveCache();
      }

      this.supportedMatNames.clear();
      this.supportedEnchants.clear();
      this.supportedEntities.clear();
      this.supportedItems.clear();
      this.supportedPots.clear();
      this.discounts.clear();
      this.spawnerNames.clear();
      this.stopProviders();
      this.sections.clear();
      Lang.DISABLING_PLUGIN.clearMessages();
      this.scheduler.cancelTasks(this);
      Bukkit.getPluginManager().disablePlugin(instance);
      instance = null;
      SendMessage.logDebugMessage("Completed disable tasks, shutting down...");
   }

   public ShopItem getShopItem(String shopId) {
      ShopSection section = this.sections.get(shopId.split("\\.")[0]);
      return section == null ? null : section.getShopItem(shopId);
   }

   public ShopItem getShopItem(String shopId, String itemId) {
      ShopSection section = this.sections.get(shopId);
      return section == null ? null : section.getShopItem(shopId + "." + itemId);
   }

   public DisplayItem getDisplayItem(String itemId) {
      ShopSection section = this.sections.get(itemId.split("\\.")[0]);
      return section == null ? null : section.getDisplayItem(itemId);
   }

   public DisplayItem getDisplayItem(String itemId, String itemIndex) {
      ShopSection section = this.sections.get(itemId);
      return section == null ? null : section.getDisplayItem(itemId + "." + itemIndex);
   }

   public void resetDynamicPricing(Object sender) {
      this.providerManager.resetDynamicPricing(sender);
   }

   public TransactionLog getTransactionLog() {
      return this.transactionLog;
   }

   public DynamicPricingProvider getDynamicPricingProvider() {
      return this.providerManager.getDynamicPricingProvider();
   }

   public ProviderManager getProviderManager() {
      return this.providerManager;
   }

   public LimitedStockProvider getLimitedStockProvider() {
      return this.providerManager.getLimitedStockProvider();
   }

   public LimitedSellProvider getLimitedSellProvider() {
      return this.providerManager.getLimitedSellProvider();
   }

   public Map<Integer, String> getMainMenuItemSlots() {
      return this.mainMenuItemSlots;
   }

   public String getMainMenuSectionForSlot(int slot) {
      return this.mainMenuItemSlots.get(slot);
   }

   public void setMainMenuItemSlots(Map<Integer, String> itemIds) {
      this.mainMenuItemSlots = itemIds;
   }

   public Map<String, SectionItem> getSectionItems() {
      return this.sectionItems;
   }

   public void setSectionItems(Map<String, SectionItem> sectionItems) {
      this.sectionItems = sectionItems;
   }

   public SectionItem getSectionItem(String sectionId) {
      return this.sectionItems.get(sectionId);
   }

   public void addSection(String sectionId, ShopSection section) {
      this.sections.put(sectionId, section);
   }

   public Map<String, ShopSection> getSections() {
      return this.sections;
   }

   public ShopSection getSection(String sectionId) {
      return this.sections.get(sectionId);
   }

   public ShopType getShopType(String shopId) {
      ShopSection section = this.sections.get(shopId);
      return section != null ? section.getType() : this.configManager.getShopType(shopId);
   }

   public void setShopSections(List<String> shopIds) {
      this.shopSections = shopIds;
   }

   public void removeShopSection(String shopId) {
      this.shopSections.remove(shopId);
   }

   public List<String> getShopSections() {
      return this.shopSections;
   }

   public List<String> getSupportedMatNames() {
      return this.supportedMatNames;
   }

   public List<ItemStack> getSupportedItems() {
      return this.supportedItems;
   }

   public void addSpawnerName(EntityType entityType, Translatable displayName) {
      this.spawnerNames.put(entityType, displayName);
   }

   public Translatable getSpawnerName(EntityType entityType) {
      return this.spawnerNames.get(entityType);
   }

   public boolean isSeasonalPricing() {
      return this.modifierManager.hasSeasonalPrices();
   }

   private void setModifierManager(ModifierManager modifierManager) {
      this.modifierManager = modifierManager;
   }

   public void reloadModifiers() {
      this.modifierManager.reloadModifiers();
   }

   public void setPapiHook(PlaceholderAPIHook placeholderAPIHook) {
      this.papiHook = placeholderAPIHook;
   }

   public PlaceholderAPIHook getPapiHook() {
      return this.papiHook;
   }

   public ItemManager getItemManager() {
      return this.itemManager;
   }

   public ScheduleCache getScheduleCache() {
      return this.scheduleCache;
   }

   private void setScheduleCache(ScheduleCache scheduleCache) {
      this.scheduleCache = scheduleCache;
   }

   public void setStandProvider(StandProvider standProvider) {
      this.standProvider = standProvider;
   }

   public StandProvider getStandProvider() {
      return this.standProvider;
   }

   public DelayedCommandProvider getDelayedCommandProvider() {
      return this.delayedCommandProvider;
   }

   public JobPoolProvider getJobPoolProvider() {
      return this.jobPoolProvider;
   }

   public ModifierManager getModifierManager() {
      return this.modifierManager;
   }

   public BedrockInventorys getBedrockInventorys() {
      return this.bedrockInventorys;
   }

   private void enableGeyserExtension() {
      if (ConfigManager.getGui() == null) {
         return;
      }

      if (ConfigManager.getGui().getBoolean("bedrock.pre-register-skulls", false)) {
         if (this.getServer().getPluginManager().getPlugin("Geyser-Spigot") == null) {
            SendMessage.errorMessage("Cannot enable Geyser hook: Failed to find Geyser-Spigot");
         } else {
            this.geyserModule = new GeyserModule(this);
         }
      }
   }

   private void enableBedrockMenus() {
      if (ConfigManager.getGui() == null) {
         return;
      }

      if (ConfigManager.getGui().getBoolean("bedrock.forms.enabled", false)) {
         if (this.getServer().getPluginManager().getPlugin("Floodgate") != null) {
            this.bedrockInventorys = new BedrockInventorys(this);
         }
      }
   }

   public HashMap<String, Double> getDiscounts(String sectionId) {
      return this.discounts.get(sectionId);
   }

   public void setDiscounts(HashMap<String, HashMap<String, Double>> discountsBySection) {
      if (!this.discounts.isEmpty()) {
         this.discounts.clear();
      }

      this.discounts.putAll(discountsBySection);
   }

   public boolean hasDiscount(String sectionId) {
      return this.discounts.containsKey(sectionId);
   }

   public HashMap<String, Double> getMultipliers(String sectionId) {
      return this.sellMultipliers.get(sectionId);
   }

   public boolean hasMultiplier(String sectionId) {
      return this.sellMultipliers.containsKey(sectionId);
   }

   public void setSellMultipliers(HashMap<String, HashMap<String, Double>> multipliersBySection) {
      if (!this.sellMultipliers.isEmpty()) {
         this.sellMultipliers.clear();
      }

      this.sellMultipliers.putAll(multipliersBySection);
   }

   public Map<String, Translatable> getSectionTitles() {
      return this.sectionTitles;
   }

   public void setSectionTitles(HashMap<String, Translatable> sectionTitles) {
      this.sectionTitles = sectionTitles;
   }

   public Translatable getSectionTitle(String sectionId) {
      return this.sectionTitles.get(sectionId);
   }

   public Map<String, Translatable> getBedrockSectionTitles() {
      return this.bedrockSectionTitles;
   }

   public void setBedrockSectionTitles(HashMap<String, Translatable> bedrockSectionTitles) {
      this.bedrockSectionTitles = bedrockSectionTitles;
   }

   public Translatable getBedrockSectionTitle(String sectionId) {
      return this.bedrockSectionTitles.get(sectionId);
   }

   public ConfigManager getConfigManager() {
      return this.configManager;
   }

   public void setLoreFormatter(LoreFormatter loreFormatter) {
      this.loreFormatter = loreFormatter;
   }

   public LoreFormatter getLoreFormatter() {
      return this.loreFormatter;
   }

   public String getDisplayName(Player player, String name) {
      try {
         return this.chat != null && this.prefixSuffix
            ? this.getPlayerPrefix(player) + ChatColor.getLastColors(name.split("%player_displayname%")[0]) + player.getDisplayName() + this.getPlayerSuffix(player)
            : player.getDisplayName();
      } catch (ArrayIndexOutOfBoundsException exception) {
         return this.getPlayerPrefix(player) + player.getDisplayName() + this.getPlayerSuffix(player);
      }
   }

   public String getDisplayName(Player player) {
      return this.chat != null && this.prefixSuffix ? this.getPlayerPrefix(player) + player.getDisplayName() + this.getPlayerSuffix(player) : player.getDisplayName();
   }

   private String getPlayerPrefix(Player player) {
      return !this.chat.getPlayerPrefix(player).isEmpty() ? ChatUtil.formatColors(this.chat.getPlayerPrefix(player) + "&r ").replace("&", "") : "";
   }

   private String getPlayerSuffix(Player player) {
      return !this.chat.getPlayerSuffix(player).isEmpty() ? ChatUtil.formatColors("&r " + this.chat.getPlayerSuffix(player)).replace("&", "") : "";
   }

   public RequirementManager getRequirementManager() {
      return this.requirementManager;
   }

   public SoundEffects getSoundEffects() {
      return this.soundEffects;
   }

   public SpawnerManager getSpawnerManager() {
      return this.spawnerManager;
   }

   public EnchantCostProvider getEnchantCostManager() {
      return this.enchantCostManager;
   }

   public EconomyHandler getEcoHandler() {
      return this.ecoHandler;
   }

   private void setPermManager(PermissionManager permissionManager) {
      this.permissionManager = permissionManager;
   }

   public PermissionManager getPermissionManager() {
      return this.permissionManager;
   }

   public QueryBuilder getQueryBuilder() {
      return this.queryBuilder;
   }

   public ScheduleManager getScheduleManager() {
      return this.scheduleManager;
   }

   public TitleManager getTitleManager() {
      return this.titleManager;
   }

   public void reloadPlayerData() {
      this.userManager.reloadPlayerData();
   }

   public void updateClickMappings() {
      this.mappings = new ClickMappings(null);
   }

   public MetaUtils getMetaUtils() {
      return this.metaUtils;
   }

   public ClickMappings getClickMappings() {
      return this.mappings;
   }

   private void registerPermissions() {
      try {
         this.registerPermission("shop", "Gives access to all shop category's");
         this.registerPermission("sellall", "Allows players to sell items to every shop section with the /sellall command");
         this.registerPermission("sellallitem", "Allows players to sell items to every shop section with the /sellall <item> command");
         this.registerPermission("sellallhand", "Allows players to sell items to every shop section with the /sellall hand command");
         this.registerPermission("sellgui", "Allows players to sell items to every shop section with the SellGUI screen");

         for (ShopSection section : this.sections.values()) {
            this.registerItemPermissions(section);
         }
      } catch (IllegalArgumentException exception) {
         SendMessage.logDebugMessage("Failed to register permissions, ignore this if you reloaded the plugin.");
         SendMessage.logDebugMessage(exception.getMessage());
      }
   }

   private void registerPermission(String permission, String description) {
      org.bukkit.permissions.Permission registeredPermission = new org.bukkit.permissions.Permission(
         "OnyxShop." + permission + ".all", description, PermissionDefault.TRUE, this.getChildren(permission)
      );
      this.getServer().getPluginManager().addPermission(registeredPermission);
   }

   private Map<String, Boolean> getChildren(String permissionGroup) {
      HashMap children = new HashMap();

      for (ShopSection section : this.sections.values()) {
         children.put("OnyxShop." + permissionGroup + "." + section.getSection().toLowerCase(Locale.ENGLISH), true);
      }

      return children;
   }

   private void registerItemPermissions(ShopSection section) {
      for (ShopItem shopItem : section.getShopItems()) {
         try {
            if (shopItem.getPermission() != null && !shopItem.getPermission().isEmpty()) {
               HashMap childPermissions = new HashMap();

               for (String commandName : new String[]{"sellall", "sellallitem", "sellallhand", "sellgui"}) {
                  childPermissions.put("OnyxShop." + commandName + "." + section.getSection().toLowerCase(Locale.ENGLISH) + ".item." + shopItem.getPermission(), true);
               }

               this.getServer()
                  .getPluginManager()
                  .addPermission(
                     new org.bukkit.permissions.Permission(
                        "OnyxShop.shop." + section.getSection().toLowerCase(Locale.ENGLISH) + ".item." + shopItem.getPermission(), PermissionDefault.FALSE, childPermissions
                     )
                  );
            }
         } catch (IllegalArgumentException exception) {
         }
      }
   }

   private void registerEvents() {
      this.menuHandler = new MenuHandler(this);
      this.getServer().getPluginManager().registerEvents(this.menuHandler, this);
      this.getServer().getPluginManager().registerEvents(new LocaleChangeEvent(), this);
      if (ConfigManager.badYaml == null) {
         if (ConfigManager.getModules().getBoolean("events.level-rewards.enabled")) {
            this.getServer().getPluginManager().registerEvents(new LevelEvent(), this);
         }

         this.getServer()
            .getPluginManager()
            .registerEvents(this.joinEvent = new JoinEvent(this, ConfigManager.getModules().getBoolean("events.join-message")), this);
      }
   }

   private void registerCommands() {
      try {
         Field field = Bukkit.getServer().getClass().getDeclaredField("commandMap");
         field.setAccessible(true);
         this.commandMap = (CommandMap)field.get(Bukkit.getServer());
         if (ConfigManager.badYaml != null || ConfigManager.getConfig().getBoolean("commands.shopgive.enabled", true)) {
            ShopGive shopGive = new ShopGive(this, this.getDisabledWorlds("shopgive"));
            this.commandMap.register("onyxshop", shopGive);
            this.registeredCommands.add(shopGive);
         }

         if (ConfigManager.badYaml != null || ConfigManager.getConfig().getBoolean("commands.editshop.enabled", true)) {
            CommandManager commandManager = new CommandManager(this, this.getDisabledWorlds("editshop"));
            this.commandMap.register("onyxshop", commandManager);
            this.registeredCommands.add(commandManager);
         }

         if (ConfigManager.badYaml != null || ConfigManager.getConfig().getBoolean("commands.sreload.enabled", true)) {
            Sreload sreload = new Sreload(this, this.getDisabledWorlds("sreload"));
            this.commandMap.register("onyxshop", sreload);
            this.registeredCommands.add(sreload);
         }

         if (ConfigManager.badYaml != null || ConfigManager.getConfig().getBoolean("commands.shop.enabled", true)) {
            List<String> shopIds = ConfigManager.badYaml != null ? new ArrayList<>() : ConfigManager.getConfig().getStringList("commands.shop.aliases");
            if (shopIds.isEmpty()) {
               shopIds.add("shop");
            }

            Shop shop = new Shop(this, (List<String>)shopIds, this.getDisabledWorlds("shop"));
            this.commandMap.register("onyxshop", shop);
            this.registeredCommands.add(shop);
         }

         if (ConfigManager.badYaml != null || ConfigManager.getConfig().getBoolean("commands.sellall.enabled", true)) {
            List<String> sellallCommands = ConfigManager.badYaml != null ? new ArrayList<>() : ConfigManager.getConfig().getStringList("commands.sellall.aliases");
            if (sellallCommands.isEmpty()) {
               sellallCommands.add("sellall");
            }

            if (ConfigManager.badYaml == null && Bukkit.getPluginManager().isPluginEnabled("Essentials")) {
               this.overrideSellCommand(ConfigManager.getConfig().getBoolean("commands.override-essentials-sell", true));
            }

            Sellall sellall = new Sellall(this, (List<String>)sellallCommands, this.getDisabledWorlds("sellall"));
            this.commandMap.register("onyxshop", sellall);
            this.registeredCommands.add(sellall);
         }

         if (ConfigManager.badYaml != null || ConfigManager.getConfig().getBoolean("commands.sellgui.enabled", true)) {
            List<String> sellguiCommands = ConfigManager.badYaml != null ? new ArrayList<>() : ConfigManager.getConfig().getStringList("commands.sellgui.aliases");
            if (sellguiCommands.isEmpty()) {
               sellguiCommands.add("sellgui");
            }

            SellGUI sellGUI = new SellGUI(this, (List<String>)sellguiCommands, this.getDisabledWorlds("sellgui"));
            this.commandMap.register("onyxshop", sellGUI);
            this.registeredCommands.add(sellGUI);
         }
      } catch (IllegalAccessException | NoSuchFieldException exception) {
         SendMessage.errorMessage("Error registering commands.");
         exception.printStackTrace();
      }
   }

   public void stopRotatingShops() {
      for (ShopSection section : this.sections.values()) {
         if (section.getType() == ShopType.ROTATING) {
            ((RotatingShop)section).stopCurrent();
         }
      }
   }

   private void setupPlaceholderStore() {
      if (this.getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
         this.placeholderProvider = new PlaceholderProvider(this);
      }
   }

   private List<String> getDisabledWorlds(String commandName) {
      return (List<String>)(ConfigManager.badYaml == null
         ? ConfigManager.getConfig().getStringList("commands." + commandName + ".disabled-worlds")
         : new ArrayList<>());
   }

   public void loadChat() {
      RegisteredServiceProvider registeredServiceProvider = this.getServer().getServicesManager().getRegistration(Chat.class);
      if (registeredServiceProvider != null) {
         this.chat = (Chat)registeredServiceProvider.getProvider();
      }
   }

   public void stopProviders() {
      if (this.modifierManager != null) {
         this.modifierManager.stop();
      }

      this.stopRotatingShops();
      this.scheduleManager.end();
      this.providerManager.stopProviders();
      if (this.standProvider != null) {
         this.standProvider.stop();
      }

      if (this.scheduleCache != null) {
         this.delayedCommandProvider.cacheDelayedCommands();
         this.scheduleCache.save();
      }
   }

   public String initLore(String lore) {
      ItemStack barrierStack = new ItemStack(Material.BARRIER);
      ItemMeta barrierMeta = barrierStack.getItemMeta();
      barrierMeta.setLore(Collections.singletonList(lore));
      barrierStack.setItemMeta(barrierMeta);
      return this.versionHandler.getLoreAsNBT(barrierStack);
   }

   public YamlConfiguration loadConfiguration(File file) throws ConfigLoadException {
      Validate.notNull(file, "Cannot load " + file.getName() + " config file.");
      YamlConfiguration config = new YamlConfiguration();

      try {
         config.load(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
         if (ConfigManager.badYaml != null && ConfigManager.badYaml.equals(file.getName())) {
            ConfigManager.badYaml = null;
         }

         return config;
      } catch (FileNotFoundException exception) {
      } catch (IOException exception) {
         exception.printStackTrace();
      } catch (InvalidConfigurationException exception) {
         StringWriter stringWriter = new StringWriter();
         PrintWriter printWriter = new PrintWriter(stringWriter);
         exception.printStackTrace(printWriter);
         throw new ConfigLoadException(
            "Cannot read "
               + file.getName()
               + " config because it is mis-configured, use a online Yaml parser with the error underneath here to find out the cause of the problem and to solve it.\n"
               + stringWriter.toString()
         );
      }

      ConfigManager.badYaml = file.getName();
      return null;
   }

   public YamlConfiguration loadConfiguration(File file, String fileName) {
      return this.loadConfiguration(file, fileName, false);
   }

   public YamlConfiguration loadConfiguration(File file, String fileName, boolean silent) {
      Validate.notNull(file, "Cannot load " + fileName + " config file.");
      YamlConfiguration config = new YamlConfiguration();

      try {
         config.load(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
         if (!silent && ConfigManager.badYaml != null && ConfigManager.badYaml.equals(fileName)) {
            ConfigManager.badYaml = null;
         }

         return config;
      } catch (FileNotFoundException exception) {
      } catch (IOException exception) {
         exception.printStackTrace();
      } catch (InvalidConfigurationException exception) {
         if (!silent) {
            SendMessage.errorMessage(
               "Cannot read "
                  + fileName
                  + " config because it is mis-configured, use a online Yaml parser with the error underneath here to find out the cause of the problem and to solve it."
            );
            exception.printStackTrace();
         }
      }

      if (!silent) {
         ConfigManager.badYaml = fileName;
      }

      return null;
   }

   public YamlConfiguration loadConfiguration(BufferedReader bufferedReader, String fileName) {
      return this.loadConfiguration(bufferedReader, fileName, false);
   }

   public YamlConfiguration loadConfiguration(BufferedReader bufferedReader, String fileName, boolean silent) {
      Validate.notNull(bufferedReader, "Cannot load " + fileName + " config file.");
      YamlConfiguration config = new YamlConfiguration();

      try {
         config.load(bufferedReader);
         if (!silent && ConfigManager.badYaml != null && ConfigManager.badYaml.equals(fileName)) {
            ConfigManager.badYaml = null;
         }

         return config;
      } catch (FileNotFoundException exception) {
      } catch (IOException exception) {
         exception.printStackTrace();
      } catch (InvalidConfigurationException exception) {
         if (!silent) {
            SendMessage.errorMessage(
               "Cannot read "
                  + fileName
                  + " config because it is mis-configured, use a online Yaml parser with the error underneath here to find out the cause of the problem and to solve it."
            );
            exception.printStackTrace();
         }
      }

      if (!silent) {
         ConfigManager.badYaml = fileName;
      }

      return null;
   }

   public void createConfigBackup(String fileName) {
      SendMessage.infoMessage(Lang.CREATING_BACKUP.get().replace("%fileName%", fileName));
      DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");
      LocalDateTime localDateTime = LocalDateTime.now();
      Path path = Paths.get(getInstance().getDataFolder() + "/backups/");
      if (!Files.exists(path) || !Files.isDirectory(path)) {
         try {
            Files.createDirectory(path);
         } catch (FileAlreadyExistsException exception) {
         } catch (IOException exception) {
            exception.printStackTrace();
         }
      }

      File file = new File(getInstance().getDataFolder(), fileName);

      try {
         try {
            Files.copy(
               file.toPath(), Paths.get(getInstance().getDataFolder() + "/backups/", fileName.substring(0, fileName.indexOf(".")) + " " + dateTimeFormatter.format(localDateTime) + ".yml")
            );
         } catch (FileAlreadyExistsException exception) {
         }
      } catch (Exception exception) {
         exception.printStackTrace();
      }
   }

   public void createFileBackup(String fileName) {
      SendMessage.logDebugMessage(Lang.CREATING_BACKUP.get().replace("%fileName%", fileName));
      DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");
      LocalDateTime localDateTime = LocalDateTime.now();
      Path path = Paths.get(getInstance().getDataFolder() + "/backups/");
      if (!Files.exists(path) || !Files.isDirectory(path)) {
         try {
            Files.createDirectory(path);
         } catch (FileAlreadyExistsException exception) {
         } catch (IOException exception) {
            exception.printStackTrace();
         }
      }

      File file = new File(getInstance().getDataFolder(), fileName);

      try {
         try {
            Files.copy(
               file.toPath(),
               Paths.get(getInstance().getDataFolder() + "/backups/", fileName.split("\\.")[0] + " " + dateTimeFormatter.format(localDateTime) + "." + fileName.split("\\.")[1])
            );
         } catch (FileAlreadyExistsException exception) {
         }
      } catch (Exception exception) {
         exception.printStackTrace();
      }
   }

   /**
    * Scheduling after {@code onDisable} starts throws {@code IllegalPluginAccessException} on
    * Bukkit, and the task could never run anyway. Returning a no-op handle keeps shutdown paths
    * (sell-GUI settlement, transaction logging) from aborting their bookkeeping mid-way.
    */
   private static final ScheduledTask NO_OP_TASK = () -> {
   };

   public void disablePlugin() {
      SendMessage.errorMessage(Lang.DISABLING_PLUGIN.get());
      this.sections.clear();
      this.supportedMatNames.clear();
      this.supportedEnchants.clear();
      this.supportedEntities.clear();
      this.supportedItems.clear();
      this.supportedPots.clear();
      this.ignoredNBTData.clear();
      this.discounts.clear();
      this.spawnerNames.clear();
      Lang.DISABLING_PLUGIN.clearMessages();
      Bukkit.getPluginManager().disablePlugin(instance);
      instance = null;
   }

   public ScheduledTask runTask(Runnable task) {
      return this.isEnabled() ? this.scheduler.runTask(this, task) : NO_OP_TASK;
   }

   public ScheduledTask runTaskFor(Runnable task, Player player) {
      return this.isEnabled() ? this.scheduler.runTaskFor(this, task, player) : NO_OP_TASK;
   }

   public ScheduledTask runTaskLater(Runnable task, long delayTicks) {
      return this.isEnabled() ? this.scheduler.runTaskLater(this, task, delayTicks) : NO_OP_TASK;
   }

   public ScheduledTask runTaskLaterFor(Runnable task, Player player, long delayTicks) {
      return this.isEnabled() ? this.scheduler.runTaskLaterFor(this, task, player, delayTicks) : NO_OP_TASK;
   }

   public ScheduledTask runTaskTimer(Runnable task, long delayTicks, long periodTicks) {
      return this.isEnabled() ? this.scheduler.runTaskTimer(this, task, delayTicks, periodTicks) : NO_OP_TASK;
   }

   public ScheduledTask runTaskAsyncTimer(Runnable task, long delayTicks, long periodTicks) {
      return this.isEnabled() ? this.scheduler.runTaskAsyncTimer(this, task, delayTicks, periodTicks) : NO_OP_TASK;
   }

   public ScheduledTask runTaskLaterAsync(Runnable task, long delayTicks) {
      if (!this.isEnabled()) {
         return NO_OP_TASK;
      }

      try {
         return this.scheduler.runTaskLaterAsync(this, task, delayTicks);
      } catch (org.bukkit.plugin.IllegalPluginAccessException disabledMeanwhile) {
         return NO_OP_TASK;
      }
   }

   public ScheduledTask runTaskAsync(Runnable task) {
      if (!this.isEnabled()) {
         return NO_OP_TASK;
      }

      try {
         return this.scheduler.runTaskAsync(this, task);
      } catch (org.bukkit.plugin.IllegalPluginAccessException disabledMeanwhile) {
         return NO_OP_TASK;
      }
   }

   public void runKillableTask(Runnable task) {
      if (this.isEnabled()) {
         this.scheduler.runKillableTask(task);
      }
   }

   public ScheduledTask runKillableTaskLater(Runnable task, long delayTicks) {
      return this.isEnabled() ? this.scheduler.runKillableTaskLater(task, delayTicks) : NO_OP_TASK;
   }

   public ScheduledTask runKillableTaskTimer(Runnable task, long delayTicks, long periodTicks) {
      return this.isEnabled() ? this.scheduler.runKillableTaskTimer(task, delayTicks, periodTicks) : NO_OP_TASK;
   }

   /**
    * Formats a collection of economies as a localized price list.
    *
    * @param colorPrefix a colored string whose trailing color is reused for separators
    * @param economyTypes the economies to list
    * @param useAndSeparator when {@code true} uses the localized "and" separator, otherwise "or"
    */
   public String formatPrices(String colorPrefix, Set<EcoType> economyTypes, boolean useAndSeparator) {
      String prefix = "";
      if (colorPrefix != null) {
         prefix = ChatUtil.getLastColor(colorPrefix);
      }


      StringBuilder builder = new StringBuilder();
      int size = economyTypes.size();

      for (EcoType ecoType : economyTypes) {
         if (size == 1) {
            if (economyTypes.size() == 1) {
               return this.ecoHandler.getEcon(ecoType).getFriendly();
            }

            builder.append(prefix).append(useAndSeparator ? Lang.AND_PRICE_SEPARATOR_LONG.get() : Lang.OR_PRICE_SEPARATOR_LONG.get());
         } else {
            if (size != economyTypes.size()) {
               builder.append(prefix).append(useAndSeparator ? Lang.AND_PRICE_SEPARATOR_SHORT.get() : Lang.OR_PRICE_SEPARATOR_SHORT.get());
            }

            size--;
         }

         builder.append(this.ecoHandler.getEcon(ecoType).getFriendly());
      }

      return builder.toString();
   }

   /**
    * Formats per-economy amounts as a localized price list.
    *
    * @param colorPrefix a colored string whose trailing color is reused for separators
    * @param prices the per-economy amounts to list
    * @param useAndSeparator when {@code true} uses the localized "and" separator, otherwise "or"
    */
   public String formatPrices(String colorPrefix, Map<EcoType, Double> prices, boolean useAndSeparator) {
      String prefix = "";
      if (colorPrefix != null) {
         prefix = ChatUtil.getLastColor(colorPrefix);
      }

      StringBuilder builder = new StringBuilder();
      int size = prices.size();

      for (Entry priceEntry : prices.entrySet()) {
         if (size == 1) {
            if (prices.size() == 1) {
               return this.formatPrice((EcoType)priceEntry.getKey(), (Double)priceEntry.getValue());
            }

            builder.append(prefix).append(useAndSeparator ? Lang.AND_PRICE_SEPARATOR_LONG.get() : Lang.OR_PRICE_SEPARATOR_LONG.get());
         } else {
            if (size != prices.size()) {
               builder.append(prefix).append(useAndSeparator ? Lang.AND_PRICE_SEPARATOR_SHORT.get() : Lang.OR_PRICE_SEPARATOR_SHORT.get());
            }

            size--;
         }

         builder.append(prefix).append(this.formatPrice((EcoType)priceEntry.getKey(), (Double)priceEntry.getValue()));
      }

      return builder.toString();
   }

   public String formatNullablePrice(String economyName, double amount) {
      EcoType ecoType = EconomyType.getFromString(economyName);
      if (ecoType == null) {
         return null;
      } else {
         EconomyProvider economy = this.ecoHandler.getEcon(ecoType);
         return economy == null ? null : economy.formatPrice(amount);
      }
   }

   public String formatPrice(EcoType ecoType, double price) {
      return this.ecoHandler.getEcon(ecoType).formatPrice(price);
   }

   public String formatPrice(EconomyProvider economy, double price) {
      return economy.formatPrice(price);
   }

   public String formatPrice(String economyName, double amount) {
      return this.ecoHandler.getEcon(economyName).formatPrice(amount);
   }

   public double round(EcoType ecoType, double amount) {
      return this.ecoHandler.getEcon(ecoType).round(amount);
   }

   private NumberFormat getCurrencyFormat() {
      String localeTag = ConfigManager.getConfig().getString("language.locale", "en-US");
      this.locale = Locale.forLanguageTag(localeTag);
      String currencyPattern = ConfigManager.getConfig().getString("language.currency-format", "#,##0.00");

      DecimalFormat decimalFormat;
      try {
         decimalFormat = new DecimalFormat(currencyPattern, DecimalFormatSymbols.getInstance(this.locale));
      } catch (IllegalArgumentException exception) {
         SendMessage.warnMessage("Could not load currency format of '" + currencyPattern + "', with reason: " + exception.getMessage());
         decimalFormat = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(this.locale));
      }

      decimalFormat.setRoundingMode(RoundingMode.FLOOR);
      return decimalFormat;
   }

   private boolean checkForGson() {
      return ServerInfo.getVersion() != ServerInfo.Version.v1_8_R1 && ServerInfo.getVersion() != ServerInfo.Version.v1_8_R2;
   }

   private boolean isSpigotServer() {
      try {
         Class.forName("org.spigotmc.SpigotConfig");
         return true;
      } catch (ClassNotFoundException exception) {
         return false;
      }
   }

   private void overrideSellCommand(boolean enable) {
      boolean changed = false;
      String absolutePath = new File("commands.yml").getAbsolutePath();
      YamlConfiguration config = this.loadConfiguration(new File(absolutePath), absolutePath);
      List sellAliases = config.getStringList("aliases.sell");
      if (enable) {
         if (sellAliases.isEmpty()) {
            config.set("aliases.sell", Collections.singletonList("onyxshop:sellall $1-"));
            changed = true;
         } else {
            if (!sellAliases.contains("onyxshop:sellall $1-")) {
               sellAliases.add("onyxshop:sellall $1-");
               changed = true;
            }

            if (sellAliases.remove("economyshopgui:sellall $1-")) {
               changed = true;
            }

            if (changed) {
               config.set("aliases.sell", sellAliases);
            }
         }
      } else if (sellAliases.contains("onyxshop:sellall $1-")) {
         if (sellAliases.size() == 1) {
            config.set("aliases.sell", null);
         } else {
            sellAliases.remove("onyxshop:sellall $1-");
            config.set("aliases.sell", sellAliases);
            changed = true;
         }
      }

      if (changed) {
         try {
            config.save(absolutePath);
         } catch (IOException exception) {
            SendMessage.errorMessage("Failed to save " + absolutePath);
         }
      }
   }

   public String getPost(String url) {
      HttpURLConnection httpURLConnection = null;
      try {
         httpURLConnection = (HttpURLConnection)new URL(url).openConnection();
         httpURLConnection.setConnectTimeout(5000);
         httpURLConnection.setReadTimeout(5000);
         httpURLConnection.connect();
         try (BufferedReader reader = new BufferedReader(new InputStreamReader(httpURLConnection.getInputStream()))) {
            return reader.readLine();
         }
      } catch (Exception exception) {
         return null;
      } finally {
         if (httpURLConnection != null) {
            httpURLConnection.disconnect();
         }
      }
   }

   public String getInvTitle(String title) {
      if (this.version == 18) {
         return title.length() > 32 ? title.substring(0, 32) : title;
      } else {
         return this.version == 113 ? this.getTitle(title) : title;
      }
   }

   private String getTitle(String title) {
      return this.versionHandler.getTitle(Bukkit.createInventory(null, 9, title));
   }

   private ServerScheduler getScheduler() {
      return (ServerScheduler)(ServerInfo.isFolia()
         ? (ServerScheduler)ReflectUtil.getPaperFeature("util.scheduler.schedulers.FoliaScheduler", this)
         : new BukkitScheduler(this));
   }

   private void loadMetaUtils() {
      if (ServerInfo.supportsPaper() && ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.v1_19_R1)) {
         this.metaUtils = (MetaUtils)ReflectUtil.getPaperFeature("util.meta.PaperMeta", this);
      } else if (ChatUtil.getAdventureUtils() != null && ReflectUtil.supportsMiniMessageBukkit()) {
         this.metaUtils = (MetaUtils)ReflectUtil.getPaperFeature("util.meta.AdventureMeta", this);
      } else {
         this.metaUtils = new BukkitMeta(this);
      }

      SendMessage.infoMessage(
         "Initializing "
            + (
               this.metaUtils.getClass().getSimpleName().equals("PaperMeta")
                  ? "paper"
                  : (this.metaUtils.getClass().getSimpleName().equals("AdventureMeta") ? "adventure" : "bukkit")
            )
            + " meta..."
      );
   }

   public boolean isSimilar(ItemStack itemStack, ItemStack otherItemStack) {
      return itemStack == otherItemStack ? true : this.versionHandler.isSimilar(itemStack, otherItemStack, this.ignoredNBTData);
   }

   /**
    * Compares two items for shop identity, ignoring the configured NBT data plus {@code itemIds}.
    *
    * @param itemStack the first item
    * @param otherItemStack the second item
    * @param itemIds additional NBT keys to ignore
    */
   public boolean isSimilar(ItemStack itemStack, ItemStack otherItemStack, List<String> itemIds) {
      if (itemStack == otherItemStack) {
         return true;
      } else {
         List<String> ignoredKeys = new ArrayList<>(itemIds);
         ignoredKeys.addAll(this.ignoredNBTData);
         return this.versionHandler.isSimilar(itemStack, otherItemStack, ignoredKeys);
      }
   }

   public String getMaterialName(String materialName) {
      String[] words = materialName.toLowerCase().replace("_", " ").split(" ");
      StringBuffer stringBuffer = new StringBuffer();

      for (int wordIndex = 0; wordIndex < words.length; wordIndex++) {
         stringBuffer.append(Character.toUpperCase(words[wordIndex].charAt(0))).append(words[wordIndex].substring(1)).append(" ");
      }

      return stringBuffer.toString().trim();
   }

   public List<String> getExamplePrices() {
      return new ArrayList<>(Arrays.asList("-1", "24.99", "100"));
   }

   private List<String> setSupportedMatNames() {
      ArrayList materialNames = new ArrayList();

      for (XMaterial xMaterial : XMaterial.values()) {
         if (xMaterial.isSupported()) {
            materialNames.add(xMaterial.name());
         }
      }

      return materialNames;
   }

   private List<ItemStack> setSupportedItems() {
      ArrayList supportedItemStacks = new ArrayList();

      for (XMaterial xMaterial : XMaterial.values()) {
         if (xMaterial.isSupported() && xMaterial.parseItem() != null && xMaterial.parseMaterial() != Material.AIR) {
            supportedItemStacks.add(xMaterial.parseItem());
         }
      }

      if (this.version <= 113) {
         supportedItemStacks = new ArrayList(new LinkedHashSet(supportedItemStacks));
      }

      return supportedItemStacks;
   }

   private List<ItemStack> setSupportedEntities() {
      ArrayList spawnEggs = new ArrayList();

      for (EntityType entityType : EntityType.values()) {
         if (entityType.isSpawnable() && entityType.isAlive()) {
            Optional spawnEggMaterial = XMaterial.matchXMaterial(entityType.toString().toUpperCase() + "_SPAWN_EGG");
            if (spawnEggMaterial.isPresent() && ((XMaterial)spawnEggMaterial.get()).isSupported()) {
               ItemStack spawnEgg = ((XMaterial)spawnEggMaterial.get()).parseItem();
               if (spawnEgg == null) {
                  spawnEgg = XMaterial.SHEEP_SPAWN_EGG.parseItem();
               }

               ItemMeta spawnEggMeta = spawnEgg.getItemMeta();
               spawnEggMeta.setDisplayName(entityType.toString().toUpperCase());
               spawnEgg.setItemMeta(spawnEggMeta);
               spawnEggs.add(spawnEgg);
            }
         }
      }

      return spawnEggs;
   }

   private List<Enchantment> setSupportedEnchantments() {
      ArrayList supportedEnchantments = new ArrayList();

      for (XEnchantment xEnchantment : XEnchantment.values()) {
         if (xEnchantment.isSupported()) {
            supportedEnchantments.add(xEnchantment.parseEnchantment());
         }
      }

      return supportedEnchantments;
   }

   public void closeOpenGUIS() {
      this.closeOpenGUIS(true);
   }

   /**
    * Closes open shop menus. During reloads callers pass {@code includeSellGui == false}: closing
    * a sell GUI finalizes it and sells whatever the player staged, which a reload must not do.
    * Disable paths pass {@code true} so staged items are still settled on shutdown.
    */
   public void closeOpenGUIS(boolean includeSellGui) {
      for (Player player : this.getServer().getOnlinePlayers()) {
         // One player's failing close must not skip the remaining players: their staged sell-GUI
         // items still need to be settled before the plugin shuts down.
         try {
            Object holder = InventoryUtil.getTopHolder(player);
            if (holder instanceof com.onyxshop.inventorys.editor.ItemEditor
               || holder instanceof ShopInventory
                  && (includeSellGui || !(holder instanceof com.onyxshop.objects.SellGUI))) {
               if (includeSellGui && holder instanceof com.onyxshop.objects.SellGUI) {
                  // InventoryCloseEvent only queues the sell-GUI settlement for the next tick.
                  // onDisable cancels every task right after this method, so the queued task would
                  // never run and the staged items would be lost. Settle now, while the providers
                  // and economy hooks are still alive.
                  ((com.onyxshop.objects.SellGUI)holder).sellItems(player);
               }

               player.closeInventory();
            }
         } catch (Exception exception) {
            SendMessage.logDebugMessage("Failed to close shop menu(s) for currently browsing player(s)");
            exception.printStackTrace();
         }
      }
   }
}
