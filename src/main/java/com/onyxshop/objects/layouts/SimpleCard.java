package com.onyxshop.objects.layouts;

import java.util.HashMap;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.objects.inventorys.AuthRequest;
import org.bukkit.Bukkit;
import org.json.simple.JSONObject;

/**
* Mutable data for a layout card: title, description, tags, and the auth method used when
* the card is uploaded.
*/
public class SimpleCard {
   private AuthRequest.AuthMethod authMethod;
   private boolean prem = true;
   private long token;
   private String title;
   private String description;
   private List<String> tags;

   public SimpleCard() {
   }

   public void setAuthMethod(AuthRequest.AuthMethod authMethod) {
      this.authMethod = authMethod;
   }

   public void setToken(long token) {
      this.token = token;
   }

   public void setTitle(String title) {
      this.title = title;
   }

   public void setDescription(String description) {
      this.description = description;
   }

   public void setTags(List<String> tags) {
      this.tags = tags;
   }

   public String getTitle() {
      return this.title;
   }

   public String getDescription() {
      return this.description;
   }

   public List<String> getTags() {
      return this.tags;
   }

   public AuthRequest.AuthMethod getAuthMethod() {
      return this.authMethod;
   }

   @Override
   public String toString() {
      HashMap data = new HashMap();
      data.put("authMethod", this.authMethod.name());
      data.put("token", this.token);
      data.put("title", this.title);
      data.put("description", this.description);
      data.put("tags", this.tags);
      data.put("plVer", OnyxShop.getInstance().getDescription().getVersion());
      data.put("mcVer", Bukkit.getBukkitVersion().split("-")[0]);
      return new JSONObject(data).toString();
   }
}
