package edu.rural.learning.domain;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "progress")
public class Progress extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "learning_objective_id", nullable = false)
    private Long learningObjectiveId;

    @Column(name = "mastery_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal masteryScore;

    @Column(nullable = false, length = 16)
    private String status;

    protected Progress() {
    }

    public Long getId() {
        return id;
    }

    public Long getLearningObjectiveId() {
        return learningObjectiveId;
    }

    public BigDecimal getMasteryScore() {
        return masteryScore;
    }

    public String getStatus() {
        return status;
    }
}
