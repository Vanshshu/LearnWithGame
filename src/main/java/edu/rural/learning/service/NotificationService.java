package edu.rural.learning.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class NotificationService {

    private final JdbcTemplate jdbcTemplate;

    public NotificationService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public void createOnce(long userId, String type, String title, String message, String dedupeKey) {
        try {
            jdbcTemplate.update("""
                    INSERT INTO notifications (user_id, notification_type, title, message, dedupe_key)
                    VALUES (?, ?, ?, ?, ?)
                    """, userId, type, title, message, dedupeKey);
        } catch (DuplicateKeyException ignored) {
            // The unique key makes concurrent delivery idempotent.
        }
    }

    @Transactional
    public void markRead(long userId, long notificationId) {
        int updated = jdbcTemplate.update("""
                UPDATE notifications
                SET read_at = COALESCE(read_at, CURRENT_TIMESTAMP)
                WHERE id = ? AND user_id = ?
                """, notificationId, userId);
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification not found");
        }
    }

    @Transactional
    public int markAllRead(long userId) {
        return jdbcTemplate.update("""
                UPDATE notifications
                SET read_at = CURRENT_TIMESTAMP
                WHERE user_id = ? AND read_at IS NULL
                """, userId);
    }
}
