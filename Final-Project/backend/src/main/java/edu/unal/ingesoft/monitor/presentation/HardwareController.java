package edu.unal.ingesoft.monitor.presentation;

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

    public HardwareController(WindowsHardwareInventory inventory) {
        this.inventory = inventory;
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
