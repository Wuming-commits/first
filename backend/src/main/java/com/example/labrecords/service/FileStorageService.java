package com.example.labrecords.service;

import com.example.labrecords.config.FileStorageProperties;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileStorageService {
  private final FileStorageProperties properties;

  public FileStorageService(FileStorageProperties properties) {
    this.properties = properties;
  }

  public StoredFile store(MultipartFile file) throws IOException {
    String originalName = file.getOriginalFilename() == null ? "upload.dat" : file.getOriginalFilename();
    String safeName = originalName.replaceAll("[^a-zA-Z0-9._-]", "_");
    Path dayDir = properties.getStorageDir()
        .resolve("raw")
        .resolve(LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE))
        .toAbsolutePath()
        .normalize();
    Files.createDirectories(dayDir);
    Path target = dayDir.resolve(UUID.randomUUID() + "_" + safeName).normalize();
    if (!target.startsWith(dayDir)) {
      throw new IOException("Unsafe storage path");
    }
    file.transferTo(target);
    return new StoredFile(target, sha256(target));
  }

  private String sha256(Path path) throws IOException {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      try (InputStream inputStream = Files.newInputStream(path);
          DigestInputStream digestInputStream = new DigestInputStream(inputStream, digest)) {
        digestInputStream.transferTo(OutputStream.nullOutputStream());
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (Exception ex) {
      if (ex instanceof IOException ioException) {
        throw ioException;
      }
      throw new IOException("Unable to calculate sha256", ex);
    }
  }

  public record StoredFile(Path path, String sha256) {
  }
}
