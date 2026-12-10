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
 * Copyright 2022-2026 Ping Identity Corporation.
 */

package org.forgerock.openam.auth.nodes.oath;

import static org.assertj.core.api.Assertions.assertThat;
import static org.forgerock.json.JsonValue.field;
import static org.forgerock.json.JsonValue.json;
import static org.forgerock.json.JsonValue.object;
import static org.forgerock.openam.auth.node.api.SharedStateConstants.REALM;
import static org.forgerock.openam.auth.node.api.SharedStateConstants.USERNAME;
import static org.forgerock.openam.auth.nodes.mfa.AbstractMultiFactorNode.FAILURE_OUTCOME_ID;
import static org.forgerock.openam.auth.nodes.mfa.AbstractMultiFactorNode.SUCCESS_OUTCOME_ID;
import static org.forgerock.openam.auth.nodes.mfa.MultiFactorConstants.RECOVERY_CODE_DEVICE_NAME;
import static org.forgerock.openam.auth.nodes.mfa.MultiFactorConstants.RECOVERY_CODE_KEY;
import static org.forgerock.openam.auth.nodes.oath.OathNodeConstants.OATH_DEVICE_PROFILE_KEY;
import static org.forgerock.openam.auth.nodes.oath.OathNodeConstants.OATH_ENABLE_RECOVERY_CODE_KEY;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.Arrays;

import org.forgerock.json.JsonValue;
import org.forgerock.openam.auth.node.api.Action;
import org.forgerock.openam.auth.node.api.NodeProcessException;
import org.forgerock.openam.auth.node.api.NodeUserIdentityProvider;
import org.forgerock.openam.auth.node.api.TreeContext;
import org.forgerock.openam.auth.nodes.mfa.MultiFactorNodeDelegate;
import org.forgerock.openam.core.realms.Realm;
import org.forgerock.openam.core.rest.devices.DeviceJsonUtils;
import org.forgerock.openam.core.rest.devices.DevicePersistenceException;
import org.forgerock.openam.core.rest.devices.oath.OathDeviceSettings;
import org.forgerock.openam.core.rest.devices.oath.UserOathDeviceProfileManager;
import org.forgerock.openam.core.rest.devices.services.AuthenticatorDeviceServiceFactory;
import org.forgerock.openam.utils.CodeException;
import org.forgerock.openam.utils.RecoveryCodeGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;

import com.sun.identity.idm.AMIdentity;

@MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
public class OathDeviceStorageNodeTest {

    @Mock
    private Realm realm;
    @Mock
    private OathDeviceProfileHelper mockDeviceProfileHelper;
    @Mock
    private AMIdentity userIdentity;

    private OathDeviceStorageNode node;
    @Mock
    private NodeUserIdentityProvider identityProvider;
    @Mock
    UserOathDeviceProfileManager profileManager;
    @Mock
    RecoveryCodeGenerator recoveryCodeGenerator;

    @Test
    void processReturnFailureOutcomeIfDeviceDataNotPresentInSharedState() throws Exception {
        // Given
        JsonValue sharedState = json(object());
        JsonValue transientState = json(object());

        initNode();

        // When
        Action result = node.process(getContext(sharedState, transientState));

        // Then
        assertThat(result.outcome).isEqualTo(FAILURE_OUTCOME_ID);
    }

    @Test
    void processSaveDeviceReturnSuccessOutcomeAndRecoveryCodes()
            throws NodeProcessException {
        // Given
        initNode();

        given(mockDeviceProfileHelper.getDeviceProfileFromSharedState(any(), any()))
                .willReturn(getDeviceSettings());
        given(mockDeviceProfileHelper.saveDeviceSettings(any(), any(), any(), eq(true)))
                .willReturn(Arrays.asList("z0WKEw0Wc8", "Ios4LnA2Qn"));
        doReturn(mock(AMIdentity.class)).when(node).getIdentity(any());
        doNothing().when(node).setUserToNotSkippable(any(), anyString());

        // When
        Action result = node.process(
                getContext(getOathDeviceProfileFromSharedState(true))
        );

        // Then
        assertThat(result.outcome).isEqualTo(SUCCESS_OUTCOME_ID);
        assertThat(result.sharedState).isNull();
        assertThat(result.transientState.get(RECOVERY_CODE_KEY).asList())
                .containsExactlyInAnyOrder("z0WKEw0Wc8", "Ios4LnA2Qn");
        assertThat(result.transientState.get(RECOVERY_CODE_DEVICE_NAME).asString())
                .isEqualTo("Oath Device");
    }

