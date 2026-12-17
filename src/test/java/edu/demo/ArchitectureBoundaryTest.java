package edu.demo;

import java.io.IOException;
import java.nio.file.*;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ArchitectureBoundaryTest {
    @Test void layerBoundaries() throws IOException {
        Path main = Path.of("src/main");
        Path base = main.resolve("java/edu/demo");
        assertTrue(Files.isDirectory(base), "请使用 Maven 源码目录");
        try (var paths = Files.walk(main)) {
            for (Path p : paths.filter(Files::isRegularFile).toList()) {
                String file = p.getFileName().toString();
                assertFalse(file.matches("(?i).*\\.jsp[xf]?"), p.toString());
                if (!file.endsWith(".java")) continue;
                String layer = p.getParent().getFileName().toString();
                assertEquals(base, p.getParent().getParent(), p.toString());
                assertTrue(Set.of("model", "dao", "service", "controller").contains(layer), p.toString());
                String code = Files.readString(p);
                assertFalse(code.contains("javax." + "servlet"), p.toString());
                if (!layer.equals("controller")) assertFalse(code.contains("jakarta.servlet"), p.toString());
                if (!layer.equals("dao")) assertFalse(code.contains("java.sql") || code.contains("SQLException"), p.toString());
                if (layer.equals("controller") && !file.equals("AppContext.java")) {
                    assertFalse(code.contains("edu.demo.dao") || code.contains("UserCredential"), p.toString());
                }
                if (layer.equals("dao")) assertFalse(code.contains("edu.demo.service"), p.toString());
            }
        }
    }
}
