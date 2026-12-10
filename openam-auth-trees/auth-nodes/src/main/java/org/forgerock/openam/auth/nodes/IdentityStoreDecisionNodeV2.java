/*
 * The contents of this file are subject to the terms of the Common Development and
 * Distribution License (the License). You may not use this file except in compliance with the
 * License.
 *
 * You can obtain a copy of the License at legal/CDDLv1.0.txt. See the License for the
 * specific language governing permission and limitations under the License.
 *
 * When distributing Covered Software, include this CDDL Header Notice in each file and include
 * the License file at legal/CDDLv1.0.txt. If applicable, add the following below the CDDL
 * Header, with the fields enclosed by brackets [] replaced by your own identifying
 * information: "Portions copyright [year] [name of copyright owner]".
 *
 * Copyright 2026 Ping Identity Corporation.
 */
package org.forgerock.openam.auth.nodes;

import jakarta.inject.Inject;

import org.forgerock.openam.auth.node.api.Node;
import org.forgerock.openam.auth.node.api.NodeProcessException;
import org.forgerock.openam.core.CoreWrapper;
import org.forgerock.am.identity.application.LegacyIdentityService;
import org.forgerock.openam.core.realms.Realm;
import org.forgerock.openam.ldap.ConnectionFactoryAuditWrapper;
import org.forgerock.openam.ldap.ConnectionFactoryAuditWrapperFactory;
import org.forgerock.openam.secrets.Secrets;
import org.forgerock.openam.shared.secrets.Labels;
import org.forgerock.openam.sm.ServiceConfigManagerFactory;

import com.google.inject.assistedinject.Assisted;
import com.iplanet.sso.SSOException;
import com.sun.identity.authentication.service.AMAccountLockoutTrees;
import com.sun.identity.idm.IdConstants;
import com.sun.identity.idm.common.IdRepoUtilityService;
import com.sun.identity.sm.SMSException;
import com.sun.identity.sm.ServiceConfigManager;

/**
 * A node that decides if the username and password exist in the LDAP database.
 * Expects 'username' and 'password' fields to be present in the shared state.
 * The node reads its configuration from the existing OpenDJ Identity Store.
 * <p>
 * V2 uses LdapDecisionNodeV2.
 */
@Node.Metadata(outcomeProvider = LdapDecisionNode.LdapOutcomeProvider.class,
        configClass = IdentityStoreDecisionNodeV2.Config.class,
        tags = {"basic authn", "basic authentication"})
@Node.VersionMetadata(name = "IdentityStoreDecisionNode", version = 2)
public class IdentityStoreDecisionNodeV2 extends LdapDecisionNodeV2 {

    private final Config config;

    /**
     * The interface Config.
     */
    public interface Config extends IdentityStoreDecisionNode.Config {

        /**
         * It returns LdapConfig class which implements LdapDecisionNodeV2.Config interface.
         *
         * @param configManagerFactory the ServiceConfigManagerFactory.
         * @param idRepoUtilityService the IdRepo utilities.
         * @return the LdapDecisionNodeV2 Config.
         * @throws NodeProcessException When Identity Store configuration cannot be read from the database.
         */
        @Override
        default LdapDecisionNodeV2.Config getConfig(ServiceConfigManagerFactory configManagerFactory,
                                                    IdRepoUtilityService idRepoUtilityService)
                throws NodeProcessException {
            try {
                ServiceConfigManager configManager = configManagerFactory.create(IdConstants.REPO_SERVICE, "1.0");
                return new LdapConfig(configManager, minimumPasswordLength(), mixedCaseForPasswordChangeMessages(),
                        idRepoUtilityService);
            } catch (SMSException | SSOException e) {
                throw new NodeProcessException("Failed to get IdRepo configuration", e);
            }
        }
    }

    /**
     * Constructs a new {@link IdentityStoreDecisionNodeV2}.
     *
     * @param config                               provides the settings for initialising an
     *                                             {@link IdentityStoreDecisionNodeV2}.
     * @param realm                                The realm.
     * @param configManagerFactory                 A ServiceConfigManagerFactory instance.
     * @param coreWrapper                          A core wrapper instance.
     * @param identityService                      An IdentityService instance.
     * @param idRepoUtilityService                 the IdRepo utilities.
     * @param secrets                              A Secrets instance.
     * @param connectionFactoryAuditWrapperFactory A factory for creating {@link ConnectionFactoryAuditWrapper}.
     * @param accountLockoutTreesFactory            A factory for creating {@link AMAccountLockoutTrees}.
     * @throws NodeProcessException if there is a problem during construction.
     */
    @Inject
    public IdentityStoreDecisionNodeV2(@Assisted Config config, @Assisted Realm realm,
                                     ServiceConfigManagerFactory configManagerFactory, CoreWrapper coreWrapper,
                                     LegacyIdentityService identityService, IdRepoUtilityService idRepoUtilityService,
                                     Secrets secrets,
                                     ConnectionFactoryAuditWrapperFactory connectionFactoryAuditWrapperFactory,
                                     AMAccountLockoutTrees.Factory accountLockoutTreesFactory)
            throws NodeProcessException {
        super(config.getConfig(configManagerFactory, idRepoUtilityService), realm, coreWrapper, identityService,
                secrets, connectionFactoryAuditWrapperFactory, accountLockoutTreesFactory);
        this.config = config;
    }

    @Override
    protected boolean isUsernameRepresentedByUniversalId() {
        return config.useUniversalIdForUsername();
    }

    private static final class LdapConfig extends IdentityStoreDecisionNode.LdapConfig
            implements LdapDecisionNodeV2.Config {

        private LdapConfig(ServiceConfigManager configManager, int minimumPasswordLength,
                           boolean mixedCaseForPasswordChangeMessages,
                           IdRepoUtilityService idRepoUtilityService) {
            super(configManager, minimumPasswordLength, mixedCaseForPasswordChangeMessages, idRepoUtilityService);
        }
    }

    @Override
    protected String getMtlsSecretIdTemplate() {
        return Labels.MTLS_IDENTITY_REPO;
    }
}
