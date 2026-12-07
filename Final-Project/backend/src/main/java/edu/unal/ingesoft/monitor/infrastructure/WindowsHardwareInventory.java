package edu.unal.ingesoft.monitor.infrastructure;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class WindowsHardwareInventory {
    public byte[] read() throws Exception {
        try (var script = new ClassPathResource("hardware-inventory.ps1").getInputStream()) {
            String command = new String(script.readAllBytes(), StandardCharsets.UTF_8);
            String encoded = Base64.getEncoder().encodeToString(command.getBytes(StandardCharsets.UTF_16LE));
            Process process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-EncodedCommand", encoded).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                var output = executor.submit(() -> process.getInputStream().readAllBytes());
                try {
                    if (!process.waitFor(15, TimeUnit.SECONDS)) {
                        throw new TimeoutException("Windows inventory query timed out.");
                    }
                    byte[] json = output.get(1, TimeUnit.SECONDS);
                    if (process.exitValue() != 0 || json.length == 0) {
                        throw new IOException("Windows inventory query did not return data.");
                    }
                    return json;
                } finally {
                    if (process.isAlive()) process.destroyForcibly();
                }
            }
        }
    }
}
