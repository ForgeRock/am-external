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

import static org.assertj.core.api.Assertions.assertThat;
import static org.forgerock.json.JsonValue.field;
import static org.forgerock.json.JsonValue.json;
import static org.forgerock.json.JsonValue.object;
import static org.forgerock.openam.auth.node.api.SharedStateConstants.ONE_TIME_PASSWORD;
import static org.forgerock.openam.auth.node.api.SharedStateConstants.PASSWORD;
import static org.forgerock.openam.auth.node.api.SharedStateConstants.REALM;
import static org.forgerock.openam.auth.node.api.SharedStateConstants.USERNAME;
import static org.forgerock.openam.auth.nodes.TreeContextFactory.TEST_UNIVERSAL_ID;
import static org.forgerock.openam.auth.nodes.TreeContextFactory.newTreeContext;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;

import org.forgerock.am.identity.application.LegacyIdentityService;
import org.forgerock.json.JsonValue;
import org.forgerock.openam.auth.node.api.Action;
import org.forgerock.openam.auth.node.api.NodeProcessException;
import org.forgerock.openam.core.CoreWrapper;
import org.forgerock.openam.core.realms.Realm;
import org.forgerock.openam.ldap.ConnectionFactoryAuditWrapperFactory;
import org.forgerock.openam.ldap.LDAPAuthUtils;
import org.forgerock.openam.ldap.LDAPUtilException;
import org.forgerock.openam.secrets.Secrets;
import org.forgerock.openam.sm.ServiceConfigManagerFactory;
import org.forgerock.opendj.ldap.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.sun.identity.authentication.service.AMAccountLockoutTrees;
import com.sun.identity.idm.common.IdRepoUtilityService;

/**
 * Unit tests for {@link IdentityStoreDecisionNodeV2}.
 */
@ExtendWith(MockitoExtension.class)
public class IdentityStoreDecisionNodeV2Test {

    private static final String TEST_REALM = "testRealm";
    private static final String TEST_USERNAME = "testUsername";
    private static final String TEST_PASSWORD = "password";
    private static final String TEST_ONE_TIME_PASSWORD = "978413";

    @Mock
    private ServiceConfigManagerFactory configManagerFactory;
    @Mock
    private CoreWrapper coreWrapper;
    @Mock
    private LegacyIdentityService identityService;
    @Mock
    private IdentityStoreDecisionNodeV2.Config serviceConfig;
    @Mock
    private LdapDecisionNodeV2.Config ldapConfig;
    @Mock
    private LDAPAuthUtils ldapAuthUtils;
    @Mock
    private IdRepoUtilityService idRepoUtilityService;
    @Mock
    private Realm realm;
    @Mock
    private Secrets secrets;
    @Mock
    private ConnectionFactoryAuditWrapperFactory connectionFactoryAuditWrapperFactory;
    @Mock
    private AMAccountLockoutTrees.Factory accountLockoutTreesFactory;

    private JsonValue sharedState;
    private JsonValue secureState;
    private IdentityStoreDecisionNodeV2 identityStoreDecisionNode;

    @BeforeEach
    void setUp() throws NodeProcessException, LDAPUtilException {
        given(serviceConfig.getConfig(configManagerFactory, idRepoUtilityService)).willReturn(ldapConfig);
        given(ldapConfig.searchScope()).willReturn(LdapDecisionNode.SearchScope.OBJECT);
        given(ldapConfig.heartbeatTimeUnit()).willReturn(LdapDecisionNode.HeartbeatTimeUnit.SECONDS);
        given(coreWrapper.getLDAPAuthUtils(anySet(), anySet(), anyBoolean(), any(), anyString(), any()))
                .willReturn(ldapAuthUtils);

        sharedState = json(object(
                field(USERNAME, TEST_USERNAME),
                field(PASSWORD, TEST_PASSWORD),
                field(REALM, TEST_REALM)
        ));

        secureState = json(object(field(ONE_TIME_PASSWORD, TEST_ONE_TIME_PASSWORD)));
        identityStoreDecisionNode = new IdentityStoreDecisionNodeV2(serviceConfig, realm, configManagerFactory,
                coreWrapper, identityService, idRepoUtilityService, secrets, connectionFactoryAuditWrapperFactory,
                accountLockoutTreesFactory);
    }

    @Test
    void shouldUpdateUsernameOnCredentialsFailureWhenUseUniversalIdForUsernameTrue()
            throws LDAPUtilException, NodeProcessException {
        // Given
        doThrow(new LDAPUtilException("Invalid Credentials", ResultCode.INVALID_CREDENTIALS))
                .when(ldapAuthUtils).authenticateUser(any(), any(), any());
        given(ldapAuthUtils.getUserId()).willReturn(TEST_UNIVERSAL_ID);
        given(serviceConfig.useUniversalIdForUsername()).willReturn(true);

        // When
        Action action = identityStoreDecisionNode.process(newTreeContext(sharedState, secureState));

        // Then
        assertThat(action.sharedState.get(USERNAME).asString()).isEqualTo(TEST_UNIVERSAL_ID);
    }

    @Test
    void shouldNotUpdateUsernameOnCredentialsFailureWhenUseUniversalIdForUsernameFalse()
            throws LDAPUtilException, NodeProcessException {
        // Given
        doThrow(new LDAPUtilException("Invalid Credentials", ResultCode.INVALID_CREDENTIALS))
                .when(ldapAuthUtils).authenticateUser(any(), any(), any());
        given(ldapAuthUtils.getUserId()).willReturn(TEST_UNIVERSAL_ID);
        given(serviceConfig.useUniversalIdForUsername()).willReturn(false);

        // When
        Action action = identityStoreDecisionNode.process(newTreeContext(sharedState, secureState));

        // Then
        assertThat(action.sharedState.get(USERNAME).asString()).isEqualTo(TEST_USERNAME);
    }
}