    @Test
    void recoveryCodesAddedToSharedStateObjectOnSave()
            throws NodeProcessException, IOException, DevicePersistenceException, CodeException {
        // Given
        DeviceJsonUtils<OathDeviceSettings> deviceJsonUtils = new DeviceJsonUtils<>(OathDeviceSettings.class);
        OathDeviceSettings deviceSettings = getDeviceSettings();
        when(realm.asPath()).thenReturn("root");
        given(recoveryCodeGenerator.generateCodes(anyInt(), any(), eq(false)))
                .willReturn(Arrays.asList("z0WKEw0Wc8", "Ios4LnA2Qn"));
        OathDeviceProfileHelper helper = new OathDeviceProfileHelper(
                realm, deviceJsonUtils, profileManager, recoveryCodeGenerator);
        doNothing().when(profileManager).saveDeviceProfile(anyString(), anyString(), any());

        initNode(helper);

        TreeContext context = getContext(getOathDeviceProfileFromSharedState(true));
        context.sharedState.put(OATH_DEVICE_PROFILE_KEY, helper.encodeDeviceSettings(deviceSettings));

        doReturn(userIdentity).when(node).getIdentity(any());
        when(userIdentity.getName()).thenReturn("rod");
        doNothing().when(node).setUserToNotSkippable(any(), anyString());

        // When
        Action result = node.process(context);

        // Then
        assertThat(result.outcome).isEqualTo(SUCCESS_OUTCOME_ID);
        assertThat(result.sharedState).isNull();
        assertThat(result.transientState.get(RECOVERY_CODE_KEY).asList())
                .containsExactlyInAnyOrder("z0WKEw0Wc8", "Ios4LnA2Qn");
        assertThat(result.transientState.get(RECOVERY_CODE_DEVICE_NAME).asString())
                .isEqualTo("Oath Device");
        OathDeviceSettings storedSettings = helper.getDeviceProfileFromSharedState(
                context, OATH_DEVICE_PROFILE_KEY);
        assertThat(storedSettings).isNotNull();
        assertThat(storedSettings.getRecoveryCodes()).hasSize(2);
        assertThat(storedSettings.getRecoveryCodes()).allMatch(code -> !code.isEmpty());
    }

    @Test
    void existingRecoveryCodesAreReusedOnDeferredSave()
            throws NodeProcessException, IOException, DevicePersistenceException {
        // Given
        DeviceJsonUtils<OathDeviceSettings> deviceJsonUtils = new DeviceJsonUtils<>(OathDeviceSettings.class);
        OathDeviceSettings deviceSettings = getDeviceSettings();
        deviceSettings.setRecoveryCodes(Arrays.asList("existingCode1", "existingCode2"));
        when(realm.asPath()).thenReturn("root");
        OathDeviceProfileHelper helper = new OathDeviceProfileHelper(
                realm, deviceJsonUtils, profileManager, recoveryCodeGenerator);
        doNothing().when(profileManager).saveDeviceProfile(anyString(), anyString(), any());

        initNode(helper);

        TreeContext context = getContext(getOathDeviceProfileFromSharedState(true));
        context.sharedState.put(OATH_DEVICE_PROFILE_KEY, helper.encodeDeviceSettings(deviceSettings));

        doReturn(userIdentity).when(node).getIdentity(any());
        when(userIdentity.getName()).thenReturn("rod");
        doNothing().when(node).setUserToNotSkippable(any(), anyString());

        // When
        Action result = node.process(context);

        // Then
        assertThat(result.outcome).isEqualTo(SUCCESS_OUTCOME_ID);
        assertThat(result.transientState).isNull();
        OathDeviceSettings storedSettings = helper.getDeviceProfileFromSharedState(
                context, OATH_DEVICE_PROFILE_KEY);
        assertThat(storedSettings.getRecoveryCodes()).hasSize(2);
        assertThat(storedSettings.getRecoveryCodes()).allMatch(code -> !code.isEmpty());
        verifyNoInteractions(recoveryCodeGenerator);
    }

    @Test
    void processSuccessfulRegistrationWhenRecoveryCodesDisabled()
            throws NodeProcessException {
        // Given
        initNode();

        when(mockDeviceProfileHelper.isDeviceSettingsStored(any())).thenReturn(false);
        given(mockDeviceProfileHelper.getDeviceProfileFromSharedState(any(), any()))
                .willReturn(getDeviceSettings());
        given(mockDeviceProfileHelper.saveDeviceSettings(any(), any(), any(), eq(true)))
                .willReturn(Arrays.asList("z0WKEw0Wc8", "Ios4LnA2Qn"));
        doReturn(mock(AMIdentity.class)).when(node).getIdentity(any());
        doNothing().when(node).setUserToNotSkippable(any(), anyString());

        // When
        Action result = node.process(
                getContext(getOathDeviceProfileFromSharedState(false))
        );

        // Then
        assertThat(result.outcome).isEqualTo(SUCCESS_OUTCOME_ID);
        assertThat(result.sharedState).isNull();
        assertThat(result.transientState).isNull();
    }

    private JsonValue getOathDeviceProfileFromSharedState(boolean recoveryCode) {
        return json(
                object(
                        field(USERNAME, "rod"),
                        field(REALM, "root"),
                        field(OATH_DEVICE_PROFILE_KEY, "ekd1j5Rr2A8DDeg3ekwZVD06bVJCpAHoR9ab="),
                        field(OATH_ENABLE_RECOVERY_CODE_KEY, recoveryCode)
                )
        );
    }

    private OathDeviceSettings getDeviceSettings() {
        OathDeviceSettings settings = new OathDeviceSettings();

        settings.setSharedSecret("olVsCC00XtifveplR0fI7ZeE3r0i3ei+lERaPESSoPg=");
        settings.setDeviceName("Oath Device");

        return settings;
    }

    private TreeContext getContext(JsonValue sharedState) {
        return TreeContext.builder()
                .sharedState(sharedState)
                .build();
    }

    private TreeContext getContext(JsonValue sharedState, JsonValue transientState) {
        return TreeContext.builder()
                .sharedState(sharedState)
                .transientState(transientState)
                .build();
    }

    private void initNode(OathDeviceProfileHelper helper) {
        node = spy(
                new OathDeviceStorageNode(
                        realm,
                        helper,
                        new MultiFactorNodeDelegate(mock(AuthenticatorDeviceServiceFactory.class)),
                        identityProvider
                )
        );
    }

    private void initNode() {
        initNode(mockDeviceProfileHelper);
    }

}
