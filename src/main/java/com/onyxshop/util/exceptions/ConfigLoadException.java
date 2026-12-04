package com.onyxshop.util.exceptions;

/** Thrown when a config file cannot be read or parsed. */
public class ConfigLoadException extends CustomException {
   public ConfigLoadException(String message) {
      super(message);
   }
}
