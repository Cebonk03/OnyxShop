package com.onyxshop.util.exceptions;

/** Thrown when a config file cannot be written. */
public class ConfigSaveException extends CustomException {
   public ConfigSaveException(String message) {
      super(message);
   }
}
