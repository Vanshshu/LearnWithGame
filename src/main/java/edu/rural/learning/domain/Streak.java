package edu.rural.learning.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "streaks")
public class Streak extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(name = "current_days", nullable = false)
    private int currentDays;

    @Column(name = "longest_days", nullable = false)
    private int longestDays;

    protected Streak() {
    }

    public static Streak initialize(Long userId) {
        Streak streak = new Streak();
        streak.userId = userId;
        return streak;
    }

    public Long getUserId() {
        return userId;
    }
}
