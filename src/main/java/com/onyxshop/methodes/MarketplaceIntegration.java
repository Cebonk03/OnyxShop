package com.onyxshop.methodes;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import org.json.simple.parser.ParseException;
import java.io.FileNotFoundException;
import java.io.UnsupportedEncodingException;
import java.net.MalformedURLException;
import java.net.ProtocolException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.config.Config;
import com.onyxshop.objects.inventorys.AuthRequest;
import com.onyxshop.objects.inventorys.CustomizeLayout;
import com.onyxshop.objects.inventorys.FileUploader;
import com.onyxshop.objects.inventorys.UpdateMessage;
import com.onyxshop.objects.layouts.SimpleCard;
import com.onyxshop.objects.layouts.SimpleLayout;
import com.onyxshop.util.ConfirmRequest;
import com.onyxshop.util.SimplePair;
import com.onyxshop.util.TimeUtils;
import com.onyxshop.util.exceptions.ConfigLoadException;
import com.onyxshop.util.exceptions.ConfigSaveException;
import com.onyxshop.util.exceptions.LayoutNotFoundException;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.ClickEvent.Action;
import org.bukkit.ChatColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * Client for the OnyxShop marketplace: layout upload/update/download, Discord-token validation
 * and telemetry stripping when sharing {@code config.yml}. Network work is dispatched through
 * killable async tasks; layout files under the plugin data folder are written from those tasks.
 */
public class MarketplaceIntegration {
   private final OnyxShop plugin = OnyxShop.getInstance();
   private static long token = new SecureRandom().nextLong();
   private final File dir = new File(this.plugin.getDataFolder() + "/layouts");
   public static String i;

   public static String getServer() {
      return ConfigManager.getConfig().getString("cloud-features.endpoint", "");
   }
   public static HashSet<String> bannedOptions = new HashSet<>(
      Arrays.asList(
         "update-checker",
         "cloud-features",
         "metrics",
         "storage-type",
         "mysql",
         "postgresql",
         "debug",
         "use-nms",
         "transaction-log",
         "advanced-transaction-log",
         "placeholders",
         "enable-disabled-worlds",
         "disabled-worlds-per-command",
         "economy-provider",
         "spawner-provider",
         "enable-discordsrv-hook",
         "discordsrv-transactions",
         "log-player-transactions",
         "drop-remaining-items-on-ground",
         "sell-shulker-boxes",
         "banned-gamemodes",
         "override-sell-command",
         "commands",
         "enable-spawnerbreak",
         "enable-spawnerplace",
         "allow-spawner-type-change",
         "player-placed-spawners-drop-exp",
         "only-mine-plugin-spawners",
         "spawner-break-tools"
      )
   );
   public static HashSet<String> listOptions = new HashSet<>(Arrays.asList("shop-commands", "sellall-commands", "sellgui-commands"));

   public MarketplaceIntegration() {
      if (!this.dir.exists()) {
         this.dir.mkdirs();
      }
   }

/**
    * Starts an interactive upload: renders the layout customization GUI, authenticates with the
    * marketplace and then uploads the zipped layout.
    */
   public void startUpload(Player player) {
      if (!ConfigManager.getConfig().getBoolean("cloud-features.enabled", false)) {
         SendMessage.errorMessage(player, Lang.CLOUD_DISABLED.get(player));
         return;
      }

      new CustomizeLayout(player, customizeLayout -> {
         customizeLayout.setToken(token);
         new FileUploader(player, uploadFileNames -> {
            if (uploadFileNames == null) {
               player.sendMessage(ChatColor.RED + "Cancelled upload process");
            } else {
               new AuthRequest(player, authMethod -> {
                  customizeLayout.setAuthMethod(authMethod);
                  this.requestCard(player, customizeLayout, cardId -> this.plugin.runTaskLaterFor(() -> {
                     Runnable task = () -> {
                        if (customizeLayout.getAuthMethod() == AuthRequest.AuthMethod.DISCORD) {
                           SendMessage.chatToPlayer(player, ChatColor.GREEN + "Validation success, started upload process");
                        } else {
                           SendMessage.chatToPlayer(player, ChatColor.GREEN + "Started upload process");
                        }

                        this.startUpload(player, uploadFileNames, cardId, null, null, MarketplaceIntegration.UploadReason.CREATE);
                     };
                     switch (authMethod) {
                        case TEMP:
                           task.run();
                           break;
                        case DISCORD:
                           player.closeInventory();
                           player.sendTitle("§c§lValidation required", "§6§lClick the link in chat to authorize", 1, 80, 1);
                           TextComponent textComponent = new TextComponent(TextComponent.fromLegacyText(Lang.DISCORD_VALIDATION_REQUIRED.get().getLegacy()));
                           textComponent.setClickEvent(new ClickEvent(Action.OPEN_URL, this.getAuthorizeURL(cardId)));
                           SendMessage.chatToPlayer(player, textComponent);
                           this.checkVerification(player, cardId, 6000L, task);
                           break;
                        default:
                           SendMessage.chatToPlayer(player, ChatColor.RED + "Cancelled upload process");
                     }
                  }, player, 1L));
               });
            }
         });
      });
   }

