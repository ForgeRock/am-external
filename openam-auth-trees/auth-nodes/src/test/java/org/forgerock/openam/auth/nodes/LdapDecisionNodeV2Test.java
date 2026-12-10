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

import static com.sun.identity.idm.IdType.USER;
import static org.forgerock.json.JsonValue.field;
import static org.forgerock.json.JsonValue.json;
import static org.forgerock.json.JsonValue.object;
import static org.forgerock.json.test.assertj.AssertJJsonValueAssert.assertThat;
import static org.forgerock.openam.auth.node.api.SharedStateConstants.PASSWORD;
import static org.forgerock.openam.auth.node.api.SharedStateConstants.REALM;
import static org.forgerock.openam.auth.node.api.SharedStateConstants.USERNAME;
import static org.forgerock.openam.auth.nodes.LdapDecisionNode.HeartbeatTimeUnit.MINUTES;
import static org.forgerock.openam.auth.nodes.LdapDecisionNode.SearchScope.SUBTREE;
import static org.forgerock.openam.auth.nodes.TreeContextFactory.TEST_UNIVERSAL_ID;
import static org.forgerock.openam.ldap.ModuleState.SUCCESS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.verify;

import org.forgerock.am.identity.application.LegacyIdentityService;
import org.forgerock.json.JsonValue;
import org.forgerock.openam.auth.node.api.Action;
import org.forgerock.openam.auth.node.api.TreeContext;
import org.forgerock.openam.core.CoreWrapper;
import org.forgerock.openam.core.realms.Realm;
import org.forgerock.openam.ldap.ConnectionFactoryAuditWrapperFactory;
import org.forgerock.openam.ldap.LDAPAuthUtils;
import org.forgerock.openam.ldap.LDAPUtilException;
import org.forgerock.openam.secrets.Secrets;
import org.forgerock.openam.test.extensions.LoggerExtension;
import org.forgerock.opendj.ldap.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.sun.identity.authentication.service.AMAccountLockoutTrees;

/**
 * Unit tests for {@link LdapDecisionNodeV2}.
 */
@ExtendWith(MockitoExtension.class)
public class LdapDecisionNodeV2Test {

    private static final String TEST_REALM = "testRealm";
    private static final String TEST_USERNAME = "testUsername";
    private static final String TEST_PASSWORD = "password";

    @RegisterExtension
    LoggerExtension loggerExtension = new LoggerExtension(LdapDecisionNodeV2.class);

    @Mock
    private LdapDecisionNodeV2.Config config;

    @Mock
    private CoreWrapper coreWrapper;

    @Mock
    private LegacyIdentityService identityService;

    @Mock
    private LDAPAuthUtils ldapAuthUtils;

    @Mock
    private Realm realm;

    @Mock
    private Secrets secrets;
    @Mock
    private ConnectionFactoryAuditWrapperFactory connectionFactoryAuditWrapperFactory;
    @Mock
    private AMAccountLockoutTrees.Factory accountLockoutTreesFactory;

    private JsonValue sharedState;
    private LdapDecisionNodeV2 ldapDecisionNode;

    @BeforeEach
    void setUp() throws Exception {
        given(config.searchScope()).willReturn(SUBTREE);
        given(config.heartbeatTimeUnit()).willReturn(MINUTES);
        given(coreWrapper.getLDAPAuthUtils(anySet(), anySet(),
                anyBoolean(), any(), anyString(), any())).willReturn(ldapAuthUtils);

        sharedState = json(object(
                field(USERNAME, TEST_USERNAME),
                field(PASSWORD, TEST_PASSWORD),
                field(REALM, TEST_REALM)
        ));

        ldapDecisionNode = new LdapDecisionNodeV2(config, realm, coreWrapper, identityService, secrets,
                connectionFactoryAuditWrapperFactory, accountLockoutTreesFactory);
    }

    @Test
    void shouldUpdateSharedStateWithCorrectUsernameOnCredentialsFailure() throws Exception {
        // Given
        doThrow(new LDAPUtilException("Invalid Credentials", ResultCode.INVALID_CREDENTIALS))
                .when(ldapAuthUtils).authenticateUser(any(), any(), eq(accountLockoutTreesFactory));
        given(ldapAuthUtils.getUserId()).willReturn(TEST_UNIVERSAL_ID);

        // When
        Action result = ldapDecisionNode.process(getContext(sharedState));

        // Then
        verify(identityService, only()).getUniversalId(TEST_UNIVERSAL_ID, TEST_REALM, USER);
        assertThat(result.sharedState).isObject().contains(USERNAME, TEST_UNIVERSAL_ID);
    }

    @Test
    void shouldUpdateSharedStateWithCorrectUsernameOnSuccess() throws Exception {
        // Given
        given(ldapAuthUtils.getUserId()).willReturn(TEST_UNIVERSAL_ID);
        given(ldapAuthUtils.getState()).willReturn(SUCCESS);

        // When
        Action result = ldapDecisionNode.process(getContext(sharedState));

        // Then
        verify(identityService, only()).getUniversalId(TEST_UNIVERSAL_ID, TEST_REALM, USER);
        assertThat(result.sharedState).isObject().contains(USERNAME, TEST_UNIVERSAL_ID);
    }

    private TreeContext getContext(JsonValue sharedState) {
        return TreeContext.builder()
                .sharedState(sharedState)
                .build();
    }
}
