package com.linkup.user.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;
import java.time.LocalDateTime;

/** Immutable audit record for an admin moderation decision. */
@Entity
@Table(name = "moderation_actions")
@Getter @Setter
public class ModerationAction {
    public enum Action { REVIEW_REPORT, SUSPEND, BAN, REINSTATE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String adminUsername;

    @Column(length = 64)
    private String targetPublicId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private Action action;

    @Column(length = 500)
    private String reason;

    private Long reportId;
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();
}