   private void requestCard(Player player, SimpleCard simpleCard, Consumer<String> task) {
      this.plugin.runKillableTask(() -> {
         String responseBody;
         try {
            responseBody = this.sendRequest(getServer() + "/createLayout?token=" + token, simpleCard.toString());
         } catch (Exception exception) {
            SendMessage.chatToPlayer(player, ChatColor.RED + "Unable to reach API server at this point, see console for more details.");
            exception.printStackTrace();
            return;
         }

         try {
            UUID.fromString(responseBody);
         } catch (IllegalArgumentException exception) {
            SendMessage.chatToPlayer(player, ChatColor.RED + "Failed to authorize with server, see console for details.");
            exception.printStackTrace();
            return;
         }

         task.accept(responseBody);
      });
   }

   private void startUpload(Player player, ArrayList<String> playerNames, String layoutId, String authToken, String statusMessage, MarketplaceIntegration.UploadReason uploadReason) {
      SendMessage.chatToPlayer(player, ChatColor.GREEN + "Started upload process, zipping files...");
      this.plugin
         .runKillableTask(
            () -> {
               Path path;
               try {
                  path = this.createZipFile();
                  FileOutputStream fileOutputStream = new FileOutputStream(path.toString());
                  ZipOutputStream zipOutputStream = new ZipOutputStream(fileOutputStream);
                  this.zipLayout(playerNames, zipOutputStream, true);
                  zipOutputStream.close();
                  fileOutputStream.close();
               } catch (IOException exception) {
                  SendMessage.chatToPlayer(player, ChatColor.RED + "Failed to create a copy of the current shop layout, see console for details.");
                  exception.printStackTrace();
                  return;
               }

               SendMessage.chatToPlayer(player, ChatColor.GREEN + "Successfully compressed layout, uploading to server...");
               SendMessage.chatToPlayer(
                  player, ChatColor.GREEN + "This may take some time, you can continue other things while this process runs in the background..."
               );

               try {
                  int responseStatus = uploadReason == MarketplaceIntegration.UploadReason.CREATE ? this.upload(path, layoutId) : this.update(path, layoutId, authToken, statusMessage);
                  switch (responseStatus) {
                     case 202:
                        this.checkStatus(
                           player,
                           layoutId,
                           6000L,
                           uploadResponse -> {
                              if (uploadResponse.success) {
                                 SendMessage.chatToPlayer(
                                    player,
                                    ChatColor.GREEN
                                       + "Your shop layout was uploaded successfully, layout id: "
                                       + ChatColor.WHITE
                                       + layoutId
                                 );
                              } else if (uploadResponse.reason.equals("deniedBadQuality")) {
                                 SendMessage.chatToPlayer(
                                    player,
                                    ChatColor.RED
                                       + "Your shop layout with id "
                                       + layoutId
                                       + " was denied for low quality.\n"
                                       + ChatColor.RED
                                       + "The layout was denied for low quality."
                                 );
                                 SendMessage.warnMessage("Shop layout " + layoutId + " was denied for low quality");
                              } else {
                                 SendMessage.chatToPlayer(
                                    player,
                                    ChatColor.RED
                                       + "A error occurred while processing your shop layout, please try again soon or if this keeps happening, contact the developers."
                                 );
                                 SendMessage.warnMessage("A error occurred while uploading shop layout " + layoutId + " with reason: " + uploadResponse.reason);
                              }

                              token = new SecureRandom().nextLong();
                           }
                        );
                        break;
                     case 406:
                     case 415:
                        SendMessage.chatToPlayer(
                           player, ChatColor.RED + "The shop layout was denied by the server, please make sure the files contain no extra content as needed."
                        );
                        SendMessage.errorMessage("Server responded with status code '" + responseStatus + "'");
                        token = new SecureRandom().nextLong();
                        break;
                     default:
                        SendMessage.chatToPlayer(player, ChatColor.RED + "The server failed to process your request at this time, see console for details.");
                        SendMessage.errorMessage("Server responded with status code '" + responseStatus + "'");
                        token = new SecureRandom().nextLong();
                  }
               } catch (IOException exception) {
                  SendMessage.chatToPlayer(player, ChatColor.RED + "Error occurred while uploading layout, see console for details.");
                  token = new SecureRandom().nextLong();
                  exception.printStackTrace();
               }
            }
         );
   }

/**
    * Starts an interactive update of an existing layout owned by the player.
    */
   public void startUpdate(Player player, String layoutId) {
      if (!ConfigManager.getConfig().getBoolean("cloud-features.enabled", false)) {
         SendMessage.errorMessage(player, Lang.CLOUD_DISABLED.get(player));
         return;
      }

      this.plugin
         .runKillableTask(
            () -> {
               SimplePair simplePair;
               try {
                  simplePair = this.getLayout(layoutId, "/createUpdate");
               } catch (LayoutNotFoundException exception) {
                  SendMessage.chatToPlayer(
                     player,
                     ChatColor.RED
                        + "Failed to find a layout with ID "
                        + layoutId
                        + ", make sure the ID is spelled correct and the layout still exists. Keep in mind that temporary layouts are removed after 14 days."
                  );
                  return;
               } catch (NullPointerException exception) {
                  SendMessage.chatToPlayer(
                     player, ChatColor.RED + "Failed to fetch layout from server at this time, please try again soon or see console for more details."
                  );
                  SendMessage.warnMessage(exception.getMessage());
                  exception.printStackTrace();
                  return;
               } catch (Exception exception) {
                  SendMessage.chatToPlayer(player, ChatColor.RED + "Failed to fetch layout from server, see console for more details.");
                  exception.printStackTrace();
                  return;
               }

               if (!((SimpleLayout)simplePair.key).authMethod.equals("DISCORD")) {
                  SendMessage.chatToPlayer(
                     player, ChatColor.RED + "Given layout is not uploaded using discord validation, it is not possible to update this layout!"
                  );
               } else {
                  player.sendTitle("§c§lValidation required", "§6§lClick the link in chat to authorize", 1, 80, 1);
                  TextComponent textComponent = new TextComponent(TextComponent.fromLegacyText(Lang.DISCORD_VALIDATION_REQUIRED.get().getLegacy()));
                  textComponent.setClickEvent(new ClickEvent(Action.OPEN_URL, this.getAuthorizeURL(layoutId)));
                  SendMessage.chatToPlayer(player, textComponent);
                  this.checkVerification(
                     player,
                     layoutId,
                     6000L,
                     () -> {
                        SendMessage.chatToPlayer(player, ChatColor.GREEN + "Verification success!");
                        new UpdateMessage(
                           player,
                           updateArchive -> new FileUploader(
                              player,
                              uploadFileNames -> {
                                 player.closeInventory();
                                 if (uploadFileNames == null) {
                                    player.sendMessage(ChatColor.RED + "Cancelled update process");
                                 } else {
                                    SendMessage.chatToPlayer(
                                       player,
                                       ChatColor.translateAlternateColorCodes(
                                          '&',
                                          "&aYou are about to update layout &c%layoutID% &awith data: \n&6Title: &e%title% \n&6Description: &e%description% \n&6Tags: \n&8- &e%tags% \n&6Compatible MC version(s): &e%mcVer% \n&6Created for plugin version: &e%plVer% \n&6Created at: &e%creationDate% \n&6Downloads: &e%downloads% \n&6Shop files: \n&8- &e%files%"
                                             .replace("%layoutID%", layoutId)
                                             .replace("%title%", ((SimpleLayout)simplePair.key).title)
                                             .replace("%description%", ((SimpleLayout)simplePair.key).description)
                                             .replace("%tags%", String.join("\n&8- &e", ((SimpleLayout)simplePair.key).tags))
                                             .replace("%files%", String.join("\n&8- &e", ((SimpleLayout)simplePair.key).files))
                                             .replace("%creationDate%", TimeUtils.getDate(((SimpleLayout)simplePair.key).creation))
                                             .replace("%downloads%", ((SimpleLayout)simplePair.key).downloads + "")
                                             .replace("%mcVer%", ((SimpleLayout)simplePair.key).mcVer + "")
                                             .replace("%plVer%", ((SimpleLayout)simplePair.key).plVer + "")
                                       )
                                    );
                                    new ConfirmRequest(
                                       this.plugin,
                                       ChatColor.RED
                                          + "Are you sure you want to continue? This will override the layout and update it with the current installed shop layout.\n"
                                          + ChatColor.GREEN
                                          + "Enter 'yes' or 'no' in chat to continue.",
                                       player,
                                       confirmed -> this.plugin.runKillableTask(() -> {
                                          if (confirmed) {
                                             this.startUpload(player, uploadFileNames, layoutId, (String)simplePair.value, updateArchive, MarketplaceIntegration.UploadReason.UPDATE);
                                          } else {
                                             SendMessage.chatToPlayer(player, ChatColor.RED + "Cancelled update process");
                                          }
                                       })
                                    );
                                 }
                              }
                           )
                        );
                     }
                  );
               }
            }
         );
   }

/**
    * Downloads and installs a layout.
    *
    * @param installConfig true to overwrite {@code config.yml}; false to merge it type-by-type
    */
   public void downloadLayout(Player player, String layoutId, boolean installConfig) {
      if (!ConfigManager.getConfig().getBoolean("cloud-features.enabled", false)) {
         SendMessage.errorMessage(player, Lang.CLOUD_DISABLED.get(player));
         return;
      }

      SendMessage.chatToPlayer(player, ChatColor.GREEN + "Started install process, retrieving layout from server...");
      this.plugin
         .runKillableTask(
            () -> {
               SimplePair simplePair;
               try {
                  simplePair = this.getLayout(layoutId, "/getLayout");
               } catch (LayoutNotFoundException exception) {
                  SendMessage.chatToPlayer(
                     player,
                     ChatColor.RED
                        + "Failed to find a layout with ID "
                        + layoutId
                        + ", make sure the ID is spelled correct and the layout still exists. Keep in mind that temporary layouts are removed after 14 days."
                  );
                  return;
               } catch (NullPointerException exception) {
                  SendMessage.chatToPlayer(
                     player, ChatColor.RED + "Failed to fetch layout from server at this time, please try again soon or see console for more details."
                  );
                  SendMessage.warnMessage(exception.getMessage());
                  exception.printStackTrace();
                  return;
               } catch (Exception exception) {
                  SendMessage.chatToPlayer(player, ChatColor.RED + "Failed to fetch layout from server, see console for more details.");
                  exception.printStackTrace();
                  return;
               }

               SendMessage.chatToPlayer(
                  player,
                  ChatColor.translateAlternateColorCodes(
                     '&',
                     "&aYou are about to install layout &c%layoutID% &awith data: \n&6Title: &e%title% \n&6Description: &e%description% \n&6Tags: \n&8- &e%tags% \n&6Compatible MC version(s): &e%mcVer% \n&6Created for plugin version: &e%plVer% \n&6Created at: &e%creationDate% \n&6Downloads: &e%downloads% \n&6Shop files: \n&8- &e%files%"
                        .replace("%layoutID%", layoutId)
                        .replace("%title%", ((SimpleLayout)simplePair.key).title)
                        .replace("%description%", ((SimpleLayout)simplePair.key).description)
                        .replace("%tags%", String.join("\n&8- &e", ((SimpleLayout)simplePair.key).tags))
                        .replace("%files%", String.join("\n&8- &e", ((SimpleLayout)simplePair.key).files))
                        .replace("%creationDate%", TimeUtils.getDate(((SimpleLayout)simplePair.key).creation))
                        .replace("%downloads%", ((SimpleLayout)simplePair.key).downloads + "")
                        .replace("%mcVer%", ((SimpleLayout)simplePair.key).mcVer + "")
                        .replace("%plVer%", ((SimpleLayout)simplePair.key).plVer + "")
                  )
               );
               new ConfirmRequest(
                  this.plugin,
                  ChatColor.RED
                     + "Are you sure you want to continue? This will override the current shop layout.\n"
                     + ChatColor.GREEN
                     + "Enter 'yes' or 'no' in chat.",
                  player,
                  confirmed -> this.plugin.runKillableTask(() -> {
                     if (confirmed) {
                        File file = this.createLayout(layoutId);
                        Runnable task = () -> {
                           if (!file.exists()) {
                              SendMessage.chatToPlayer(player, ChatColor.RED + "Failed to download layout from server, see console for more details.");
                           } else {
                              this.installLayout(player, (SimpleLayout)simplePair.key, file, installConfig);
                           }
                        };
                        if (((SimpleLayout)simplePair.key).requiresAuthorization) {
                           player.sendTitle("§c§lValidation required", "§6§lClick the link in chat to authorize", 1, 80, 1);
                           TextComponent textComponent = new TextComponent(TextComponent.fromLegacyText(Lang.DISCORD_VALIDATION_REQUIRED.get().getLegacy()));
                           textComponent.setClickEvent(new ClickEvent(Action.OPEN_URL, this.getAuthorizeURL((String)simplePair.value)));
                           SendMessage.chatToPlayer(player, textComponent);
                           this.checkVerification(player, layoutId, 6000L, () -> {
                              SendMessage.chatToPlayer(player, ChatColor.GREEN + "Verification success, downloading layout...");
                              this.downloadFile(layoutId, (String)simplePair.value, file, task);
                           });
                        } else {
                           SendMessage.chatToPlayer(player, ChatColor.GREEN + "Downloading layout...");
                           this.downloadFile(layoutId, (String)simplePair.value, file, task);
                        }
                     } else {
                        SendMessage.chatToPlayer(player, ChatColor.RED + "Cancelled install process");
                     }
                  })
               );
            }
         );
   }

