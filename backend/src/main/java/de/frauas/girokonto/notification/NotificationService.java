package de.frauas.girokonto.notification;

import de.frauas.girokonto.common.ApiException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

// In-App-Benachrichtigungen für alle Pakete: notify(...) aufrufen, die App zeigt sie unter der Glocke
@Service
public class NotificationService {

    private static final int MAX_LIST = 50;
    private static final int MAX_TITLE = 100;
    private static final int MAX_BODY = 300;
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");   // "heute" wie beim Tageslimit

    private final NotificationRepository notifications;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    @Transactional
    public Notification notify(Long userId, String type, String title, String body) {
        return notify(userId, type, title, body, null, null);
    }

    // bookingId: Buchung, zu der die Nachricht gehört (z. B. Geldeingang) · approvalRequestId: Anfrage (DE4b)
    @Transactional
    public Notification notify(Long userId, String type, String title, String body, Long bookingId,
                               Long approvalRequestId) {
        return notifications.save(new Notification(userId, type, cut(title, MAX_TITLE), cut(body, MAX_BODY),
                bookingId, approvalRequestId, Instant.now(clock)));
    }

    // Für Jobs, die doppelt laufen dürfen: zu derselben Buchung höchstens eine Nachricht dieses Typs
    @Transactional
    public void notifyOnce(Long userId, String type, String title, String body, Long bookingId) {
        if (!notifications.existsByUserIdAndTypeAndBookingId(userId, type, bookingId)) {
            notify(userId, type, title, body, bookingId, null);
        }
    }

    // Sicherheitswarnung, die auch bleiben muss, wenn die Anfrage danach mit einem Fehler abbricht
    // (z. B. Tageslimit überschritten → 400 → Rollback). Darum eigene Transaktion (REQUIRES_NEW).
    // Pro Nutzer, Typ und Titel höchstens eine am Tag – sonst kommt bei jedem neuen Versuch wieder eine.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void warnOncePerDay(Long userId, String type, String title, String body) {
        Instant startOfDay = LocalDate.now(clock.withZone(ZONE)).atStartOfDay(ZONE).toInstant();
        if (!notifications.existsByUserIdAndTypeAndTitleAndCreatedAtGreaterThanEqual(userId, type,
                cut(title, MAX_TITLE), startOfDay)) {
            notify(userId, type, title, body, null, null);
        }
    }

    @Transactional(readOnly = true)
    public List<NotificationDto> latest(Long userId) {
        return notifications.findByUserIdOrderByCreatedAtDescIdDesc(userId, PageRequest.of(0, MAX_LIST))
                .stream().map(NotificationDto::from).toList();
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notifications.countByUserIdAndReadFalse(userId);
    }

    // fremde oder unbekannte Nachricht → 404 (nicht verraten, dass es sie gibt)
    @Transactional
    public NotificationDto markRead(Long userId, Long id) {
        Notification n = notifications.findByIdAndUserId(id, userId)
                .orElseThrow(() -> ApiException.notFound("Benachrichtigung nicht gefunden"));
        n.setRead(true);
        return NotificationDto.from(n);
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
