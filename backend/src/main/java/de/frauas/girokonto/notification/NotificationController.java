package de.frauas.girokonto.notification;

import de.frauas.girokonto.auth.AuthUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    // neueste zuerst, höchstens 50
    @GetMapping
    public List<NotificationDto> list(@AuthenticationPrincipal AuthUser me) {
        return notificationService.latest(me.id());
    }

    // für die Zahl an der Glocke: {"count": 3}
    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount(@AuthenticationPrincipal AuthUser me) {
        return Map.of("count", notificationService.unreadCount(me.id()));
    }

    @PostMapping("/{id}/read")
    public NotificationDto markRead(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return notificationService.markRead(me.id(), id);
    }
}
