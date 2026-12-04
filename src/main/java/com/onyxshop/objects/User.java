package com.onyxshop.objects;

import java.util.Locale;
import java.util.UUID;
import com.onyxshop.OnyxShop;
import com.onyxshop.events.MenuHandler;
import com.onyxshop.providers.UserManager;
import org.bukkit.entity.Player;

/**
* Per-player session state: UUID, locale, Bedrock/PR flags, and the flag guarding against
* re-opening the GUI from a close event. Mutable fields are only touched from the server
* thread, which is where inventory events are handled.
*/
public class User {
   private final UUID uuid;
   private final boolean bedrock;
   private final boolean pr;
   private Locale locale;
   private boolean openNewGUI;

   public User(Player player) {
      this.uuid = player.getUniqueId();
      this.pr = UserManager.isPrPlayer(player);
      this.bedrock = UserManager.isFloodgatePlayer(player);
      this.locale = UserManager.getLocale(player, this.bedrock);
   }

   public UUID getUuid() {
      return this.uuid;
   }

   public void setLocale(Locale locale) {
      this.locale = locale;
   }

   public Locale getLocale() {
      return this.locale;
   }

   public boolean isBedrock() {
      return this.bedrock;
   }

   public boolean isPr() {
      return this.pr;
   }

   public void setOpenNewGUI(boolean open) {
      this.openNewGUI = open;
      if (MenuHandler.backOnClose && open) {
         OnyxShop.getInstance().runTaskLater(() -> this.setOpenNewGUI(false), 1L);
      }
   }

   public boolean isOpenNewGUI() {
      return this.openNewGUI;
   }
}
