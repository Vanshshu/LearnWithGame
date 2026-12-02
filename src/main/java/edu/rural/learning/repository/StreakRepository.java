package edu.rural.learning.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import edu.rural.learning.domain.Streak;

public interface StreakRepository extends JpaRepository<Streak, Long> {

    boolean existsByUserId(Long userId);
}
