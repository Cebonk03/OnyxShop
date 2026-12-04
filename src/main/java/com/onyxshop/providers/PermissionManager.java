package com.onyxshop.providers;

import java.util.Arrays;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.permissions.LuckPerms;
import com.onyxshop.providers.permissions.UltraPerms;
import com.onyxshop.providers.permissions.VaultPerms;
import com.onyxshop.util.exceptions.PermissionsHookException;

/**
 * Detects and initializes the first available permissions backend (LuckPerms, UltraPermissions,
 * Vault, in that order). Detection runs one tick after construction; consumers must tolerate a
 * {@code null} provider until then.
 */
public class PermissionManager {
   private final OnyxShop plugin;
   private final List<String> supported = Arrays.asList("LuckPerms", "UltraPermissions", "Vault");
   private PermissionsProvider provider;

   public PermissionManager(OnyxShop plugin) {
      this.plugin = plugin;
      plugin.runTaskLater(this::init, 1L);
   }

   public PermissionsProvider getProvider() {
      return this.provider;
   }

   private void init() {
      for (String providerName : this.supported) {
         if (this.isEnabled(providerName)) {
            try {
               PermissionsProvider permissionsProvider = this.getProvider(providerName);
               permissionsProvider.setup(this.plugin);
               this.provider = permissionsProvider;
               break;
            } catch (PermissionsHookException exception) {
            }
         }
      }

      if (this.provider == null) {
         SendMessage.logDebugMessage(Lang.CANNOT_HOOK_PERMISSIONS.get());
      }
   }

   private PermissionsProvider getProvider(String providerName) {
      switch (providerName) {
         case "LuckPerms":
            return new LuckPerms();
         case "UltraPermissions":
            return new UltraPerms();
         case "Vault":
            return new VaultPerms();
         default:
            return null;
      }
   }

   private boolean isEnabled(String pluginName) {
      return this.plugin.getServer().getPluginManager().isPluginEnabled(pluginName);
   }
}