   private void installLayout(Player player, SimpleLayout simpleLayout, File file, boolean installConfig) {
      SendMessage.chatToPlayer(player, ChatColor.GREEN + "Successfully downloaded layout, extracting files...");
      if (!this.backupCurrentLayout(player, simpleLayout.files.contains("config.yml") && installConfig)) {
         SendMessage.chatToPlayer(player, ChatColor.RED + "Layout installation aborted because the backup could not be created.");
         return;
      }

      boolean success = true;

      try {
         boolean configEntrySeen = false;
         ZipInputStream zipInputStream = new ZipInputStream(new FileInputStream(file));

         for (ZipEntry zipEntry = zipInputStream.getNextEntry(); zipEntry != null; zipEntry = zipInputStream.getNextEntry()) {
            String name = zipEntry.getName();
            if (name.equals("config.yml")) {
               if (!installConfig) {
                  name = "temp-" + name;
               }

               configEntrySeen = true;
            }

            File extractedFile = new File(this.plugin.getDataFolder(), name.replace("/", File.separator)).getCanonicalFile();
            if (!extractedFile.toPath().startsWith(this.plugin.getDataFolder().getCanonicalFile().toPath())) {
               SendMessage.errorMessage("Skipping unsafe layout entry outside the plugin data folder: " + name);
               continue;
            }

            if (extractedFile.getParentFile() != null && !extractedFile.getParentFile().exists()) {
               extractedFile.getParentFile().mkdirs();
            }

            FileOutputStream fileOutputStream = new FileOutputStream(extractedFile);
            byte[] buffer = new byte[1024];

            int readBytes;
            while ((readBytes = zipInputStream.read(buffer)) > 0) {
               fileOutputStream.write(buffer, 0, readBytes);
            }

            fileOutputStream.close();
         }

         zipInputStream.closeEntry();
         zipInputStream.close();
         if (simpleLayout.files.contains("config.yml") && !installConfig) {
            try {
               File tempConfigFile = new File(this.plugin.getDataFolder(), "temp-config.yml");
               Config config = new Config(tempConfigFile);

               for (String layoutEntry : config.getKeys(false)) {
                  if (!bannedOptions.contains(layoutEntry)) {
                     if (listOptions.contains(layoutEntry) && ConfigManager.getConfig().contains(layoutEntry)) {
                        this.addValues(ConfigManager.getConfig(), config, layoutEntry);
                     } else {
                        ConfigManager.getConfig().set(layoutEntry, config.get(layoutEntry));
                     }
                  }
               }

               ConfigManager.saveConfig();
               Files.delete(tempConfigFile.toPath());
            } catch (ConfigLoadException exception) {
               SendMessage.chatToPlayer(
                  player, ChatColor.RED + "Invalid config.yml format for downloaded layout, try to download the layout again or report this layout as broken."
               );
               SendMessage.warnMessage("A error occurred while reading the config.yml of downloaded shop layout at " + file.getAbsolutePath());
               exception.printStackTrace();
               success = false;
            } catch (IOException exception) {
               SendMessage.chatToPlayer(player, ChatColor.RED + "Failed to remove temp config from plugin folder, it may be removed manually.");
               SendMessage.warnMessage("A error occurred while trying to remove temp config at " + file.getAbsolutePath());
               exception.printStackTrace();
               success = false;
            }
         }

         UpdateChecker.Version version = new UpdateChecker.Version(simpleLayout.requiresAuthorization ? "5.20.2" : "6.10.3");
         if (!installConfig
            && new UpdateChecker.Version(this.plugin.getDescription().getVersion()).isGreater(new UpdateChecker.Version("5.20.2"))
            && new UpdateChecker.Version(simpleLayout.plVer).isSmaller(version)) {
            SendMessage.logDebugMessage("Updating section files from downloaded layout...");
            if (!simpleLayout.files.contains("config.yml")) {
               for (String layoutEntry : simpleLayout.files) {
                  if (!layoutEntry.equals("config.yml")) {
                     try {
                        File sectionFile = new File(this.plugin.getDataFolder(), "sections" + File.separator + layoutEntry);
                        Config config = new Config(sectionFile);
                        String slotSpec = config.getString("slot");
                        if (slotSpec != null) {
                           ArrayList<Integer> slots = this.plugin.calculateAmount.getSlots(slotSpec);
                           if (slots.size() == 1) {
                              config.set("slot", (Integer)slots.get(0) + 2);
                           } else {
                              config.set("slot", slots.stream().map(slotIndex -> String.valueOf(slotIndex + 2)).collect(Collectors.joining(",")));
                           }
                        }

                        config.save();
                     } catch (ConfigSaveException | ConfigLoadException exception) {
                        SendMessage.chatToPlayer(
                           player, ChatColor.RED + "Failed to update section config '" + layoutEntry + "', download this layout again or report this layout as broken."
                        );
                        SendMessage.warnMessage(
                           "A error occurred while reading the " + layoutEntry + " config of downloaded shop layout at " + file.getAbsolutePath()
                        );
                        exception.printStackTrace();
                        success = false;
                     }
                  }
               }
            } else if (!this.plugin.getConfigManager().reload()) {
               SendMessage.chatToPlayer(player, ChatColor.RED + "Failed to reload configs, download this layout again or report this layout as broken.");
               SendMessage.warnMessage("A error occurred while reloading the configuration files of downloaded shop layout at " + file.getAbsolutePath());
               success = false;
            }
         }

         if (success) {
            if (configEntrySeen) {
               SendMessage.chatToPlayer(player, ChatColor.GREEN + "Successfully installed shop layout, a server restart is recommended to load all changes.");
            } else {
               SendMessage.chatToPlayer(player, ChatColor.GREEN + "Successfully installed shop layout, use command /sreload to reload all changes.");
            }
         }

         token = new SecureRandom().nextLong();
      } catch (IOException exception) {
         SendMessage.chatToPlayer(player, ChatColor.RED + "A unknown error occurred while extracting the downloaded file, see console for details.");
         SendMessage.warnMessage("A unknown error occurred while extracting shop layout from " + file.getAbsolutePath());
         exception.printStackTrace();
      }
   }

