package com.example.labrecords.config;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "lab-records")
public class FileStorageProperties {
  private String storageDir = "../storage/backend";

  public Path getStorageDir() {
    return Path.of(storageDir);
  }

  public void setStorageDir(String storageDir) {
    this.storageDir = storageDir;
  }
}
