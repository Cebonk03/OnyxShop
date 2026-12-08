package com.onyxshop.methodes;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.NoSuchFileException;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Map;
import java.util.Map.Entry;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.ClickEvent.Action;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.entity.Player;
import org.bukkit.plugin.InvalidDescriptionException;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.Plugin;

/**
 * Marketplace update flow: checks for a newer layout version, drives Discord-token verification,
 * downloads the new jar and reloads the plugin. Reload/unload touches Bukkit internals through
 * reflection and must run on the server thread.
 */
public class UpdateHandler {
   public static String s = "";
   public static String i = "";
   public static final long token = new SecureRandom().nextLong();

   private static String getEndpoint() {
      String configuredEndpoint = ConfigManager.getIntegrations().getString("marketplace.endpoint", "");
      return configuredEndpoint.isEmpty() ? s : configuredEndpoint;
   }

   public static String getData() {
      return "i/?user_id="
         + ConfigManager.getIntegrations().getString("marketplace.user-id", "0")
         + "&nonce="
         + ConfigManager.getIntegrations().getString("marketplace.nonce", "0")
         + "&key="
         + token
         + "&uuid=";
   }

   public UpdateHandler() {
   }

/**
    * Checks the marketplace for a newer layout version and, when available, starts the
    * verification/download flow with the player who triggered the command.
    */
   public static void checkForUpdate(Player player) {
      if (getEndpoint().isEmpty()) {
         SendMessage.errorMessage(player, Lang.CLOUD_DISABLED.get());
         return;
      }

      OnyxShop.getInstance()
         .runKillableTask(
            () -> {
               SendMessage.chatToPlayer(player, ChatColor.translateAlternateColorCodes('&', "&aChecking for updates..."));

               try {
                  String post = OnyxShop.getInstance()
                     .getPost(getEndpoint() + ":2096/val/update/" + getData() + i + "&version=" + OnyxShop.getInstance().getDescription().getVersion());
                  if (post != null) {
                     Map updateResponse = (Map)new Gson().fromJson(post, Map.class);
                     if (isNewerVersion(OnyxShop.getInstance().getDescription().getVersion(), (String)updateResponse.get("version"))) {
                        SendMessage.chatToPlayer(
                           player,
                           Lang.UPDATE_DETAILS
                              .get()
                              .replace("%version%", (String)updateResponse.get("version"))
                              .replace("%title%", (String)updateResponse.get("title"))
                              .replace(
                                 "%timestamp%",
                                 new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(Double.valueOf(String.valueOf(updateResponse.get("time"))).longValue() * 1000L)
                              )
                              .replace("%changelog%", (String)updateResponse.get("description"))
                        );
                        TextComponent textComponent = new TextComponent(TextComponent.fromLegacyText(Lang.DISCORD_VALIDATION_REQUIRED.get().getLegacy()));
                        textComponent.setClickEvent(new ClickEvent(Action.OPEN_URL, getEndpoint() + ":2096/val/authorize/?token=" + (String)updateResponse.get("token")));
                        SendMessage.chatToPlayer(player, textComponent);
                        checkVerification(player, (String)updateResponse.get("token"), (String)updateResponse.get("version"), 6000L);
                     } else {
                        SendMessage.chatToPlayer(player, Lang.NO_NEW_VERSION_FOUND.get());
                     }
                  } else {
                     SendMessage.chatToPlayer(player, Lang.COULD_NOT_CHECK_FOR_UPDATES.get());
                  }
               } catch (JsonSyntaxException exception) {
                  SendMessage.chatToPlayer(player, Lang.UNABLE_TO_CHECK_FOR_UPDATES.get());
                  exception.printStackTrace();
               }
            }
         );
   }

   private static boolean isNewerVersion(String current, String latest) {
      if (latest == null) {
         return false;
      }

      UpdateChecker.Version currentVersion = new UpdateChecker.Version(current);
      UpdateChecker.Version latestVersion = new UpdateChecker.Version(latest);
      return currentVersion.isSmaller(latestVersion) && (currentVersion.isDev() || !latestVersion.isDev());
   }

   private static void checkVerification(Player player, String layoutId, String version, long remainingAttempts) {
      long nextAttempts;
      long currentAttempts = nextAttempts = remainingAttempts - 100L;
      OnyxShop.getInstance().runKillableTaskLater(() -> {
         try {
            if (((HttpURLConnection)new URL(getEndpoint() + ":2096/val/check/" + getData() + i + "&token=" + layoutId).openConnection()).getResponseCode() == 202) {
               SendMessage.chatToPlayer(player, Lang.VALIDATION_SUCCESSFUL.get());
               downloadLatest(player, layoutId, version);
            } else if (currentAttempts != 0L) {
               checkVerification(player, layoutId, version, currentAttempts);
            } else {
               SendMessage.chatToPlayer(player, Lang.VALIDATION_EXPIRED.get());
            }
         } catch (IOException exception) {
            exception.printStackTrace();
         }
      }, 100L);
   }

