package com.onyxshop.util;

import java.util.function.Consumer;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import org.bukkit.ChatColor;
import org.bukkit.conversations.BooleanPrompt;
import org.bukkit.conversations.Conversation;
import org.bukkit.conversations.ConversationContext;
import org.bukkit.conversations.ConversationFactory;
import org.bukkit.conversations.Prompt;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Starts a yes/no conversation with a player and reports the answer through a
 * callback. Used for purchase/sell confirmation flows; the conversation times
 * out after 60 seconds, and an abandoned conversation reports {@code false}.
 *
 * <p>Conversations are driven by the Bukkit conversation API and must be started
 * on the server thread. The callback receives the raw boolean answer, or false
 * when the player closed the chat.
 */
public class ConfirmRequest {
   public ConfirmRequest(OnyxShop plugin, String shopId, Player player, Consumer<Boolean> confirmationCallback) {
      ConversationFactory conversationFactory = new ConversationFactory(plugin);
      Conversation conversation = conversationFactory.withFirstPrompt(this.getPrompt(shopId, confirmationCallback))
         .withLocalEcho(false)
         .withTimeout(60)
         .withPrefix(element -> Lang.SHOP_PREFIX.get().getLegacy() + ChatColor.RESET + " ")
         .addConversationAbandonedListener(conversationAbandonedEvent -> {
            if (conversationAbandonedEvent.gracefulExit()) {
               confirmationCallback.accept((Boolean)conversationAbandonedEvent.getContext().getSessionData("input"));
            } else {
               confirmationCallback.accept(false);
            }
         })
         .buildConversation(player);
      conversation.begin();
   }

   private Prompt getPrompt(final String promptText, Consumer<Boolean> confirmationCallback) {
      return new BooleanPrompt() {
         @Nullable
         protected Prompt acceptValidatedInput(@NotNull ConversationContext conversationContext, boolean response) {
            conversationContext.setSessionData("input", response);
            return Prompt.END_OF_CONVERSATION;
         }

         public String getPromptText(ConversationContext conversationContext) {
            return promptText;
         }
      };
   }
}