   private void addValues(Config targetConfig, Config sourceConfig, String configKey) {
      Object targetValue = targetConfig.get(configKey);
      Object sourceValue = sourceConfig.get(configKey);
      if (targetValue instanceof List && sourceValue instanceof List) {
         for (Object sourceElement : (List)sourceValue) {
            if (!((List)targetValue).contains(sourceElement)) {
               ((List)targetValue).add(sourceElement);
            }
         }

         targetConfig.set(configKey, targetValue);
      } else if (targetValue instanceof ConfigurationSection && sourceValue instanceof ConfigurationSection) {
         for (String sectionId : ((ConfigurationSection)sourceValue).getKeys(false)) {
            ((ConfigurationSection)targetValue).set(sectionId, ((ConfigurationSection)sourceValue).get(sectionId));
         }

         targetConfig.set(configKey, targetValue);
      }
   }

   private boolean backupCurrentLayout(Player player, boolean layoutIncludesConfig) {
      ArrayList<String> filesToBackup = new ArrayList<>(Collections.singletonList("config.yml"));
      this.listFiles(new File(this.plugin.getDataFolder() + File.separator + "shops"), true).forEach(relativePath -> filesToBackup.add("shops/" + relativePath));
      this.listFiles(new File(this.plugin.getDataFolder() + File.separator + "sections"), true).forEach(relativePath -> filesToBackup.add("sections/" + relativePath));

      try {
         Path path = this.createZipFile();
         SendMessage.chatToPlayer(player, ChatColor.GREEN + "Saving backup from current layout as layouts/" + path.getFileName());
         FileOutputStream fileOutputStream = new FileOutputStream(path.toString());
         ZipOutputStream zipOutputStream = new ZipOutputStream(fileOutputStream);
         this.zipLayout(filesToBackup, zipOutputStream, false);
         zipOutputStream.close();
         fileOutputStream.close();
      } catch (IOException exception) {
         SendMessage.chatToPlayer(player, ChatColor.RED + "Failed to create a backup of the current shop layout, see console for details.");
         exception.printStackTrace();
         return false;
      }

      if (!layoutIncludesConfig) {
         filesToBackup.remove("config.yml");
         filesToBackup.add("temp-config.yml");
      }

      filesToBackup.forEach(relativePath -> {
         File file = new File(this.plugin.getDataFolder(), relativePath.replace("/", File.separator));

         try {
            Files.delete(file.toPath());
         } catch (IOException exception) {
         }
      });
      Arrays.stream(new File(this.plugin.getDataFolder() + File.separator + "shops").listFiles()).collect(Collectors.toList()).forEach(File::delete);
      Arrays.stream(new File(this.plugin.getDataFolder() + File.separator + "sections").listFiles()).collect(Collectors.toList()).forEach(File::delete);
      return true;
   }

