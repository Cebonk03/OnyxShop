package com.onyxshop.util.serializer.components.components;

import com.onyxshop.util.serializer.components.Component;

/**
 * Plain text leaf node. Serializes directly to the raw string it was built with.
 */
public class TextComponent implements Component {
   public String text;

   public TextComponent(String content) {
      this.text = content;
   }

   @Override
   public Object serialize() {
      return this.text;
   }
}
