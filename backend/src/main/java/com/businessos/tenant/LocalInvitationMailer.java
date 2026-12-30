package com.businessos.tenant;

import com.businessos.config.AuthProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Stands in for the invitation email on a developer's machine by logging the link. Never active
 * elsewhere, as the link is a secret.
 */
@Component
@Profile("local & !test")
class LocalInvitationMailer {

    private static final Logger log = LoggerFactory.getLogger(LocalInvitationMailer.class);

    private final AuthProperties authProperties;

    LocalInvitationMailer(AuthProperties authProperties) {
        this.authProperties = authProperties;
    }

    @TransactionalEventListener
    void onInvitation(InvitationCreated event) {
        String base = authProperties.frontendUrl().replaceAll("/+$", "");
        log.info("Invitation for {}: {}/invitations/accept#token={}",
                event.email(), base, event.rawToken());
    }
}
