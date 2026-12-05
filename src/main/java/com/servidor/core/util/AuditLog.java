package com.servidor.core.util;

import com.servidor.core.ServerCore;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Registro de acoes importantes em servercore/logs/acoes.log. */
public class AuditLog {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final Path file;

    public AuditLog(Path file) {
        this.file = file;
    }

    public synchronized void log(String category, String message) {
        String line = "[" + LocalDateTime.now().format(FMT) + "] " + category + " | " + message + System.lineSeparator();
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.write(file, line.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            ServerCore.LOGGER.error("Falha ao gravar log de acoes", e);
        }
    }
}
