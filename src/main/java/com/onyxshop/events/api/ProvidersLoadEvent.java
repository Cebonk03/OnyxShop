package com.onyxshop.events.api;

import com.onyxshop.api.events.CustomEvent;

/**
 * Fired after all optional providers have loaded or the startup fallback ran.
 */
public class ProvidersLoadEvent extends CustomEvent {
   final boolean wait;

   public ProvidersLoadEvent(boolean waitForProviders) {
      this.wait = waitForProviders;
   }
}
