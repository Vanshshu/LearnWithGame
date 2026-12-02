package edu.rural.learning.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import edu.rural.learning.domain.Profile;

public interface ProfileRepository extends JpaRepository<Profile, Long> {
}
