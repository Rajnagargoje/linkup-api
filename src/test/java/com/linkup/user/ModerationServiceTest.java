package com.linkup.user;

import com.linkup.user.config.AdminBootstrap;
import com.linkup.user.entity.ChatReport;
import com.linkup.user.entity.ModerationAction;
import com.linkup.user.entity.User;
import com.linkup.user.notification.NotificationService;
import com.linkup.user.repository.ChatReportRepository;
import com.linkup.user.repository.ModerationActionRepository;
import com.linkup.user.repository.UserRepository;
import com.linkup.user.service.ModerationService;
import com.linkup.user.service.impl.UserPrinciples;
import com.linkup.user.utils.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModerationServiceTest {
    ChatReportRepository reports;
    UserRepository users;
    ModerationActionRepository actions;
    NotificationService notifications;
    ModerationService service;
    User target;

    @BeforeEach void setup() {
        reports = mock(ChatReportRepository.class);
        users = mock(UserRepository.class);
        actions = mock(ModerationActionRepository.class);
        notifications = mock(NotificationService.class);
        service = new ModerationService(reports, users, actions, notifications);
        target = new User();
        target.setPublicId("target-id");
        target.setUsername("target");
        target.setPassword("unused");
        target.setRole(Role.USER);
        target.setIsActive(true);
        target.setIsBanned(false);
        target.setIsDeleted(false);
        target.setTokenVersion(3);
        when(users.findByPublicId("target-id")).thenReturn(Optional.of(target));
    }

    @Test void suspendBanReinstateWriteAuditAndRevokeSessions() {
        var suspended = service.suspend("admin", "target-id", "harassment", 7);
        assertTrue(suspended.banned());
        assertTrue(suspended.bannedUntil().isAfter(LocalDateTime.now().plusDays(6)));
        assertEquals(4, target.getTokenVersion());
        assertFalse(new UserPrinciples(target).isEnabled());

        var banned = service.ban("admin", "target-id", "repeat abuse");
        assertTrue(banned.banned());
        assertNull(banned.bannedUntil());
        assertEquals(5, target.getTokenVersion());

        var reinstated = service.reinstate("admin", "target-id");
        assertFalse(reinstated.banned());
        assertNull(target.getBannedUntil());
        assertTrue(new UserPrinciples(target).isEnabled());

        var captor = ArgumentCaptor.forClass(ModerationAction.class);
        verify(actions, times(3)).save(captor.capture());
        assertEquals(ModerationAction.Action.SUSPEND, captor.getAllValues().get(0).getAction());
        assertEquals("harassment", captor.getAllValues().get(0).getReason());
        assertEquals(ModerationAction.Action.BAN, captor.getAllValues().get(1).getAction());
        assertEquals(ModerationAction.Action.REINSTATE, captor.getAllValues().get(2).getAction());
    }

    @Test void expiredSuspensionNoLongerBlocksLogin() {
        target.setIsBanned(true);
        target.setBannedUntil(LocalDateTime.now().minusMinutes(1));
        assertFalse(target.isCurrentlyBanned());
        assertTrue(new UserPrinciples(target).isEnabled());
    }

    @Test void suspendAndBanRequireReasonAndProtectAdmins() {
        assertThrows(IllegalArgumentException.class,
                () -> service.suspend("admin", "target-id", " ", 7));
        assertThrows(IllegalArgumentException.class,
                () -> service.ban("admin", "target-id", null));
        assertThrows(IllegalArgumentException.class,
                () -> service.suspend("target", "target-id", "self", 7));
        target.setRole(Role.ADMIN);
        assertThrows(IllegalArgumentException.class,
                () -> service.ban("admin", "target-id", "nope"));
        verify(actions, never()).save(any());
    }

    @Test void reviewMarksReportAuditsAndNotifiesReporter() {
        var report = new ChatReport();
        report.setId(9L);
        report.setReporter("u:reporter-id");
        report.setTarget("u:target-id");
        report.setMatchId("match");
        report.setReason("abuse");
        var reporter = new User();
        reporter.setPublicId("reporter-id");
        reporter.setUsername("reporter");
        when(reports.findById(9L)).thenReturn(Optional.of(report));
        when(users.findByPublicId("reporter-id")).thenReturn(Optional.of(reporter));

        var view = service.reviewReport("admin", 9L);
        assertTrue(view.reviewed());
        assertEquals("target-id", view.targetPublicId());
        verify(reports).save(report);
        verify(notifications).create(eq(reporter), isNull(), any(), eq(9L), isNull(),
                anyString(), anyString(), eq(false));
        var captor = ArgumentCaptor.forClass(ModerationAction.class);
        verify(actions).save(captor.capture());
        assertEquals(ModerationAction.Action.REVIEW_REPORT, captor.getValue().getAction());
        assertEquals(9L, captor.getValue().getReportId());
    }

    @Test void adminBootstrapPromotesOnlyConfiguredExistingAccounts() {
        var operator = new User();
        operator.setUsername("operator");
        operator.setEmail("operator@example.test");
        operator.setRole(Role.USER);
        when(users.findByEmailIgnoreCase("operator@example.test")).thenReturn(Optional.of(operator));
        when(users.findByEmailIgnoreCase("missing@example.test")).thenReturn(Optional.empty());

        new AdminBootstrap(users, " Operator@Example.Test, missing@example.test ").run(null);

        assertEquals(Role.ADMIN, operator.getRole());
        verify(users).save(operator);
    }
}
