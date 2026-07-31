package com.example.labrecords;

import com.example.labrecords.config.FileStorageProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(FileStorageProperties.class)
public class LabRecordsApplication {

  public static void main(String[] args) {
    SpringApplication.run(LabRecordsApplication.class, args);
  }
}
