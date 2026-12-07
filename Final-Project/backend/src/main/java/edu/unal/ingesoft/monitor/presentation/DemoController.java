package edu.unal.ingesoft.monitor.presentation;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class DemoController {
    @GetMapping({"/demo", "/demo/"})
    public String dashboard() {
        return "forward:/index.html";
    }

    static void requireWritableDevice(String deviceId) {
        if ("demo-pc".equals(deviceId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The synthetic demo is read-only.");
        }
    }
}
