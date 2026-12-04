package com.onyxshop.providers;

import java.io.File;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.EnchantCost;
import com.onyxshop.util.exceptions.ConfigLoadException;
import com.onyxshop.util.exceptions.EnchantCostLoadException;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

/**
 * Loads flat enchantment costs from {@code enchant-costs.yml} and resolves the extra price a
 * stack's enchantments add relative to a baseline stack. The cost map is replaced wholesale on
 * {@link #reload()}; reads are expected on the server thread.
 */
public class EnchantCostProvider {
   private final OnyxShop plugin;
   private final Map<String, EnchantCost> costs = new HashMap<>();

   public EnchantCostProvider(OnyxShop plugin) {
      this.plugin = plugin;
   }

   public void reload() {
      this.costs.clear();
      File file = new File(this.plugin.getDataFolder(), "enchant-costs.yml");
      if (!file.exists()) {
         this.plugin.saveResource("enchant-costs.yml", false);
      }

      try {
         YamlConfiguration config = OnyxShop.getInstance().loadConfiguration(file);
         ConfigurationSection section = config.getConfigurationSection("enchants");
         if (section == null) {
            return;
         }

         for (String enchantKey : section.getKeys(false)) {
            try {
               EnchantCost enchantCost = EnchantCost.load(section.getConfigurationSection(enchantKey));
               this.costs.put(enchantKey.toLowerCase(Locale.ENGLISH), enchantCost);
            } catch (EnchantCostLoadException exception) {
               SendMessage.warnMessage("Failed to load enchantment cost from enchant-costs.yml: " + exception.getMessage());
            }
         }

         SendMessage.infoMessage(Lang.ENCHANTMENT_COSTS_LOADED.get().replace("%amount%", String.valueOf(this.costs.size())));
      } catch (ConfigLoadException exception) {
         SendMessage.errorMessage(Lang.ERROR_LOADING_ENCHANTMENT_COSTS.get());
         exception.printStackTrace();
      }
   }

   public boolean isEmpty() {
      return this.costs.isEmpty();
   }

   /**
    * Extra enchantment cost of {@code pricedStack} over {@code baselineStack}; the baseline's
    * enchantment levels are excluded so only upgrades are charged. Returns {@code 0.0} for an
    * empty or zero-quantity stack.
    */
   public double getEnchantAddition(ItemStack pricedStack, ItemStack baselineStack, double amount) {
      // Zero-quantity clones must never earn a flat enchant bonus. Do not test `amount` here:
      // it is the price, and a genuinely free base item may still be intended to sell its
      // flat enchant cost.
      if (pricedStack == null || pricedStack.getAmount() <= 0 || this.costs.isEmpty()) {
         return 0.0;
      } else {
         Map<String, Integer> enchantLevels = this.getEnchantLevels(baselineStack);
         double additionTotal = 0.0;

         for (Entry entry : this.getEnchantLevels(pricedStack).entrySet()) {
            EnchantCost enchantCost = this.costs.get(entry.getKey());
            if (enchantCost != null) {
               additionTotal += enchantCost.getCost(amount, (Integer)entry.getValue(), enchantLevels.getOrDefault(entry.getKey(), 0));
            }
         }

         return additionTotal;
      }
   }

   private Map<String, Integer> getEnchantLevels(ItemStack itemStack) {
      HashMap levels = new HashMap();

      for (String enchantKey : this.plugin.enchantsProvider.getEnchantKeys(itemStack)) {
         int separatorIndex = enchantKey.lastIndexOf(58);
         String enchantName = enchantKey;
         int level = 1;
         if (separatorIndex > 0) {
            try {
               enchantName = enchantKey.substring(0, separatorIndex);
               level = Integer.parseInt(enchantKey.substring(separatorIndex + 1));
            } catch (NumberFormatException exception) {
            }
         }

         levels.put(enchantName.toLowerCase(Locale.ENGLISH), level);
      }

      return levels;
   }
}
