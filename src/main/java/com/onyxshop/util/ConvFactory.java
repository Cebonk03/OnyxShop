package com.onyxshop.util;

import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.inventorys.editor.items.ConclusionScreen;
import com.onyxshop.methodes.ItemEditor;
import com.onyxshop.methodes.SendMessage;
import org.bukkit.ChatColor;
import org.bukkit.conversations.Conversation;
import org.bukkit.conversations.ConversationAbandonedEvent;
import org.bukkit.conversations.ConversationAbandonedListener;
import org.bukkit.conversations.ConversationContext;
import org.bukkit.conversations.ConversationFactory;
import org.bukkit.conversations.ConversationPrefix;
import org.bukkit.conversations.Prompt;
import org.bukkit.conversations.StringPrompt;
import org.bukkit.entity.Player;

/**
 * Chat-conversation input for the in-game item editor. Each prompt asks for one
 * text value (name, lore line, command, NBT/component data, stock frequency) and
 * writes it back through {@link ConfigManager} when the conversation completes
 * gracefully.
 *
 * <p>Conversations are Bukkit-managed and start on the caller thread; the
 * abandoned listener persists changes and reopens the conclusion screen.</p>
 */
public class ConvFactory {
   private ConversationFactory factory;
   private Conversation conv;
   Prompt name = new StringPrompt() {
      public String getPromptText(ConversationContext conversationContext) {
         return Lang.NAME_PROMPT_TEXT.get().getLegacy();
      }

      public Prompt acceptInput(ConversationContext conversationContext, String inputText) {
         conversationContext.setSessionData(conversationContext.getSessionData("option"), inputText);
         return Prompt.END_OF_CONVERSATION;
      }
   };
   Prompt lore = new StringPrompt() {
      public String getPromptText(ConversationContext conversationContext) {
         return Lang.LORE_PROMPT_TEXT.get().getLegacy();
      }

      public Prompt acceptInput(ConversationContext conversationContext, String inputText) {
         conversationContext.setSessionData(conversationContext.getSessionData("option"), inputText);
         return Prompt.END_OF_CONVERSATION;
      }
   };
   Prompt armorcolor = new StringPrompt() {
      public String getPromptText(ConversationContext conversationContext) {
         return null;
      }

      public Prompt acceptInput(ConversationContext conversationContext, String text) {
         return null;
      }
   };
   Prompt commands = new StringPrompt() {
      public String getPromptText(ConversationContext conversationContext) {
         return Lang.COMMAND_PROMPT_TEXT.get().getLegacy();
      }

      public Prompt acceptInput(ConversationContext conversationContext, String inputText) {
         conversationContext.setSessionData(conversationContext.getSessionData("option"), inputText);
         return Prompt.END_OF_CONVERSATION;
      }
   };
   Prompt nbtData = new StringPrompt() {
      public String getPromptText(ConversationContext conversationContext) {
         return Lang.NBTDATA_PROMPT_TEXT.get().getLegacy();
      }

      public Prompt acceptInput(ConversationContext conversationContext, String inputText) {
         conversationContext.setSessionData(conversationContext.getSessionData("option"), inputText);
         return Prompt.END_OF_CONVERSATION;
      }
   };
   Prompt frequency = new StringPrompt() {
      public String getPromptText(ConversationContext conversationContext) {
         return Lang.RESTOCK_FREQUENCY_PROMPT_TEXT.get().getLegacy();
      }

      public Prompt acceptInput(ConversationContext conversationContext, String inputText) {
         conversationContext.setSessionData(conversationContext.getSessionData("option"), inputText);
         return Prompt.END_OF_CONVERSATION;
      }
   };

   public ConvFactory() {
   }

   public void startConversation(Player player, ItemEditor.Option option, ItemEditor.Action action, String itemPath, int index) {
      this.factory = new ConversationFactory(OnyxShop.getInstance());
      switch (option) {
         case DISPLAYNAME:
         case NAME:
            this.conv = this.factory
               .withFirstPrompt(this.name)
               .addConversationAbandonedListener(new ConvFactory.ConvAbandon())
               .withEscapeSequence("exit")
               .withLocalEcho(false)
               .withTimeout(60)
               .withPrefix(new ConvFactory.ConvPrefix())
               .buildConversation(player);
            break;
         case LORE:
         case DISPLAYLORE:
            this.conv = this.factory
               .withFirstPrompt(this.lore)
               .addConversationAbandonedListener(new ConvFactory.ConvAbandon())
               .withEscapeSequence("exit")
               .withLocalEcho(false)
               .withTimeout(60)
               .withPrefix(new ConvFactory.ConvPrefix())
               .buildConversation(player);
            this.conv.getContext().setSessionData("index", index);
            break;
         case BUY_COMMANDS:
         case SELL_COMMANDS:
            this.conv = this.factory
               .withFirstPrompt(this.commands)
               .addConversationAbandonedListener(new ConvFactory.ConvAbandon())
               .withEscapeSequence("exit")
               .withLocalEcho(false)
               .withTimeout(60)
               .withPrefix(new ConvFactory.ConvPrefix())
               .buildConversation(player);
            this.conv.getContext().setSessionData("index", index);
            break;
         case NBTDATA:
         case COMPONENTS:
            this.conv = this.factory
               .withFirstPrompt(this.nbtData)
               .addConversationAbandonedListener(new ConvFactory.ConvAbandon())
               .withEscapeSequence("exit")
               .withLocalEcho(false)
               .withTimeout(60)
               .withPrefix(new ConvFactory.ConvPrefix())
               .buildConversation(player);
            break;
         case GLOBAL_STOCK_FREQUENCY:
         case PLAYER_STOCK_FREQUENCY:
            this.conv = this.factory
               .withFirstPrompt(this.frequency)
               .addConversationAbandonedListener(new ConvFactory.ConvAbandon())
               .withEscapeSequence("exit")
               .withLocalEcho(false)
               .withTimeout(60)
               .withPrefix(new ConvFactory.ConvPrefix())
               .buildConversation(player);
      }

      this.conv.getContext().setSessionData("option", option);
      this.conv.getContext().setSessionData("action", action);
      this.conv.getContext().setSessionData("itemPath", itemPath);
      this.conv.begin();
   }

