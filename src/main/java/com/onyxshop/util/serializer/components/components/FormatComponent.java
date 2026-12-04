package com.onyxshop.util.serializer.components.components;

import java.util.HashMap;
import com.onyxshop.util.serializer.components.Component;
import org.json.simple.JSONObject;

/**
 * A single formatted text run: color (legacy name or {@code #rrggbb} hex) plus
 * optional bold/italic/underline/obfuscated/strikethrough styling.
 *
 * <p>Serialization is deliberately sparse: only styling that was actually
 * requested is emitted. The one asymmetry is italic, which is written whenever
 * {@link #useItalic()} has been called, even though its emitted value is the
 * current {@code italic} flag.</p>
 */
public class FormatComponent implements Component {
   boolean useItalic;
   boolean reset;
   String text = "";
   String color = "";
   boolean bold;
   boolean italic;
   boolean underlined;
   boolean obfuscated;
   boolean strikethrough;

   public FormatComponent(int codeIndex) {
      this.useItalic = codeIndex > 1;
   }

   public FormatComponent(String content, String color, boolean bold, boolean italic, boolean underlined, boolean obfuscated, boolean strikethrough) {
      this.text = content;
      this.color = color;
      this.bold = bold;
      this.italic = italic;
      this.underlined = underlined;
      this.obfuscated = obfuscated;
      this.strikethrough = strikethrough;
   }

   public void setText(String content) {
      this.text = content;
   }

   public void setColor(String color) {
      this.color = color;
   }

   public void setHex(String hex) {
      this.color = "#" + hex;
   }

   public void setBold() {
      this.bold = true;
   }

   public void setItalic() {
      this.italic = true;
   }

   public void setUnderlined() {
      this.underlined = true;
   }

   public void setStrikethrough() {
      this.strikethrough = true;
   }

   public void setObfuscated() {
      this.obfuscated = true;
   }

   public void setReset() {
      this.reset = true;
   }

   public boolean isReset() {
      return this.reset;
   }

   public void useItalic() {
      this.useItalic = true;
   }

   @Override
   public Object serialize() {
      HashMap jsonFields = new HashMap();
      jsonFields.put("text", this.text);
      if (!this.color.isEmpty()) {
         jsonFields.put("color", this.color);
      }

      if (this.bold) {
         jsonFields.put("bold", true);
      }

      if (this.useItalic) {
         jsonFields.put("italic", this.italic);
      }

      if (this.underlined) {
         jsonFields.put("underlined", true);
      }

      if (this.obfuscated) {
         jsonFields.put("obfuscated", true);
      }

      if (this.strikethrough) {
         jsonFields.put("strikethrough", true);
      }

      return new JSONObject(jsonFields);
   }
}
