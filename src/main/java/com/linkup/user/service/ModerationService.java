package com.linkup.user.service;

import com.linkup.user.entity.ChatReport;
import com.linkup.user.entity.ModerationAction;
import com.linkup.user.entity.User;
import com.linkup.user.notification.NotificationService;
import com.linkup.user.notification.NotificationType;
import com.linkup.user.repository.ChatReportRepository;
import com.linkup.user.repository.ModerationActionRepository;
import com.linkup.user.repository.UserRepository;
import com.linkup.user.utils.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Admin moderation operations. HTTP authorization (ADMIN authority on
 * /api/moderation/**) is enforced in SecurityConfig; this service owns the
 * account-state transitions and writes an audit row for every action.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ModerationService {
    public record ReportView(Long id, String reporter, String target, String targetPublicId,
                             String reason, String evidence, Instant createdAt, boolean reviewed) {
        static ReportView from(ChatReport report) {
            String target = report.getTarget();
            String targetPublicId = target != null && target.startsWith("u:") && target.length() > 2
                    ? target.substring(2) : null;
            return new ReportView(report.getId(), report.getReporter(), target, targetPublicId,
                    report.getReason(), report.getEvidence(), report.getCreatedAt(), report.isReviewed());
        }
    }

    public record UserActionView(String publicId, String action, boolean banned,
                                 LocalDateTime bannedUntil) {}

    private final ChatReportRepository reports;
    private final UserRepository users;
    private final ModerationActionRepository actions;
    private final NotificationService notifications;

    @Transactional(readOnly = true)
    public Page<ReportView> listReports(int page) {
        return reports.findAll(PageRequest.of(Math.max(0, page), 25,
                Sort.by("createdAt").descending())).map(ReportView::from);
    }

    public ReportView reviewReport(String adminUsername, Long reportId) {
        ChatReport report = reports.findById(reportId)
                .orElseThrow(() -> new IllegalArgumentException("Report not found."));
        if (!report.isReviewed()) {
            report.setReviewed(true);
            reports.save(report);
            audit(adminUsername, targetPublicId(report), ModerationAction.Action.REVIEW_REPORT,
                    null, report.getId(), null);
            if (report.getReporter() != null && report.getReporter().startsWith("u:")) {
                users.findByPublicId(report.getReporter().substring(2)).ifPresent(user ->
                        notifications.create(user, null, NotificationType.REPORT_UPDATE,
                                report.getId(), null, "Your report was reviewed",
                                "Thank you for helping keep LinkUp safe. Your report has been reviewed.", false));
            }
        }
        return ReportView.from(report);
    }

    public UserActionView suspend(String adminUsername, String publicId, String reason, Integer days) {
        String cleanReason = requireReason(reason);
        int length = days == null ? 7 : days;
        if (length < 1 || length > 3650)
            throw new IllegalArgumentException("Suspension days must be between 1 and 3650.");
        User target = requireModeratable(adminUsername, publicId);
        LocalDateTime until = LocalDateTime.now().plusDays(length);
        target.setIsBanned(true);
        target.setBannedUntil(until);
        invalidateSessions(target);
        users.save(target);
        audit(adminUsername, publicId, ModerationAction.Action.SUSPEND, cleanReason, null, until);
        return view(target, "SUSPEND");
    }

    public UserActionView ban(String adminUsername, String publicId, String reason) {
        String cleanReason = requireReason(reason);
        User target = requireModeratable(adminUsername, publicId);
        target.setIsBanned(true);
        target.setBannedUntil(null);
        invalidateSessions(target);
        users.save(target);
        audit(adminUsername, publicId, ModerationAction.Action.BAN, cleanReason, null, null);
        return view(target, "BAN");
    }

    public UserActionView reinstate(String adminUsername, String publicId) {
        User target = users.findByPublicId(publicId)
                .orElseThrow(() -> new IllegalArgumentException("User not found."));
        target.setIsBanned(false);
        target.setBannedUntil(null);
        users.save(target);
        audit(adminUsername, publicId, ModerationAction.Action.REINSTATE, null, null, null);
        return view(target, "REINSTATE");
    }

    private User requireModeratable(String adminUsername, String publicId) {
        User target = users.findByPublicId(publicId)
                .orElseThrow(() -> new IllegalArgumentException("User not found."));
        if (target.getUsername().equals(adminUsername))
            throw new IllegalArgumentException("You cannot suspend or ban your own account.");
        if (target.getRole() == Role.ADMIN)
            throw new IllegalArgumentException("Admin accounts cannot be suspended or banned here.");
        return target;
    }

    private String requireReason(String reason) {
        String clean = reason == null ? "" : reason.strip();
        if (clean.isEmpty() || clean.length() > 500)
            throw new IllegalArgumentException("A reason of 1 to 500 characters is required.");
        return clean;
    }

    /** Bumping tokenVersion revokes outstanding JWTs and linked guest sessions. */
    private void invalidateSessions(User target) {
        target.setTokenVersion((target.getTokenVersion() == null ? 0 : target.getTokenVersion()) + 1);
    }

    private void audit(String adminUsername, String targetPublicId, ModerationAction.Action action,
                       String reason, Long reportId, LocalDateTime expiresAt) {
        ModerationAction row = new ModerationAction();
        row.setAdminUsername(adminUsername);
        row.setTargetPublicId(targetPublicId);
        row.setAction(action);
        row.setReason(reason);
        row.setReportId(reportId);
        row.setExpiresAt(expiresAt);
        actions.save(row);
    }

    private String targetPublicId(ChatReport report) {
        return ReportView.from(report).targetPublicId();
    }

    private UserActionView view(User target, String action) {
        return new UserActionView(target.getPublicId(), action,
                target.isCurrentlyBanned(), target.getBannedUntil());
    }
}