   /** Persists the conversation answer and reopens the conclusion screen. */
   class ConvAbandon implements ConversationAbandonedListener {
      ConvAbandon() {
      }

      public void conversationAbandoned(ConversationAbandonedEvent event) {
         Player player = (Player)event.getContext().getForWhom();
         if (event.gracefulExit()) {
            ItemEditor.Option option = (ItemEditor.Option)event.getContext().getSessionData("option");
            ItemEditor.Action action = (ItemEditor.Action)event.getContext().getSessionData("action");
            String[] itemIds = ((String)event.getContext().getSessionData("itemPath")).split("\\.");
            String shopName = itemIds[0];
            String sectionPath = itemIds[1] + "." + itemIds[2] + "." + itemIds[3];
            switch (option) {
               case DISPLAYNAME:
               case NAME:
                  ConfigManager.getShop(shopName).set("pages." + sectionPath + "." + option.getKey(), event.getContext().getSessionData(option));
                  break;
               case LORE:
               case DISPLAYLORE:
               case BUY_COMMANDS:
               case SELL_COMMANDS:
                  List entryList = ConfigManager.getShop(shopName).getStringList("pages." + sectionPath + "." + option.getKey());
                  String inputValue = String.valueOf(event.getContext().getSessionData(option));
                  if (action == ItemEditor.Action.ADD) {
                     entryList.add(inputValue);
                  } else if (action == ItemEditor.Action.EDIT) {
                     Integer editIndex = (Integer)event.getContext().getSessionData("index");
                     if (editIndex != null && editIndex != -1) {
                        entryList.set(editIndex, inputValue);
                     } else {
                        entryList.clear();
                        entryList.add(inputValue);
                     }
                  }

                  ConfigManager.getShop(shopName).set("pages." + sectionPath + "." + option.getKey(), entryList);
                  break;
               case NBTDATA:
               case COMPONENTS:
                  ConfigManager.getShop(shopName).set("pages." + sectionPath + "." + option.getKey(), event.getContext().getSessionData(option));
                  break;
               case GLOBAL_STOCK_FREQUENCY:
               case PLAYER_STOCK_FREQUENCY:
                  String cronExpression = (String)event.getContext().getSessionData(option);

                  try {
                     LinkedList scheduleDates = OnyxShop.getInstance().getScheduleManager().validate(cronExpression);
                     if (scheduleDates.isEmpty()) {
                        SendMessage.warnMessage(player, "Invalid cron expression, this schedule will not fire again.");
                        ConvFactory.this.startConversation(player, option, action, shopName + "." + sectionPath, -1);
                        return;
                     }

                     StringBuilder builder = new StringBuilder();

                     for (int size = 0; size < scheduleDates.size(); size++) {
                        builder.append(
                           ChatColor.GRAY
                              + "-"
                              + ChatColor.GREEN
                              + " "
                              + TimeUtils.getDateTime(((Date)scheduleDates.get(size)).getTime())
                              + (size != scheduleDates.size() ? "\n" : "")
                        );
                     }

                     SendMessage.infoMessage(player, ChatColor.GREEN + "Loaded cron job with following schedule dates loaded(up to 5):\n" + builder.toString());
                     ConfigManager.getShop(shopName).set("pages." + sectionPath + "." + option.getKey(), cronExpression);
                  } catch (RuntimeException exception) {
                     SendMessage.warnMessage(
                        player, ChatColor.RED + "Invalid cron expression format with reason(See console for more details): " + exception.getMessage()
                     );
                     SendMessage.warnMessage(ChatColor.RED + "Invalid cron expression format specified while executing command");
                     exception.printStackTrace();
                     ConvFactory.this.startConversation(player, option, action, shopName + "." + sectionPath, -1);
                     return;
                  }
            }

            ConfigManager.saveShop(shopName);
            new ConclusionScreen(player, OnyxShop.getInstance().getShopItem(shopName, sectionPath), option, action, null);
         } else {
            SendMessage.chatToPlayer(player, Lang.EXITED_CONVERSATION.get());
         }
      }
   }

   /** Prefixes conversation prompts with the configured shop prefix. */
   private static class ConvPrefix implements ConversationPrefix {
      private ConvPrefix() {
      }

      public String getPrefix(ConversationContext conversationContext) {
         return Lang.SHOP_PREFIX.get().getLegacy() + ChatColor.RESET + " ";
      }
   }
}
