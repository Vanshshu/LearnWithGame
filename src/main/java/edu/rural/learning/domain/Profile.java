package edu.rural.learning.domain;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;

@Entity
@Table(name = "profiles")
public class Profile extends AuditedEntity {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @NotBlank
    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "preferred_language", nullable = false, length = 32)
    private String preferredLanguage = "en";

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "school_name", length = 160)
    private String schoolName;

    @Column(name = "avatar_url", length = 2048)
    private String avatarUrl;

    protected Profile() {
    }

    public static Profile create(User user, String displayName) {
        Profile profile = new Profile();
        profile.user = user;
        profile.displayName = displayName;
        profile.preferredLanguage = "en";
        return profile;
    }

    public Long getUserId() {
        return userId;
    }

    public User getUser() {
        return user;
    }

    public String getDisplayName() {
        return displayName;
    }
}
