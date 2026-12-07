package lk.argus.api.web;

import java.util.List;
import lk.argus.api.persistence.AlertRepository;
import lk.argus.api.persistence.AlertRepository.AlertView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/alerts")
public class AlertController {

    private final AlertRepository alerts;

    public AlertController(AlertRepository alerts) {
        this.alerts = alerts;
    }

    @GetMapping
    public List<AlertView> recent(@RequestParam(defaultValue = "50") int limit) {
        return alerts.recent(Math.clamp(limit, 1, 500));
    }
}
