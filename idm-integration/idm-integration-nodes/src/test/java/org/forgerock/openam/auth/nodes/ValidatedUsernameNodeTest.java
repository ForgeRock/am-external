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
 * Copyright 2019-2026 Ping Identity Corporation.
 */

package org.forgerock.openam.auth.nodes;

import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.forgerock.json.JsonValue.array;
import static org.forgerock.json.JsonValue.field;
import static org.forgerock.json.JsonValue.json;
import static org.forgerock.json.JsonValue.object;
import static org.forgerock.openam.integration.idm.IdmIntegrationService.DEFAULT_IDM_IDENTITY_ATTRIBUTE;
import static org.forgerock.openam.integration.idm.IdmIntegrationService.OBJECT_ATTRIBUTES;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.stream.Stream;

import javax.security.auth.callback.Callback;
import javax.security.auth.callback.NameCallback;

import org.forgerock.am.identity.application.ReservedUsernameValidator;
import org.forgerock.json.JsonValue;
import org.forgerock.openam.auth.node.api.Action;
import org.forgerock.openam.auth.node.api.ExternalRequestContext;
import org.forgerock.openam.auth.node.api.TreeContext;
import org.forgerock.openam.authentication.callbacks.ValidatedUsernameCallback;
import org.forgerock.openam.core.realms.Realm;
import org.forgerock.openam.integration.idm.IdmIntegrationService;
import org.forgerock.util.i18n.PreferredLocales;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

@ExtendWith(MockitoExtension.class)
public class ValidatedUsernameNodeTest {

    private static final ObjectMapper OBJECT_MAPPER;

