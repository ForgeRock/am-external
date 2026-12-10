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
 * Copyright 2016-2026 Ping Identity Corporation.
 */
package org.forgerock.openam.services.push.dispatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.forgerock.json.JsonValue.field;
import static org.forgerock.json.JsonValue.json;
import static org.forgerock.json.JsonValue.object;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.mock;
import static org.mockito.BDDMockito.times;
import static org.mockito.BDDMockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

import org.assertj.core.api.ThrowingConsumer;
import org.forgerock.am.cts.CTSPersistentStore;
import org.forgerock.am.cts.api.tokens.Token;
import org.forgerock.am.cts.api.tokens.TokenFactory;
import org.forgerock.am.cts.api.tokens.TokenType;
import org.forgerock.am.cts.exceptions.CoreTokenException;
import org.forgerock.am.cts.utils.JSONSerialisation;
import org.forgerock.json.JsonValue;
import org.forgerock.json.resource.BadRequestException;
import org.forgerock.json.resource.NotFoundException;
import org.forgerock.openam.feature.Feature;
import org.forgerock.openam.feature.FeatureEnablementMonitor;
import org.forgerock.openam.services.push.MessageId;
import org.forgerock.openam.services.push.dispatch.handlers.ClusterMessageHandler;
import org.forgerock.openam.services.push.dispatch.predicates.Predicate;
import org.forgerock.openam.services.push.dispatch.predicates.PredicateNotMetException;
import org.forgerock.openam.services.push.dispatch.predicates.PushNumberChallengeResponsePredicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

public class MessageDispatcherTest {

    private static final String KNOWN_PREDICATE_CLASS =
            "org.forgerock.openam.services.push.dispatch.predicates.SignedJwtVerificationPredicate";

    private final Cache<MessageId, MessagePromise> cache = CacheBuilder.newBuilder().build();
    private final MessageId messageId = mock(MessageId.class);
    private final JSONSerialisation jsonSerialisation = mock(JSONSerialisation.class);
    private final CTSPersistentStore persistentStore = mock(CTSPersistentStore.class);
    private final ClusterMessageHandler mockMessageHandler = mock(ClusterMessageHandler.class);
    private final TokenFactory tokenFactory = mock(TokenFactory.class);
    private final Token token = mock(Token.class);

    private MessageDispatcher messageDispatcher;

    @BeforeEach
    void setUp() {
        when(tokenFactory.create(anyString(), any(TokenType.class))).thenReturn(token);
        messageDispatcher = new MessageDispatcher(cache, persistentStore, jsonSerialisation, 120, tokenFactory,
                () -> false, Collections.emptySet(), "/");
    }

    @Test
    void everyBuiltInPredicateClassNameResolvesToAPredicate() throws Exception {
        for (String name : MessageDispatcher.BUILT_IN_PREDICATE_CLASSES) {
            Class.forName(name).asSubclass(Predicate.class);
        }
    }

    @Test
    void shouldReturnEmptyPromiseForExpectedMessageId() throws Exception {
        //given
        given(jsonSerialisation.serialise(any())).willReturn("{ }");

        //when
        MessagePromise result = messageDispatcher.expectLocally(messageId, new HashSet<>());

        //then
        assertThat(result.getPromise().isDone()).isFalse();
    }

    @Test
    void shouldCompletePromiseForHandledMessageIdWhenExpected() throws Exception {
        //given
        given(jsonSerialisation.serialise(any())).willReturn("{ }");
        given(messageId.toString()).willReturn("AUTHENTICATE:badger");
        MessagePromise result = messageDispatcher.expectLocally(messageId, new HashSet<>());

        //when
        messageDispatcher.handle(messageId, json(object()), mockMessageHandler);

        //then
        assertThat(result.getPromise().isDone()).isTrue();
    }

    @Test
    void shouldFallBackToCTSWhenMessageNotExpectedAndFailToFind() throws Exception {
        //given
        given(messageId.toString()).willReturn("messageId");
        given(persistentStore.read("messageId")).willReturn(null);

        //when - then
        assertThatThrownBy(() -> messageDispatcher.handle(messageId, json(object()), mockMessageHandler))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Unable to find token with id messageId in CTS.");
    }

