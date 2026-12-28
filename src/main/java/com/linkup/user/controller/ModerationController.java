package com.linkup.user.controller;

import com.linkup.user.service.ModerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

/**
 * Admin-only moderation API. SecurityConfig requires the ADMIN authority for
 * /api/moderation/**, so non-admin and anonymous callers never reach here.
 */
@RestController
@RequestMapping("/api/moderation")
@RequiredArgsConstructor
public class ModerationController {
    public record SuspendRequest(String reason, Integer days) {}
    public record BanRequest(String reason) {}

    private final ModerationService moderation;

    @GetMapping("/reports")
    public Page<ModerationService.ReportView> list(@RequestParam(defaultValue = "0") int page) {
        return moderation.listReports(page);
    }

    @PostMapping("/reports/{id}/review")
    public ModerationService.ReportView review(@PathVariable Long id, Principal principal) {
        return moderation.reviewReport(principal.getName(), id);
    }

    /** Legacy route kept for older admin clients. */
    @PatchMapping("/reports/{id}/reviewed")
    public ModerationService.ReportView reviewed(@PathVariable Long id, Principal principal) {
        return moderation.reviewReport(principal.getName(), id);
    }

    @PostMapping("/users/{publicId}/suspend")
    public ModerationService.UserActionView suspend(@PathVariable String publicId,
                                                     @RequestBody(required = false) SuspendRequest request,
                                                     Principal principal) {
        return moderation.suspend(principal.getName(), publicId,
                request == null ? null : request.reason(),
                request == null ? null : request.days());
    }

    @PostMapping("/users/{publicId}/ban")
    public ModerationService.UserActionView ban(@PathVariable String publicId,
                                                 @RequestBody(required = false) BanRequest request,
                                                 Principal principal) {
        return moderation.ban(principal.getName(), publicId,
                request == null ? null : request.reason());
    }

    @PostMapping("/users/{publicId}/reinstate")
    public ModerationService.UserActionView reinstate(@PathVariable String publicId,
                                                       Principal principal) {
        return moderation.reinstate(principal.getName(), publicId);
    }
}