    static {
        OBJECT_MAPPER =
                new ObjectMapper().configure(JsonParser.Feature.ALLOW_COMMENTS, true)
                        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                        .enable(SerializationFeature.INDENT_OUTPUT)
                        .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY);
    }

    @Mock
    private ValidatedUsernameNode.Config config;

    @Mock
    private Realm realm;

    @Mock
    private IdmIntegrationService idmIntegrationService;

    @Mock
    private ReservedUsernameValidator reservedUsernameValidator;

    @Mock
    private PreferredLocales preferredLocales;

    @InjectMocks
    private ValidatedUsernameNode node;


    @BeforeEach
    void before() throws Exception {
        when(config.validateInput()).thenReturn(false);
    }

    private static Stream<List<String>> autocompleteValuesProvider() {
        return Stream.of(
                List.of(),
                List.of("user1", "user2", "user3")
        );
    }

    @ParameterizedTest
    @MethodSource("autocompleteValuesProvider")
    void processWithoutCallbackShouldReturnCallback(List<String> autocompleteValues) throws Exception {
        // Given
        given(config.autocompleteValues()).willReturn(autocompleteValues);
        JsonValue sharedState = json(object(
                field(OBJECT_ATTRIBUTES, object(
                        field(DEFAULT_IDM_IDENTITY_ATTRIBUTE, "test")
                ))
        ));
        JsonValue transientState = json(object());
        ResourceBundle resourceBundle = mock(ResourceBundle.class);
        given(resourceBundle.getString("callback.username")).willReturn("User Name");
        given(preferredLocales.getBundleInPreferredLocale(any(), any())).willReturn(resourceBundle);

        // When
        Action action = node.process(getContext(emptyList(), sharedState, transientState));

        // Then
        assertThat(action.callbacks).hasSize(1);
        assertThat(action.callbacks.get(0)).isInstanceOf(AutoCompleteNameCallback.class);
        assertThat(((NameCallback) action.callbacks.get(0)).getPrompt()).isEqualTo("User Name");
        assertThat(((AutoCompleteNameCallback) action.callbacks.get(0))
                .getAutocompleteValues()).containsExactlyElementsOf(autocompleteValues);
        assertThat((Object) action.sharedState).isNull();
        assertThat((Object) action.transientState).isNull();
    }

    @ParameterizedTest
    @MethodSource("autocompleteValuesProvider")
    void processWithoutCallbackShouldReturnValidatedCallback(List<String> autocompleteValues) throws Exception {
        // Given
        when(config.usernameAttribute()).thenReturn(DEFAULT_IDM_IDENTITY_ATTRIBUTE);
        given(config.autocompleteValues()).willReturn(autocompleteValues);
        given(config.validateInput()).willReturn(true);
        JsonValue sharedState = json(object(
                field(OBJECT_ATTRIBUTES, object(
                        field(DEFAULT_IDM_IDENTITY_ATTRIBUTE, "test")
                ))
        ));
        JsonValue transientState = json(object());
        when(idmIntegrationService.getValidationRequirements(any(), any(), any()))
                .thenReturn(new JsonValue(OBJECT_MAPPER.readValue(ValidatedUsernameNodeTest.class.getResource(
                        "/ValidatedUsernameNode/idmPolicyRead.json"), Map.class)));
        when(idmIntegrationService.getSchema(any(), any(), any())).thenReturn(new JsonValue(OBJECT_MAPPER.readValue(
                ValidatedUsernameNodeTest.class.getResource("/ValidatedUsernameNode/idmSchema.json"), Map.class)));
        // When
        Action action = node.process(getContext(emptyList(), sharedState, transientState));

        // Then
        assertThat(action.callbacks).hasSize(1);
        assertThat(action.callbacks.get(0)).isInstanceOf(ValidatedUsernameCallback.class);
        assertThat(((ValidatedUsernameCallback) action.callbacks.get(0)).getPrompt()).isEqualTo("Username");
        assertThat(((ValidatedUsernameCallback) action.callbacks.get(0))
                .getAutocompleteValues()).containsExactlyElementsOf(autocompleteValues);
        assertThat((Object) action.sharedState).isNull();
        assertThat((Object) action.transientState).isNull();
    }

    @Test
    void processWithCallbackShouldStoreUsernameInState() throws Exception {
        // Given
        JsonValue sharedState = json(object(
                field(OBJECT_ATTRIBUTES, object(
                        field(DEFAULT_IDM_IDENTITY_ATTRIBUTE, "test")
                ))
        ));
        JsonValue transientState = json(object());
        ResourceBundle resourceBundle = mock(ResourceBundle.class);
        given(resourceBundle.getString("callback.username")).willReturn("Username");
        given(preferredLocales.getBundleInPreferredLocale(any(), any())).willReturn(resourceBundle);

        // When
        when(config.usernameAttribute()).thenReturn(DEFAULT_IDM_IDENTITY_ATTRIBUTE);
        when(idmIntegrationService.storeAttributeInState(any(), any(), any())).thenCallRealMethod();
        NameCallback callback = new NameCallback("Username");
        callback.setName("myuser");
        Action action = node.process(getContext(singletonList(callback), sharedState, transientState));

        // Then
        assertThat(action.callbacks).hasSize(0);
        assertThat(action.sharedState.isDefined("username")).isTrue();
        assertThat(action.sharedState.get("username").asString()).isEqualTo("myuser");
        assertThat(action.sharedState.isDefined(OBJECT_ATTRIBUTES)).isTrue();
        assertThat(action.sharedState.get(OBJECT_ATTRIBUTES).get(DEFAULT_IDM_IDENTITY_ATTRIBUTE).asString())
                .isEqualTo("myuser");
    }

    @Test
    void processWithReservedUsernameAndValidationDisabledShouldNotStoreAttribute() throws Exception {
        // Given
        JsonValue sharedState = json(object(
                field(OBJECT_ATTRIBUTES, object(
                        field(DEFAULT_IDM_IDENTITY_ATTRIBUTE, "test")
                ))
        ));
        JsonValue transientState = json(object());
        ResourceBundle resourceBundle = mock(ResourceBundle.class);
        given(resourceBundle.getString("callback.username")).willReturn("Username");
        given(preferredLocales.getBundleInPreferredLocale(any(), any())).willReturn(resourceBundle);
        when(reservedUsernameValidator.isReservedUsername("amadmin")).thenReturn(true);

        NameCallback callback = new NameCallback("Username");
        callback.setName("amadmin");
        Action action = node.process(getContext(singletonList(callback), sharedState, transientState));

        // Then
        assertThat(action.outcome).isEqualTo("outcome");
        assertThat(action.callbacks).hasSize(0);
        assertThat(action.sharedState.get("username").asString()).isEqualTo("amadmin");
        assertThat(action.sharedState.get(OBJECT_ATTRIBUTES).get(DEFAULT_IDM_IDENTITY_ATTRIBUTE).asString())
                .isEqualTo("test");
        verify(idmIntegrationService, never()).storeAttributeInState(any(), any(), any());
    }

    @Test
    void processWithReservedUsernameAndValidationEnabledShouldNotStoreAttribute() throws Exception {
        // Given
        JsonValue sharedState = json(object(
                field(OBJECT_ATTRIBUTES, object(
                        field(DEFAULT_IDM_IDENTITY_ATTRIBUTE, "test")
                ))
        ));
        JsonValue transientState = json(object());
        when(config.usernameAttribute()).thenReturn(DEFAULT_IDM_IDENTITY_ATTRIBUTE);
        given(config.validateInput()).willReturn(true);
        when(idmIntegrationService.getSchema(any(), any(), any())).thenReturn(new JsonValue(OBJECT_MAPPER.readValue(
                ValidatedUsernameNodeTest.class.getResource("/ValidatedUsernameNode/idmSchema.json"), Map.class)));
        when(idmIntegrationService.getValidationRequirements(any(), any(), any()))
                .thenReturn(new JsonValue(OBJECT_MAPPER.readValue(
                        ValidatedUsernameNodeTest.class.getResource("/ValidatedUsernameNode/idmPolicyRead.json"),
                        Map.class)));
        when(idmIntegrationService.validateInput(any(), any(), any(), any(), any(), any()))
                .thenReturn(json(object(field("result", true))));
        when(reservedUsernameValidator.isReservedUsername("amadmin")).thenReturn(true);

        ValidatedUsernameCallback callback = new ValidatedUsernameCallback("Username", json(array()), false, List.of());
        callback.setUsername("amadmin");
        Action action = node.process(getContext(singletonList(callback), sharedState, transientState));

        // Then
        assertThat(action.callbacks).hasSize(0);
        assertThat(action.sharedState.get("username").asString()).isEqualTo("amadmin");
        assertThat(action.sharedState.get(OBJECT_ATTRIBUTES).get(DEFAULT_IDM_IDENTITY_ATTRIBUTE).asString())
                .isEqualTo("test");
        verify(idmIntegrationService, never()).storeAttributeInState(any(), any(), any());
    }

    @Test
    void processWithReservedUsernameAndCustomUsernameAttributeShouldSkipOnlyThatAttribute() throws Exception {
        // Given
        JsonValue sharedState = json(object(
                field(OBJECT_ATTRIBUTES, object(
                        field("mail", "test")
                ))
        ));
        JsonValue transientState = json(object());
        when(config.usernameAttribute()).thenReturn("mail");
        given(config.validateInput()).willReturn(true);
        when(idmIntegrationService.getSchema(any(), any(), any())).thenReturn(new JsonValue(OBJECT_MAPPER.readValue(
                ValidatedUsernameNodeTest.class.getResource("/ValidatedUsernameNode/idmSchema.json"), Map.class)));
        when(idmIntegrationService.getValidationRequirements(any(), any(), any()))
                .thenReturn(new JsonValue(OBJECT_MAPPER.readValue(
                        ValidatedUsernameNodeTest.class.getResource("/ValidatedUsernameNode/idmPolicyRead.json"),
                        Map.class)));
        when(idmIntegrationService.validateInput(any(), any(), any(), any(), any(), any()))
                .thenReturn(json(object(field("result", true))));
        when(reservedUsernameValidator.isReservedUsername("amadmin")).thenReturn(true);

        ValidatedUsernameCallback callback = new ValidatedUsernameCallback("Username", json(array()), false, List.of());
        callback.setUsername("amadmin");
        Action action = node.process(getContext(singletonList(callback), sharedState, transientState));

        // Then
        assertThat(action.callbacks).hasSize(0);
        assertThat(action.sharedState.get("username").asString()).isEqualTo("amadmin");
        assertThat(action.sharedState.get(OBJECT_ATTRIBUTES).get("mail").asString()).isEqualTo("test");
        verify(idmIntegrationService, never()).storeAttributeInState(any(), any(), any());
    }

    @Test
    void processWithEmptyCallbackShouldNotStoreUsernameInState() throws Exception {
        // Given
        JsonValue sharedState = json(object(
                field(OBJECT_ATTRIBUTES, object(
                        field(DEFAULT_IDM_IDENTITY_ATTRIBUTE, "test")
                ))
        ));
        JsonValue transientState = json(object());
        ResourceBundle resourceBundle = mock(ResourceBundle.class);
        given(resourceBundle.getString("callback.username")).willReturn("Username");
        given(preferredLocales.getBundleInPreferredLocale(any(), any())).willReturn(resourceBundle);

        // When
        NameCallback callback = new NameCallback("Username");
        callback.setName("");
        Action action = node.process(getContext(singletonList(callback), sharedState, transientState));

        // Then
        assertThat(action.callbacks).hasSize(0);
        assertThat(action.sharedState.isDefined("username")).isFalse();
        assertThat(action.sharedState.isDefined(OBJECT_ATTRIBUTES)).isTrue();
        assertThat(action.sharedState.get(OBJECT_ATTRIBUTES).get(DEFAULT_IDM_IDENTITY_ATTRIBUTE).asString())
                .isEqualTo("test");
    }

    @Test
    void processWithBadUsernameShouldReturnCallbackWithPolicyFailures() throws Exception {
        // Given
        JsonValue sharedState = json(object(
                field(OBJECT_ATTRIBUTES, object(
                        field(DEFAULT_IDM_IDENTITY_ATTRIBUTE, "test")
                ))
        ));
        JsonValue transientState = json(object());

        // When
        when(config.usernameAttribute()).thenReturn(DEFAULT_IDM_IDENTITY_ATTRIBUTE);
        when(idmIntegrationService.getSchema(any(), any(), any())).thenReturn(new JsonValue(OBJECT_MAPPER.readValue(
                ValidatedUsernameNodeTest.class.getResource("/ValidatedUsernameNode/idmSchema.json"), Map.class)));
        when(config.validateInput()).thenReturn(true);
        when(idmIntegrationService.getValidationRequirements(any(), any(), any()))
                .thenReturn(new JsonValue(OBJECT_MAPPER.readValue(ValidatedUsernameNodeTest.class.getResource(
                        "/ValidatedUsernameNode/idmPolicyRead.json"), Map.class)));
        when(idmIntegrationService.validateInput(any(), any(), any(), any(), any(), any()))
                .thenReturn(json(object(
                        field("result", false),
                        field("failedPolicyRequirements", array(
                                object(
                                        field("policyRequirements", array(
                                                object(
                                                        field("params", object(
                                                                field("minLength", 8)
                                                        )),
                                                        field("policyRequirement", "MIN_LENGTH")
                                                )
                                        )),
                                        field("property", DEFAULT_IDM_IDENTITY_ATTRIBUTE)
                                )
                        ))
                )));
        ValidatedUsernameCallback callback = new ValidatedUsernameCallback("Username", json(array()), false, List.of());
        callback.setUsername("badusername");
        Action action = node.process(getContext(singletonList(callback), sharedState, transientState));

        // Then
        assertThat(action.callbacks).hasSize(1);
        assertThat(action.callbacks.get(0)).isInstanceOf(ValidatedUsernameCallback.class);
        assertThat(((ValidatedUsernameCallback) action.callbacks.get(0)).getPrompt()).isEqualTo("Username");
        assertThat(((ValidatedUsernameCallback) action.callbacks.get(0)).getUsername()).isEqualTo("badusername");
        assertThat((Object) action.sharedState).isNull();
        assertThat((Object) action.transientState).isNull();
    }

    private TreeContext getContext(List<? extends Callback> callbacks, JsonValue sharedState,
            JsonValue transientState) {
        return TreeContext.builder()
                .sharedState(sharedState)
                .transientState(transientState)
                .requestContext(new ExternalRequestContext.Builder().locales(preferredLocales).build())
                .callbacks(callbacks)
                .build();
    }
}
