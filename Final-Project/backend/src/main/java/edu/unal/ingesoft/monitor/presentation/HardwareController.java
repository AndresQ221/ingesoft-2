package edu.unal.ingesoft.monitor.presentation;

import edu.unal.ingesoft.monitor.infrastructure.LocalCpuSnapshot;
import edu.unal.ingesoft.monitor.infrastructure.WindowsHardwareInventory;
import java.util.Locale;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class HardwareController {
    private final WindowsHardwareInventory inventory;
    private final LocalCpuSnapshot cpu;

    public HardwareController(WindowsHardwareInventory inventory, LocalCpuSnapshot cpu) {
        this.inventory = inventory;
        this.cpu = cpu;
    }

    @GetMapping(value = {"/api/v1/hardware/telemetry", "/api/v1/hardware/cpu"},
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<LocalCpuSnapshot.Details> cpuDetails() {
        return cpu.latest()
                .map(details -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(details))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }

    @GetMapping(value = "/api/v1/hardware", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> hardware() {
        if (!System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows")) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Hardware inventory requires Windows.");
        }
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .contentType(MediaType.APPLICATION_JSON).body(inventory.read());
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Hardware query interrupted.");
        } catch (Exception error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Hardware information is unavailable.", error);
        }
    }
}
