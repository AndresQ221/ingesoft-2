package edu.unal.ingesoft.monitor.presentation;

import edu.unal.ingesoft.monitor.application.SessionService;
import edu.unal.ingesoft.monitor.domain.ActivitySession;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/devices/{deviceId}/sessions")
public class SessionController {
    private final SessionService sessions;

    public SessionController(SessionService sessions) {
        this.sessions = sessions;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ActivitySession start(@PathVariable String deviceId, @RequestBody StartSession request) {
        DemoController.requireWritableDevice(deviceId);
        return sessions.start(deviceId, request.label());
    }

    @PatchMapping("/{id}/close")
    public ActivitySession close(@PathVariable String deviceId, @PathVariable UUID id) {
        DemoController.requireWritableDevice(deviceId);
        return sessions.close(deviceId, id);
    }

    @GetMapping
    public List<ActivitySession> list(@PathVariable String deviceId) {
        return sessions.list(deviceId);
    }

    @GetMapping("/comparison")
    public SessionService.Comparison compare(@PathVariable String deviceId, @RequestParam UUID baselineId,
            @RequestParam UUID candidateId) {
        return sessions.compare(deviceId, baselineId, candidateId);
    }

    @GetMapping("/{id}/timeline")
    public SessionService.Timeline timeline(@PathVariable String deviceId, @PathVariable UUID id) {
        return sessions.timeline(deviceId, id);
    }

    @ExceptionHandler(SessionService.MissingResource.class)
    ProblemDetail missing() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Device or session not found.");
    }

    @ExceptionHandler(SessionService.SessionConflict.class)
    ProblemDetail conflict(SessionService.SessionConflict error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, error.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalid(IllegalArgumentException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, error.getMessage());
    }

    public record StartSession(String label) {}
}
