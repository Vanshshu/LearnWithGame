package edu.rural.learning.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import edu.rural.learning.domain.Progress;

public interface ProgressRepository extends JpaRepository<Progress, Long> {

    List<Progress> findAllByUserIdOrderById(Long userId);
}