   private static void downloadLatest(Player player, String layoutId, String version) {
      String updateJarPath = OnyxShop.getInstance().getDataFolder().getParent()
         + File.separator
         + Bukkit.getServer().getUpdateFolder()
         + File.separator
         + "OnyxShop-"
         + version
         + ".jar";
      File file = new File(updateJarPath).getParentFile();
      if (!file.exists()) {
         file.mkdirs();
      }

      if (downloadFile(layoutId, new File(updateJarPath))) {
         SendMessage.chatToPlayer(player, Lang.UPDATE_DOWNLOAD_SUCCESS_RESTART.get());
      } else {
         SendMessage.chatToPlayer(player, Lang.UPDATE_DOWNLOAD_FAILED.get());
      }
   }

   private static boolean reloadPlugin(String jarPath) {
      try {
         UpdateHandler.Reloader.unload(OnyxShop.getInstance());
         File file = new File(jarPath);
         if (!file.exists()) {
            throw new NoSuchFileException("Failed to load downloaded file '" + jarPath + "'");
         } else {
            UpdateHandler.Reloader.load(file);
            return true;
         }
      } catch (Exception exception) {
         exception.printStackTrace();
         return false;
      }
   }

   private static boolean downloadFile(String version, File targetFile) {
      String endpoint = ConfigManager.getIntegrations().getString("update-checker.endpoint", "");
      String downloadToken = ConfigManager.getIntegrations().getString("update-checker.download-token", "");
      if (endpoint.isEmpty() || downloadToken.isEmpty()) {
         SendMessage.errorMessage(Lang.UPDATE_DISABLED.get());
         return false;
      }

      try {
         URL url = new URL(endpoint + "?token=" + downloadToken + "&version=" + version);
         BufferedInputStream bufferedInputStream = new BufferedInputStream(url.openStream());
         FileOutputStream fileOutputStream = new FileOutputStream(targetFile);
         byte[] buffer = new byte[1024];

         int readBytes;
         while ((readBytes = bufferedInputStream.read(buffer, 0, 1024)) != -1) {
            fileOutputStream.write(buffer, 0, readBytes);
         }

         fileOutputStream.close();
         bufferedInputStream.close();
         return targetFile.exists();
      } catch (Exception exception) {
         SendMessage.warnMessage("Failed to download update");
         exception.printStackTrace();
         return false;
      }
   }

   /**
    * Reflection-based plugin unload/load used when hot-swapping the updated jar.
    */
   private static class Reloader {
      private Reloader() {
      }

      public static void unload(Plugin plugin) throws NoSuchFieldException , IllegalAccessException, IOException{
         Bukkit.getPluginManager().disablePlugin(plugin);

         try {
            Field field = Bukkit.getPluginManager().getClass().getDeclaredField("listeners");
            field.setAccessible(true);
            Map<Object, java.util.List<org.bukkit.plugin.RegisteredListener>> listenersByPlugin = (Map<Object, java.util.List<org.bukkit.plugin.RegisteredListener>>)field.get(
               Bukkit.getPluginManager()
            );
            listenersByPlugin.values().forEach(entry -> entry.removeIf(listener -> listener.getPlugin() == plugin));
         } catch (Exception exception) {
         }

         Field field = Bukkit.getPluginManager().getClass().getDeclaredField("commandMap");
         field.setAccessible(true);
         SimpleCommandMap simpleCommandMap = (SimpleCommandMap)field.get(Bukkit.getPluginManager());
         Field knownCommandsField = SimpleCommandMap.class.getDeclaredField("knownCommands");
         knownCommandsField.setAccessible(true);
         Map<String, org.bukkit.command.Command> knownCommands = (Map<String, org.bukkit.command.Command>)knownCommandsField.get(simpleCommandMap);

         for (Entry<String, org.bukkit.command.Command> entry : knownCommands.entrySet()) {
            if (entry.getValue() instanceof PluginCommand) {
               PluginCommand pluginCommand = (PluginCommand)entry.getValue();
               if (pluginCommand.getPlugin() == plugin) {
                  pluginCommand.unregister(simpleCommandMap);
               }
            }
         }

         ClassLoader classLoader = plugin.getClass().getClassLoader();
         if (classLoader instanceof URLClassLoader) {
            Field pluginField = classLoader.getClass().getDeclaredField("plugin");
            pluginField.setAccessible(true);
            pluginField.set(classLoader, null);
            Field pluginInitField = classLoader.getClass().getDeclaredField("pluginInit");
            pluginInitField.setAccessible(true);
            pluginInitField.set(classLoader, null);
            ((URLClassLoader)classLoader).close();
         }

         System.gc();
      }

      public static void load(File file) throws InvalidPluginException, InvalidDescriptionException {
         Plugin plugin = Bukkit.getPluginManager().loadPlugin(file);
         plugin.onLoad();
         Bukkit.getPluginManager().enablePlugin(plugin);
      }
   }
}
