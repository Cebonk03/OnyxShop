package com.onyxshop.methodes;

import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.util.JsonUtil;
import org.json.simple.JSONObject;

/**
 * Checks the marketplace/update endpoint for a newer plugin build and logs the result.
 * The initial check is scheduled as a killable async task; {@link #updateAvailable} is read by
 * commands on the server thread.
 */
public class UpdateChecker {
   private final boolean enabled;
   private final String endpoint;
   public final UpdateChecker.Version CURRENT_VERSION = new UpdateChecker.Version(OnyxShop.getInstance().getDescription().getVersion());
   public volatile UpdateChecker.Version LATEST_VERSION;
   public volatile boolean updateAvailable;

   public UpdateChecker() {
      String configuredEndpoint = ConfigManager.getIntegrations().getString("update-checker.endpoint", "");
      this.endpoint = configuredEndpoint;
      this.enabled = ConfigManager.getIntegrations().getBoolean("update-checker.enabled", false) && !configuredEndpoint.isEmpty();
      if (!this.enabled) {
         this.LATEST_VERSION = this.CURRENT_VERSION;
         this.updateAvailable = false;
         return;
      }

      OnyxShop.getInstance()
         .runKillableTask(
            () -> {
               String remoteVersion = null;
               try {
                  JSONObject jsonObject = JsonUtil.parseJson(OnyxShop.getInstance().getPost(this.endpoint));
                  remoteVersion = (String)jsonObject.get("current_version");
               } catch (Exception exception) {
                  SendMessage.logDebugMessage("Failed to check for updates: " + exception.getMessage());
               }

               if (remoteVersion != null) {
                  this.LATEST_VERSION = new UpdateChecker.Version(remoteVersion);
                  this.updateAvailable = this.isUpdateAvailable();
                  this.checkForUpdates();
               } else {
                  this.updateAvailable = false;
                  SendMessage.errorMessage(Lang.COULD_NOT_CHECK_FOR_UPDATES.get());
               }
            }
         );
   }

   private boolean isUpdateAvailable() {
      return this.CURRENT_VERSION.isSmaller(this.LATEST_VERSION) ? this.CURRENT_VERSION.isDev() || !this.LATEST_VERSION.isDev() : false;
   }

   public void checkForUpdates() {
      if (this.updateAvailable) {
         SendMessage.infoMessage(
            Lang.UPDATE_AVAILABLE.get().replace("%plugin_version%", this.CURRENT_VERSION.getVer()).replace("%latest_version%", this.LATEST_VERSION.getVer())
         );
         SendMessage.infoMessage("An update is available: v" + this.LATEST_VERSION.getVer());
      }
   }

   /**
    * Parsed semantic version (major.minor.patch.beta) with helpers to compare two versions.
    */
   public static final class Version {
      private final String ver;
      private final boolean dev;
      private int major = 0;
      private int minor = 0;
      private int patch = 0;
      private int beta = 0;

      public Version(String versionString) {
         this.ver = versionString;
         String[] versionParts;
         if (versionString.matches(".*[a-zA-Z].*")) {
            versionParts = versionString.replace("b", "").replace("a", "").replace("r", "").replace("-", "").split("\\.");
            this.dev = true;
         } else {
            versionParts = versionString.split("\\.");
            this.dev = false;
         }

         try {
            this.major = versionParts.length >= 1 ? parsePart(versionParts[0]) : 0;
            this.minor = versionParts.length >= 2 ? parsePart(versionParts[1]) : 0;
            this.patch = versionParts.length >= 3 ? parsePart(versionParts[2]) : 0;
            this.beta = versionParts.length >= 4 ? parsePart(versionParts[3]) : 0;
         } catch (NumberFormatException exception) {
            OnyxShop.getInstance().getServer().getLogger().warning("Invalid version numbering for '" + versionString + "'");
         }
      }

      // Version parts may carry suffixes such as "1-SNAPSHOT"; only the leading digits count.
      private static int parsePart(String versionPart) {
         String digits = versionPart.replaceAll("[^0-9]", "");
         return digits.isEmpty() ? 0 : Integer.parseInt(digits);
      }

      public boolean isGreater(UpdateChecker.Version version) {
         return this.major > version.major
            || this.major == version.major && this.minor > version.minor
            || this.major == version.major && this.minor == version.minor && this.patch > version.patch
            || this.major == version.major && this.minor == version.minor && this.patch == version.patch && this.beta > version.beta;
      }

      public boolean isSameOrHigher(UpdateChecker.Version version) {
         return this.major == version.major && this.minor == version.minor && this.patch == version.patch && this.beta >= version.beta
            || this.major == version.major && this.minor == version.minor && this.patch >= version.patch
            || this.major == version.major && this.minor >= version.minor
            || this.major >= version.major;
      }

      public boolean isSmaller(UpdateChecker.Version version) {
         return this.major < version.major
            || this.major == version.major && this.minor < version.minor
            || this.major == version.major && this.minor == version.minor && this.patch < version.patch
            || this.major == version.major && this.minor == version.minor && this.patch == version.patch && this.beta < version.beta;
      }

      public boolean isSame(UpdateChecker.Version version) {
         return this.major == version.major && this.minor == version.minor && this.patch == version.patch && this.beta == version.beta;
      }

      public boolean isDev() {
         return this.dev;
      }

      public String getVer() {
         return this.ver;
      }

      @Override
      public String toString() {
         return this.major + "." + this.minor + "." + this.patch;
      }
   }
}
