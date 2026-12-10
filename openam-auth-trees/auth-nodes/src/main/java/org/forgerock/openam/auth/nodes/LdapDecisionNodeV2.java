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

import static org.forgerock.openam.auth.node.api.SharedStateConstants.USERNAME;

import org.apache.commons.lang3.StringUtils;
import org.forgerock.am.identity.application.LegacyIdentityService;
import org.forgerock.json.JsonValue;
import org.forgerock.openam.auth.node.api.Node;
import org.forgerock.openam.core.CoreWrapper;
import org.forgerock.openam.core.realms.Realm;
import org.forgerock.openam.ldap.ConnectionFactoryAuditWrapper;
import org.forgerock.openam.ldap.ConnectionFactoryAuditWrapperFactory;
import org.forgerock.openam.secrets.Secrets;

import jakarta.inject.Inject;

import com.google.inject.assistedinject.Assisted;
import com.sun.identity.authentication.service.AMAccountLockoutTrees;

/**
 * A node that decides if the username and password exist in the LDAP database.
 * <p>
 * Expects 'username' and 'password' fields to be present in the shared state.
 * <p>
 * Ensures username is correctly added to the journey shared state when isUsernameRepresentedByUniversalId is enabled.
 */
@Node.Metadata(outcomeProvider = LdapDecisionNode.LdapOutcomeProvider.class,
        configClass = LdapDecisionNodeV2.Config.class,
        tags = {"basic authn", "basic authentication"},
        configValidator = LdapDecisionNode.ConfigValidator.class)
@Node.VersionMetadata(name = "LdapDecisionNode", version = 2)
public class LdapDecisionNodeV2 extends LdapDecisionNode {

    /**
     * The interface Config.
     */
    public interface Config extends LdapDecisionNode.Config {
    }

    /**
     * Constructs a new {@link LdapDecisionNodeV2} with the provided {@link Config}.
     *
     * @param config                               provides the settings for initialising an {@link LdapDecisionNodeV2}.
     * @param realm                                The current realm.
     * @param coreWrapper                          A core wrapper instance.
     * @param identityService                      An {@link LegacyIdentityService} instance.
     * @param secrets                              A Secrets instance.
     * @param connectionFactoryAuditWrapperFactory A factory for creating {@link ConnectionFactoryAuditWrapper}.
     * @param accountLockoutTreesFactory           A factory for creating {@link AMAccountLockoutTrees}.
     */
    @Inject
    public LdapDecisionNodeV2(@Assisted LdapDecisionNodeV2.Config config, @Assisted Realm realm,
                              CoreWrapper coreWrapper, LegacyIdentityService identityService, Secrets secrets,
                              ConnectionFactoryAuditWrapperFactory connectionFactoryAuditWrapperFactory,
                              AMAccountLockoutTrees.Factory accountLockoutTreesFactory) {
        super(config, realm, coreWrapper, identityService, secrets, connectionFactoryAuditWrapperFactory,
                accountLockoutTreesFactory);
    }

    /**
     * Resolves the username from the LDAP user identity, updating shared state if
     * {@link #isUsernameRepresentedByUniversalId()} is enabled.
     *
     * @param username the current username.
     * @param newState the current shared state.
     * @return the resolved username.
     */
    @Override
    protected String resolveUsername(String username, JsonValue newState) {
        username = getUserNameFromIdentity(ldapUtil.getUserId());
        if (StringUtils.isNotEmpty(username) && isUsernameRepresentedByUniversalId()) {
            newState.put(USERNAME, username);
        }
        return username;
    }
}