    @Test
    void shouldFallBackToCTSWhenMessageNotExpectedAndSucceed() throws Exception {
        //given
        given(messageId.toString()).willReturn("messageId");
        Token token = mock(Token.class);
        ClusterMessageHandler mockHandler = mock(ClusterMessageHandler.class);
        given(token.getType()).willReturn(TokenType.PUSH);
        given(token.getBlob()).willReturn(json(object()).toString().getBytes());
        given(persistentStore.read("messageId")).willReturn(token);

        //when
        messageDispatcher.handle(messageId, json(object()), mockHandler);

        //then
        verify(mockHandler, times(1)).update(any(Token.class), any(JsonValue.class));
    }

    @Test
    void shouldErrorForHandleMessageIdWhenNotExpected() {
        //given
        given(messageId.toString()).willReturn("notExpected");

        //when - then
        assertThatThrownBy(() -> messageDispatcher.handle(messageId, json(object()), null))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Unable to find token with id notExpected in CTS.");
    }

    @Test
    void shouldErrorWhenPrimedForNullMessageKey() {
        //given

        //when - then
        assertThatThrownBy(() -> messageDispatcher.expectLocally(null, new HashSet<>()))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldReturnTrueAndForgetMessageIdWhenExpected() throws Exception {
        //given
        //needed due to MessageDispatcher.storeInCTS complaining about null value in result
        given(jsonSerialisation.serialise(any())).willReturn("{ }");
        given(messageId.toString()).willReturn("AUTHENTICATE:badger");
        messageDispatcher.expectLocally(messageId, new HashSet<>());

        //when
        boolean result = messageDispatcher.forget(messageId);

        //then
        assertThat(cache.getIfPresent(messageId)).isNull();
        assertThat(result).isTrue();
    }

    @Test
    void shouldReturnFalseForgetWhenNotExpected() throws CoreTokenException {
        //given
        given(messageId.toString()).willReturn("notExpectedForget");

        //when
        boolean result = messageDispatcher.forget(messageId);

        //then
        assertThat(result).isFalse();
    }

    @Test
    void shouldReturnFalseForgetWhenAlreadyHandled() throws Exception {
        //given
        given(jsonSerialisation.serialise(any())).willReturn("{ }");
        given(messageId.toString()).willReturn("AUTHENTICATE:badger");
        messageDispatcher.expectLocally(messageId, new HashSet<>());
        messageDispatcher.handle(messageId, json(object()), mockMessageHandler);

        //when
        boolean result = messageDispatcher.forget(messageId);

        //then
        assertThat(result).isFalse();
    }

    @Test
    void expectLocallyShouldUpdateCache() throws Exception {
        //given
        cache.invalidateAll();
        given(jsonSerialisation.serialise(any())).willReturn("{ }");

        //when
        messageDispatcher.expectLocally(messageId, new HashSet<>());

        //then
        assertThat(cache.size()).isEqualTo(1);
    }

    @Test
    void expectInClusterShouldNotUpdateCache() throws Exception {
        //given
        cache.invalidateAll();
        given(jsonSerialisation.serialise(any())).willReturn("{ }");

        //when
        messageDispatcher.expectInCluster(messageId, new HashSet<>());

        //then
        assertThat(cache.asMap()).isEmpty();
    }

    @Test
    void shouldThrowExceptionGivenNumberChallengeNotMatchedAndMessageExpectedLocally() throws Exception {
        //given
        given(jsonSerialisation.serialise(any())).willReturn("{ }");
        given(messageId.toString()).willReturn("AUTHENTICATE:badger");
        Predicate predicate = mock(PushNumberChallengeResponsePredicate.class);
        given(predicate.perform(any())).willReturn(false);
        messageDispatcher.expectLocally(messageId, Set.of(predicate));

        //when - then
        assertThatThrownBy(() -> messageDispatcher.handle(messageId, json(object()), mockMessageHandler))
                .isInstanceOf(PredicateNotMetException.class)
                .hasMessage("Number challenge predicate was not matched. Message denied.");
    }

    @Test
    void shouldThrowExceptionGivenNumberChallengeNotMatchedAndFallbackToCTS() throws Exception {
        //given
        given(jsonSerialisation.serialise(any())).willReturn("{ }");
        given(messageId.toString()).willReturn("messageId");
        Predicate predicate = mock(PushNumberChallengeResponsePredicate.class);
        given(predicate.perform(any())).willReturn(false);
        messageDispatcher.expectInCluster(messageId, Set.of(predicate));

        String value = json(object(field("answer", "50"), field("location", "jwt"))).toString();
        JsonValue predicates = json(object(field(
                "org.forgerock.openam.services.push.dispatch.predicates.PushNumberChallengeResponsePredicate",
                value)));
        Token token = mock(Token.class);
        given(token.getType()).willReturn(TokenType.PUSH);
        given(token.getBlob()).willReturn(predicates.toString().getBytes());
        given(persistentStore.read("messageId")).willReturn(token);
        given(jsonSerialisation.deserialise(any(), any())).willReturn(predicate);

        //when - then
        assertThatThrownBy(() -> messageDispatcher.handle(messageId, json(object()), mockMessageHandler))
                .isInstanceOf(PredicateNotMetException.class)
                .hasMessage("Number challenge predicate was not matched. Message denied.");
    }

    @Test
    void handleViaCtsShouldThrowNotFoundWhenTokenTypeIsNotPush() throws Exception {
        //given
        given(messageId.toString()).willReturn("messageId");
        Token token = mock(Token.class);
        given(token.getType()).willReturn(TokenType.SESSION);
        given(persistentStore.read("messageId")).willReturn(token);

        //when - then
        assertThatThrownBy(() -> messageDispatcher.handle(messageId, json(object()), mockMessageHandler))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void handleViaCtsShouldRejectUnknownPredicateClassWithBadRequestWhenAllowlistIsEnabled() throws Exception {
        //given
        MessageDispatcher allowlistEnabled = new MessageDispatcher(
                cache, persistentStore, jsonSerialisation, 120, tokenFactory,
                () -> true, Collections.emptySet(), "/");

        given(messageId.toString()).willReturn("messageId");
        Token token = mock(Token.class);
        given(token.getType()).willReturn(TokenType.PUSH);
        given(token.getBlob()).willReturn(
                json(object(field("java.lang.String", "test-value"))).toString().getBytes());
        given(persistentStore.read("messageId")).willReturn(token);

        //when - then
        assertThatThrownBy(() -> allowlistEnabled.handle(messageId, json(object()), mockMessageHandler))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Push request rejected");

        verify(jsonSerialisation, times(0)).deserialise(any(), any());
    }

    @Test
    void handleViaCtsShouldAllowKnownPredicateClassWhenAllowlistIsEnabled() throws Exception {
        //given
        MessageDispatcher allowlistEnabled = new MessageDispatcher(
                cache, persistentStore, jsonSerialisation, 120, tokenFactory,
                () -> true, Collections.emptySet(), "/");

        given(messageId.toString()).willReturn("messageId");
        Token token = mock(Token.class);
        given(token.getType()).willReturn(TokenType.PUSH);
        given(token.getBlob()).willReturn(
                json(object(field(KNOWN_PREDICATE_CLASS, "{}"))).toString().getBytes());
        given(persistentStore.read("messageId")).willReturn(token);
        Predicate predicate = mock(Predicate.class);
        given(predicate.perform(any())).willReturn(true);
        given(jsonSerialisation.deserialise(any(), any())).willReturn(predicate);

        //when
        allowlistEnabled.handle(messageId, json(object()), mockMessageHandler);

        //then
        verify(mockMessageHandler, times(1)).update(any(Token.class), any(JsonValue.class));
    }

    @Test
    void handleViaCtsShouldAllowAdditionalConfiguredClassWhenAllowlistIsEnabled() throws Exception {
        //given
        String customClass = "com.example.CustomPredicate";
        MessageDispatcher allowlistEnabled = new MessageDispatcher(
                cache, persistentStore, jsonSerialisation, 120, tokenFactory,
                () -> true, Collections.singleton(customClass), "/");

        given(messageId.toString()).willReturn("messageId");
        Token token = mock(Token.class);
        given(token.getType()).willReturn(TokenType.PUSH);
        given(token.getBlob()).willReturn(
                json(object(field(customClass, "{}"))).toString().getBytes());
        given(persistentStore.read("messageId")).willReturn(token);

        assertThatThrownBy(() -> allowlistEnabled.handle(messageId, json(object()), mockMessageHandler))
                .isInstanceOf(NotFoundException.class)
                .isNotInstanceOf(BadRequestException.class);

        verify(jsonSerialisation, times(0)).deserialise(any(), any());
    }

    @Test
    void handleViaCtsShouldPreservePreExistingBehaviourWhenAllowlistIsDisabled() throws Exception {
        //given
        given(messageId.toString()).willReturn("messageId");
        Token token = mock(Token.class);
        given(token.getType()).willReturn(TokenType.PUSH);
        given(token.getBlob()).willReturn(
                json(object(field("com.example.UnknownClass", "{}"))).toString().getBytes());
        given(persistentStore.read("messageId")).willReturn(token);

        //when - then
        assertThatThrownBy(() -> messageDispatcher.handle(messageId, json(object()), mockMessageHandler))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void handleViaCtsShouldThrowClassCastExceptionWhenAllowlistedClassIsNotPredicateSubtype() throws Exception {
        // java.lang.String is guaranteed to be on the classpath but is not a Predicate subtype.
        // This test documents that asSubclass(Predicate.class) currently throws ClassCastException
        // as an unhandled RuntimeException when the class name passes the allowlist but the class
        // is not a valid Predicate implementation. A follow-up fix should convert this to a
        // BadRequestException (or NotFoundException) to avoid a 500 response in production.
        String nonPredicateClass = "java.lang.String";
        MessageDispatcher allowlistEnabled = new MessageDispatcher(
                cache, persistentStore, jsonSerialisation, 120, tokenFactory,
                () -> true, Collections.singleton(nonPredicateClass), "/");

        given(messageId.toString()).willReturn("messageId");
        Token token = mock(Token.class);
        given(token.getType()).willReturn(TokenType.PUSH);
        given(token.getBlob()).willReturn(
                json(object(field(nonPredicateClass, "{}"))).toString().getBytes());
        given(persistentStore.read("messageId")).willReturn(token);

        //when - then
        assertThatThrownBy(() -> allowlistEnabled.handle(messageId, json(object()), mockMessageHandler))
                .isInstanceOf(ClassCastException.class);
    }

    @Test
    void allowlistMonitorShouldReceiveMismatchSupplierEvaluatingTrueWhenUnknownPredicateClassEncountered()
            throws Exception {
        //given
        Feature feature = mock(Feature.class);
        Feature.MonitorBuilder monitorBuilder = mock(Feature.MonitorBuilder.class);
        FeatureEnablementMonitor monitor = mock(FeatureEnablementMonitor.class);
        given(feature.isEnabled()).willReturn(false); // enforcement off — monitor still fires
        given(feature.monitor()).willReturn(monitorBuilder);
        given(monitorBuilder.name(anyString())).willReturn(monitorBuilder);
        given(monitorBuilder.description(anyString())).willReturn(monitorBuilder);
        given(monitorBuilder.build()).willReturn(monitor);

        MessageDispatcher dispatcher = new MessageDispatcher(
                cache, persistentStore, jsonSerialisation, 120, tokenFactory,
                feature, Collections.emptySet(), "/");

        given(messageId.toString()).willReturn("messageId");
        Token token = mock(Token.class);
        given(token.getType()).willReturn(TokenType.PUSH);
        given(token.getBlob()).willReturn(
                json(object(field("com.example.UnknownClass", "{}"))).toString().getBytes());
        given(persistentStore.read("messageId")).willReturn(token);

        //when
        assertThatThrownBy(() -> dispatcher.handle(messageId, json(object()), mockMessageHandler))
                .isInstanceOf(NotFoundException.class);

        //then — checkMismatch was called and its supplier signals a violation
        ArgumentCaptor<Supplier<Boolean>> captor = ArgumentCaptor.forClass(Supplier.class);
        verify(monitor).checkMismatch(captor.capture());
        assertThat(captor.getValue().get()).isTrue();
    }

    @Test
    void allowlistMonitorShouldReceiveMismatchSupplierEvaluatingFalseWhenKnownPredicateClassEncountered()
            throws Exception {
        //given
        Feature feature = mock(Feature.class);
        Feature.MonitorBuilder monitorBuilder = mock(Feature.MonitorBuilder.class);
        FeatureEnablementMonitor monitor = mock(FeatureEnablementMonitor.class);
        given(feature.isEnabled()).willReturn(false); // enforcement off — monitor still fires
        given(feature.monitor()).willReturn(monitorBuilder);
        given(monitorBuilder.name(anyString())).willReturn(monitorBuilder);
        given(monitorBuilder.description(anyString())).willReturn(monitorBuilder);
        given(monitorBuilder.build()).willReturn(monitor);

        MessageDispatcher dispatcher = new MessageDispatcher(
                cache, persistentStore, jsonSerialisation, 120, tokenFactory,
                feature, Collections.emptySet(), "/");

        given(messageId.toString()).willReturn("messageId");
        Token token = mock(Token.class);
        given(token.getType()).willReturn(TokenType.PUSH);
        given(token.getBlob()).willReturn(
                json(object(field(KNOWN_PREDICATE_CLASS, "{}"))).toString().getBytes());
        given(persistentStore.read("messageId")).willReturn(token);
        Predicate predicate = mock(Predicate.class);
        given(predicate.perform(any())).willReturn(true);
        given(jsonSerialisation.deserialise(any(), any())).willReturn(predicate);

        //when
        dispatcher.handle(messageId, json(object()), mockMessageHandler);

        //then — checkMismatch was called and its supplier signals no violation
        ArgumentCaptor<Supplier<Boolean>> captor = ArgumentCaptor.forClass(Supplier.class);
        verify(monitor).checkMismatch(captor.capture());
        assertThat(captor.getValue().get()).isFalse();
    }

    private class FakePredicate implements Predicate {
        @Override
        public boolean perform(JsonValue content) {
            return false;
        }

        @Override
        public String jsonify() {
            return "";
        }
    }

    @Test
    void handleViaCtsShouldWarnOncePerUnknownPredicateClassWhenAllowlistIsDisabled() throws Exception {
        //given
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        ((Logger) LoggerFactory.getLogger(MessageDispatcher.class)).addAppender(appender);
        try {
            String nonPredicateClass = FakePredicate.class.getName();
            given(messageId.toString()).willReturn("messageId");
            Token token = mock(Token.class);
            given(token.getType()).willReturn(TokenType.PUSH);
            given(token.getBlob()).willReturn(
                    json(object(field(nonPredicateClass, "{}")))
                            .toString().getBytes());
            given(persistentStore.read("messageId")).willReturn(token);
            Predicate predicate = mock(Predicate.class);
            given(predicate.perform(any())).willReturn(true);
            given(jsonSerialisation.deserialise(any(), any())).willReturn(predicate);

            //when — no exception: allowlist disabled means unknown predicates warn but do not block
            ThrowingConsumer<ILoggingEvent> warningLogMatcher = event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getFormattedMessage()).isEqualTo(
                        "am.push.predicate.allowlist: Predicate class "
                                + nonPredicateClass + " in realm /"
                                + " is not on the push predicate allowlist.");
            };

            messageDispatcher.handle(messageId, json(object()), mockMessageHandler);
            assertThat(appender.list).anySatisfy(warningLogMatcher);

            appender.list.clear();
            messageDispatcher.handle(messageId, json(object()), mockMessageHandler);
            assertThat(appender.list).noneSatisfy(warningLogMatcher);

        } finally {
            ((Logger) LoggerFactory.getLogger(MessageDispatcher.class)).detachAppender(appender);
        }
    }
}
