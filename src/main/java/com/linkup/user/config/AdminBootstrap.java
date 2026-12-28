package com.linkup.user.config;

import com.linkup.user.repository.UserRepository;
import com.linkup.user.utils.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Locale;

/**
 * Promotes already-registered accounts listed in LINKUP_ADMIN_EMAILS
 * (comma-separated) to ADMIN at startup. Registration always creates USER;
 * set the env var to the operator's own email, restart, then sign in again.
 * Removing an email does not demote an existing admin.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {
    private static final Logger logger = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final String adminEmails;

    public AdminBootstrap(UserRepository users,
                          @Value("${LINKUP_ADMIN_EMAILS:}") String adminEmails) {
        this.users = users;
        this.adminEmails = adminEmails == null ? "" : adminEmails;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Arrays.stream(adminEmails.split(","))
                .map(email -> email.strip().toLowerCase(Locale.ROOT))
                .filter(email -> !email.isBlank())
                .distinct()
                .forEach(email -> users.findByEmailIgnoreCase(email).ifPresentOrElse(user -> {
                    if (user.getRole() != Role.ADMIN) {
                        user.setRole(Role.ADMIN);
                        users.save(user);
                        logger.info("Promoted configured account to ADMIN: {}", user.getUsername());
                    }
                }, () -> logger.warn("LINKUP_ADMIN_EMAILS entry has no registered account yet; "
                        + "register first, then restart.")));
    }
}