   private File createLayout(String layoutName) {
      String basePath = this.plugin.getDataFolder() + File.separator + "layouts" + File.separator + "downloads" + File.separator + layoutName;
      File file = new File(basePath).getParentFile();
      if (!file.exists() || file.isFile()) {
         file.mkdirs();
      }

      int suffix = 0;

      while (new File(basePath + (suffix > 0 ? "(" + suffix + ")" : "")).exists()) {
         suffix++;
      }

      return Paths.get(basePath + (suffix > 0 ? "(" + suffix + ")" : "") + ".zip").toFile();
   }

   private String sendRequest(String endpointUrl, String jsonBody) throws MalformedURLException , IOException, UnsupportedEncodingException{
      HttpURLConnection httpURLConnection = (HttpURLConnection)new URL(endpointUrl).openConnection();
      httpURLConnection.setConnectTimeout(5000);
      httpURLConnection.setDoOutput(true);
      httpURLConnection.setRequestProperty("token", String.valueOf(token));
      httpURLConnection.setRequestProperty("Content-Type", "application/json");
      OutputStream outputStream = httpURLConnection.getOutputStream();
      OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream, "UTF-8");
      outputStreamWriter.write(jsonBody);
      outputStreamWriter.flush();
      outputStreamWriter.close();
      outputStream.close();
      httpURLConnection.connect();
      return new BufferedReader(new InputStreamReader(httpURLConnection.getInputStream())).readLine();
   }

   private SimplePair<SimpleLayout, String> getLayout(String layoutId, String endpointPath) throws MalformedURLException, IOException, LayoutNotFoundException, ParseException {
      HttpURLConnection httpURLConnection = (HttpURLConnection)new URL(getServer() + endpointPath + "?layout=" + layoutId).openConnection();
      httpURLConnection.setConnectTimeout(5000);
      httpURLConnection.setRequestProperty("token", String.valueOf(token));
      httpURLConnection.connect();
      String responseBody = new BufferedReader(new InputStreamReader(httpURLConnection.getInputStream())).readLine();
      switch (httpURLConnection.getResponseCode()) {
         case 200:
            SimpleLayout simpleLayout = new SimpleLayout(responseBody);
            return new SimplePair<>(simpleLayout, httpURLConnection.getHeaderField("token"));
         case 400:
            throw new LayoutNotFoundException();
         default:
            throw new NullPointerException("Server responded with " + httpURLConnection.getResponseCode() + ": " + responseBody);
      }
   }

   private String getAuthorizeURL(String layoutId) {
      return getServer() + "/authorize?token=" + token + "&layout=" + layoutId;
   }

   private void checkVerification(Player player, String layoutId, long remainingAttempts, Runnable task) {
      long nextAttempts = remainingAttempts - 100L;
      this.plugin.runKillableTaskLater(() -> {
         try {
            if (((HttpURLConnection)new URL(getServer() + "/check?token=" + token + "&layout=" + layoutId).openConnection()).getResponseCode() == 202) {
               task.run();
            } else if (nextAttempts != 0L) {
               this.checkVerification(player, layoutId, nextAttempts, task);
            } else {
               SendMessage.chatToPlayer(player, Lang.VALIDATION_EXPIRED.get());
            }
         } catch (IOException exception) {
            exception.printStackTrace();
         }
      }, 100L);
   }

   private void checkStatus(Player player, String layoutId, long remainingAttempts, Consumer<MarketplaceIntegration.UploadResponse> task) {
      long nextAttempts;
      long currentAttempts = nextAttempts = remainingAttempts - 100L;
      this.plugin
         .runKillableTaskLater(
            () -> {
               HttpURLConnection httpURLConnection = null;

               try {
                  httpURLConnection = (HttpURLConnection)new URL(getServer() + "/getStatus?token=" + token + "&layout=" + layoutId).openConnection();
                  int responseCode = httpURLConnection.getResponseCode();
                  if (responseCode == 200) {
                     task.accept(new MarketplaceIntegration.UploadResponse(true));
                  } else if (responseCode == 422) {
                     JsonObject jsonObject = (JsonObject)new Gson()
                        .fromJson(new BufferedReader(new InputStreamReader(httpURLConnection.getErrorStream())).readLine(), JsonObject.class);
                     task.accept(new MarketplaceIntegration.UploadResponse(false, jsonObject.get("reason").getAsString()));
                  } else if (currentAttempts != 0L) {
                     this.checkStatus(player, layoutId, currentAttempts, task);
                  } else {
                     SendMessage.chatToPlayer(player, ChatColor.RED + "A timeout occurred while uploading layout " + layoutId + ", please try again soon.");
                  }
               } catch (IOException exception) {
                  exception.printStackTrace();
               } finally {
                  httpURLConnection.disconnect();
               }
            },
            100L
         );
   }

   private Path createZipFile() {
      DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd-yyyy");
      LocalDateTime localDateTime = LocalDateTime.now();
      String basePath = this.plugin.getDataFolder() + File.separator + "layouts" + File.separator + "layout - " + dateTimeFormatter.format(localDateTime);
      int suffix = 0;

      while (new File(basePath + (suffix > 0 ? "(" + suffix + ")" : "")).exists()) {
         suffix++;
      }

      return Paths.get(basePath + (suffix > 0 ? "(" + suffix + ")" : "") + ".zip");
   }

   private void zipLayout(ArrayList<String> filePaths, ZipOutputStream zipOutputStream, boolean layoutIncludesConfig) throws FileNotFoundException , IOException{
      File file = this.plugin.getDataFolder();
      if (file.exists() && file.isDirectory()) {
         for (String relativePath : filePaths) {
            File layoutFile = new File(file, relativePath.replace("/", File.separator));
            if (!layoutFile.isDirectory()) {
               zipOutputStream.putNextEntry(new ZipEntry(relativePath));
               if (layoutIncludesConfig && relativePath.equals("config.yml")) {
                  zipOutputStream.write(this.stripTelemetry(new FileInputStream(layoutFile)));
               } else {
                  FileInputStream fileInputStream = new FileInputStream(layoutFile);
                  byte[] buffer = new byte[1024];

                  int readBytes;
                  while ((readBytes = fileInputStream.read(buffer)) >= 0) {
                     zipOutputStream.write(buffer, 0, readBytes);
                  }

                  fileInputStream.close();
               }
            }
         }
      }
   }

   // Uploaded layouts share config.yml with other servers: never include the local endpoints,
   // download tokens or bStats id in that file.
   private byte[] stripTelemetry(FileInputStream fileInputStream) throws IOException {
      ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
      byte[] buffer = new byte[1024];

      int readBytes;
      while ((readBytes = fileInputStream.read(buffer)) >= 0) {
         byteArrayOutputStream.write(buffer, 0, readBytes);
      }

      fileInputStream.close();
      String content = new String(byteArrayOutputStream.toByteArray(), StandardCharsets.UTF_8);
      String lineSeparator = content.contains("\r\n") ? "\r\n" : "\n";
      StringBuilder builder = new StringBuilder();
      boolean insideBannedSection = false;

      for (String line : content.split(lineSeparator, -1)) {
         if (!line.isEmpty() && !Character.isWhitespace(line.charAt(0)) && !line.startsWith("#")) {
            insideBannedSection = line.startsWith("update-checker:") || line.startsWith("cloud-features:") || line.startsWith("metrics:");
         }

         if (!insideBannedSection) {
            builder.append(line).append(lineSeparator);
         }
      }

      return builder.toString().getBytes(StandardCharsets.UTF_8);
   }

   private int upload(Path path, String layoutId) throws MalformedURLException , IOException, ProtocolException{
      URL url = new URL(getServer() + "/uploadLayout?layout=" + layoutId);
      HttpURLConnection httpURLConnection = (HttpURLConnection)url.openConnection();
      httpURLConnection.setDoOutput(true);
      httpURLConnection.setRequestMethod("POST");
      httpURLConnection.setRequestProperty("token", String.valueOf(token));
      httpURLConnection.setRequestProperty("Content-Type", "application/zip");
      OutputStream outputStream = httpURLConnection.getOutputStream();

      try {
         FileInputStream fileInputStream = new FileInputStream(new File(path.toUri()));

         try {
            byte[] buffer = new byte[4096];

            int readBytes;
            while ((readBytes = fileInputStream.read(buffer)) != -1) {
               outputStream.write(buffer, 0, readBytes);
            }

            outputStream.flush();
         } catch (Throwable exception) {
            try {
               fileInputStream.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }

            throw exception;
         }

         fileInputStream.close();
      } catch (Throwable exception) {
         if (outputStream != null) {
            try {
               outputStream.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (outputStream != null) {
         outputStream.close();
      }

      int responseCode = httpURLConnection.getResponseCode();
      httpURLConnection.disconnect();
      return responseCode;
   }

   private int update(Path path, String layoutId, String authToken, String statusMessage) throws MalformedURLException , IOException, ProtocolException{
      URL url = new URL(getServer() + "/updateLayout?layout=" + layoutId + "&token=" + token);
      HttpURLConnection httpURLConnection = (HttpURLConnection)url.openConnection();
      httpURLConnection.setDoOutput(true);
      httpURLConnection.setRequestMethod("POST");
      httpURLConnection.setRequestProperty("token", authToken);
      httpURLConnection.setRequestProperty("msg", statusMessage);
      httpURLConnection.setRequestProperty("Content-Type", "application/zip");
      OutputStream outputStream = httpURLConnection.getOutputStream();

      try {
         FileInputStream fileInputStream = new FileInputStream(new File(path.toUri()));

         try {
            byte[] buffer = new byte[4096];

            int readBytes;
            while ((readBytes = fileInputStream.read(buffer)) != -1) {
               outputStream.write(buffer, 0, readBytes);
            }

            outputStream.flush();
         } catch (Throwable exception) {
            try {
               fileInputStream.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }

            throw exception;
         }

         fileInputStream.close();
      } catch (Throwable exception) {
         if (outputStream != null) {
            try {
               outputStream.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }
         }

         throw exception;
      }

      if (outputStream != null) {
         outputStream.close();
      }

      int responseCode = httpURLConnection.getResponseCode();
      httpURLConnection.disconnect();
      return responseCode;
   }

   private void downloadFile(String layoutId, String authToken, File file, Runnable task) {
      try {
         HttpURLConnection httpURLConnection = (HttpURLConnection)new URL(getServer() + "/installLayout?layout=" + layoutId + "&token=" + token).openConnection();
         httpURLConnection.setConnectTimeout(5000);
         httpURLConnection.setRequestProperty("token", authToken);
         httpURLConnection.connect();
         BufferedInputStream bufferedInputStream = new BufferedInputStream(httpURLConnection.getInputStream());
         FileOutputStream fileOutputStream = new FileOutputStream(file);
         byte[] buffer = new byte[1024];

         int readBytes;
         while ((readBytes = bufferedInputStream.read(buffer, 0, 1024)) != -1) {
            fileOutputStream.write(buffer, 0, readBytes);
         }

         fileOutputStream.close();
         bufferedInputStream.close();
         task.run();
      } catch (IOException exception) {
         SendMessage.warnMessage("Failed to download layout from server");
         exception.printStackTrace();
      }
   }

   private ArrayList<String> listFiles(File file, boolean keepExtension) {
      ArrayList relativePaths = new ArrayList();
      if (file.exists() && file.isDirectory()) {
         Arrays.stream(file.listFiles()).forEach(fileEntry -> {
            if (fileEntry.isDirectory()) {
               for (String relativePath : this.listFiles(fileEntry, keepExtension)) {
                  relativePaths.add(fileEntry.getName() + "/" + relativePath);
               }
            } else {
               relativePaths.add(!keepExtension ? fileEntry.getName().split("\\.")[0] : fileEntry.getName());
            }
         });
      }

      return relativePaths;
   }

   private void disableCache(HttpURLConnection httpURLConnection) {
      httpURLConnection.setRequestProperty("Cache-Control", "no-cache, no-store, must-revalidate");
      httpURLConnection.setRequestProperty("Pragma", "no-cache");
      httpURLConnection.setRequestProperty("Expires", "0");
   }

   /**
    * Whether a marketplace upload creates a new layout or updates an existing one.
    */
   private static enum UploadReason {
      CREATE,
      UPDATE;

      private UploadReason() {
      }
   }

   /**
    * Parsed response from the marketplace upload-status endpoint.
    */
   private class UploadResponse {
      final boolean success;
      final String reason;

      public UploadResponse(boolean success) {
         this.success = success;
         this.reason = "";
      }

      public UploadResponse(boolean success, String reason) {
         this.success = success;
         this.reason = reason;
      }
   }
}
