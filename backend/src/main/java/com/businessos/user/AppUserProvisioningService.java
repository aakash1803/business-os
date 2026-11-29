package com.businessos.user;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * Resolves and provisions local {@link AppUser} records from trusted Cognito OIDC claims.
 */
@Service
@Profile("!test")
public class AppUserProvisioningService {

    private final AppUserRepository appUserRepository;
    private final TransactionTemplate requiresNewWriteTx;
    private final TransactionTemplate requiresNewReadTx;

    public AppUserProvisioningService(
            AppUserRepository appUserRepository,
            PlatformTransactionManager transactionManager) {
        this.appUserRepository = appUserRepository;

        this.requiresNewWriteTx = new TransactionTemplate(transactionManager);
        this.requiresNewWriteTx.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        this.requiresNewReadTx = new TransactionTemplate(transactionManager);
        this.requiresNewReadTx.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNewReadTx.setReadOnly(true);
    }

    public AppUser findOrProvisionUser(String cognitoSub, String email, String name) {
        if (!StringUtils.hasText(cognitoSub)) {
            throw new IllegalArgumentException("Cognito subject must not be blank");
        }
        if (!StringUtils.hasText(email)) {
            throw new IllegalArgumentException("Email must not be blank");
        }

        return appUserRepository.findByCognitoSub(cognitoSub)
                .orElseGet(() -> provisionNewUser(cognitoSub, email, name));
    }

    private AppUser provisionNewUser(String cognitoSub, String email, String name) {
        try {
            return requiresNewWriteTx.execute(status -> {
                AppUser newUser = new AppUser(cognitoSub, email, name, AppUserStatus.ACTIVE);
                return appUserRepository.saveAndFlush(newUser);
            });
        } catch (DataIntegrityViolationException ex) {
            return requiresNewReadTx.execute(status ->
                    appUserRepository.findByCognitoSub(cognitoSub).orElseThrow(() -> ex));
        }
    }
}
