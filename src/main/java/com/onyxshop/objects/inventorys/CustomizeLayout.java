package com.onyxshop.objects.inventorys;

import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ShopInventory;
import com.onyxshop.objects.layouts.SimpleCard;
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
* Chat conversation that edits a shop layout's card data (title, description, tags) and
* passes the resulting card to its callback.
*/
public class CustomizeLayout extends ShopInventory {
   private ConversationFactory factory;
   private Conversation conv;
   private final SimpleCard card = new SimpleCard();
   private final Pattern namePattern = Pattern.compile("[a-zA-Z0-9]+");
   private final OnyxShop plugin = OnyxShop.getInstance();
   private final ArrayList<String> files = new ArrayList<>();
   private final Player player;
   private final Consumer<SimpleCard> onComplete;
   private final Prompt prompt = new StringPrompt() {
      public String getPromptText(ConversationContext conversationContext) {
         switch (CustomizeLayout.Input.valueOf((String)conversationContext.getSessionData("input"))) {
            case TITLE:
               CustomizeLayout.this.player.sendTitle("§bEnter layout title", "", 5, 80, 5);
               return "§aEnter a title for this layout.\n§aExample: ModernLayout";
            case DESC:
               CustomizeLayout.this.player.sendTitle("§bEnter description", "", 5, 80, 5);
               return "§aEnter a description for this layout.\n§aExample: Modern shop layout with almost every in-game item, designed for 1.21 survival based servers.";
            case TAGS:
               CustomizeLayout.this.player.sendTitle("§bEnter tags", "", 5, 80, 5);
               return "§aTags can be used to easily identify this layout, use the format of §f#<tag>§a, use commas(',') to specify multiple tags.\n§aExample: #modern, #allItems, #cheap";
            default:
               return null;
         }
      }

      public Prompt acceptInput(ConversationContext conversationContext, String input) {
         conversationContext.setSessionData("result", input);
         return Prompt.END_OF_CONVERSATION;
      }
   };

   public CustomizeLayout(Player player, Consumer<SimpleCard> task) {
      this.onComplete = task;
      this.player = player;
      this.startConversation(player, CustomizeLayout.Input.TITLE);
   }

   private void startConversation(Player player, CustomizeLayout.Input input) {
      this.factory = new ConversationFactory(OnyxShop.getInstance());
      this.conv = this.factory
         .withFirstPrompt(this.prompt)
         .addConversationAbandonedListener(new CustomizeLayout.ConvAbandon())
         .withEscapeSequence("exit")
         .withLocalEcho(false)
         .withTimeout(60)
         .withPrefix(new CustomizeLayout.ConvPrefix())
         .buildConversation(player);
      this.conv.getContext().setSessionData("input", input.name());
      this.conv.begin();
   }

   private final class ConvAbandon implements ConversationAbandonedListener {
      private ConvAbandon() {
      }

      public void conversationAbandoned(ConversationAbandonedEvent event) {
         Player player = (Player)event.getContext().getForWhom();
         if (!event.gracefulExit()) {
            SendMessage.chatToPlayer(player, Lang.EXITED_CONVERSATION.get());
         } else {
            String input = (String)event.getContext().getSessionData("result");
            switch (CustomizeLayout.Input.valueOf((String)event.getContext().getSessionData("input"))) {
               case TITLE:
                  if (input.length() < 6) {
                     SendMessage.chatToPlayer(player, "§cTitle must be longer as 6 characters");
                     CustomizeLayout.this.startConversation(player, CustomizeLayout.Input.TITLE);
                  } else if (input.length() > 32) {
                     SendMessage.chatToPlayer(player, "§cInvalid title, title cannot be longer as 32 characters");
                     CustomizeLayout.this.startConversation(player, CustomizeLayout.Input.TITLE);
                  } else {
                     CustomizeLayout.this.card.setTitle(input);
                     CustomizeLayout.this.startConversation(player, CustomizeLayout.Input.DESC);
                  }

                  return;
               case DESC:
                  if (input.length() < 60) {
                     SendMessage.chatToPlayer(player, "§cDescription must be longer as 60 characters, please write a descriptive explanation of your layout");
                     CustomizeLayout.this.startConversation(player, CustomizeLayout.Input.DESC);
                     return;
                  }

                  CustomizeLayout.this.card.setDescription(input);
                  CustomizeLayout.this.startConversation(player, CustomizeLayout.Input.TAGS);
                  return;
               case TAGS:
                  ArrayList tags = new ArrayList();
                  if (input.equalsIgnoreCase("skip")) {
                     SendMessage.chatToPlayer(player, "§cAtleast 1 tag is required!");
                     CustomizeLayout.this.startConversation(player, CustomizeLayout.Input.TAGS);
                     return;
                  }

                  for (String tag : input.replace(" ", "").split(",")) {
                     if (tag.startsWith("#")) {
                        tag = tag.substring(1);
                     }

                     if (!CustomizeLayout.this.namePattern.matcher(tag).matches()) {
                        SendMessage.chatToPlayer(player, "§cInvalid tag for " + tag + ", contains invalid characters");
                        CustomizeLayout.this.startConversation(player, CustomizeLayout.Input.TAGS);
                        return;
                     }

                     if (tag.length() > 10) {
                        SendMessage.chatToPlayer(player, "§cInvalid tag for " + tag + ", tag cannot be longer as 10 characters");
                        CustomizeLayout.this.startConversation(player, CustomizeLayout.Input.TAGS);
                        return;
                     }

                     tags.add(tag);
                  }

                  CustomizeLayout.this.card.setTags(tags);
               default:
                  CustomizeLayout.this.onComplete.accept(CustomizeLayout.this.card);
            }
         }
      }
   }

   private final class ConvPrefix implements ConversationPrefix {
      private ConvPrefix() {
      }

      public String getPrefix(ConversationContext conversationContext) {
         return Lang.SHOP_PREFIX.get().getLegacy() + ChatColor.RESET + " ";
      }
   }

   private static enum Input {
      GUIDELINES,
      TITLE,
      DESC,
      TAGS;

      private Input() {
      }
   }
}
