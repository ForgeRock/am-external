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
 * Copyright 2024-2026 Ping Identity Corporation.
 */
package org.forgerock.openam.auth.nodes.webauthn.metadata.fido.blob;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.nio.file.Path;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.forgerock.openam.utils.Time;
import org.forgerock.openam.utils.TimeTravelUtil;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MetadataBlobPayloadMonitorTest {

    @TempDir
    private Path tmpDirectory;

    @BeforeAll
    static void setup() {
        TimeTravelUtil.useFastForwardClock();
    }

    @AfterAll
    static void tearDown() {
        TimeTravelUtil.resetClock();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldDetectFileExpiry() throws Exception {
        Path mdsBlob = tmpDirectory.resolve("mds.jwt");
        Path otherFile = tmpDirectory.resolve("other.jwt");

        // Set up two watch keys: the first for the initial registration, the second after reset()
        WatchKey firstWatchKey = mock(WatchKey.class);
        WatchKey secondWatchKey = mock(WatchKey.class);

        // Events that the WatchService will deliver
        WatchEvent<Path> otherFileEvent = mock(WatchEvent.class);
        WatchEvent<Path> mdsBlobEvent = mock(WatchEvent.class);
        given(otherFileEvent.context()).willReturn(otherFile.getFileName());
        given(mdsBlobEvent.context()).willReturn(mdsBlob.getFileName());

        // First key: no event → other-file event (should not trigger) → mds-blob event (should trigger)
        given(firstWatchKey.isValid()).willReturn(true);
        given(firstWatchKey.pollEvents())
                .willReturn(Collections.emptyList())
                .willReturn(List.of(otherFileEvent))
                .willReturn(List.of(mdsBlobEvent));

        // Second key (after reset): no pending events
        given(secondWatchKey.isValid()).willReturn(true);
        given(secondWatchKey.pollEvents()).willReturn(Collections.emptyList());

        AtomicInteger registrationCount = new AtomicInteger();
        MetadataBlobPayloadMonitor.WatchRegistrar registrar =
                dir -> registrationCount.getAndIncrement() == 0 ? firstWatchKey : secondWatchKey;

        MetadataBlobPayloadMonitor monitor = new MetadataBlobPayloadMonitor(
                Instant.MAX, mdsBlob.toAbsolutePath().toString(), registrar);

        // Initially not expired
        assertThat(monitor.isExpired()).isFalse();

        // An event for a different file in the same directory does not trigger expiry
        assertThat(monitor.isExpired()).isFalse();

        // An event for the monitored file triggers expiry
        assertThat(monitor.isExpired()).isTrue();

        // Resetting clears the expiry flag and re-registers the watch
        monitor.reset();
        assertThat(monitor.isExpired()).isFalse();
    }

    @Test
    void shouldDetectUrlExpiry() throws Exception {
        MetadataBlobPayloadMonitor monitor = new MetadataBlobPayloadMonitor(
                Time.instant().plus(Duration.of(365, ChronoUnit.DAYS)), "https://mds.localtest.me");

        assertThat(monitor.isExpired()).isFalse();
        TimeTravelUtil.fastForward(365, TimeUnit.DAYS);

        assertThat(monitor.isExpired()).isTrue();

        monitor.reset();
        assertThat(monitor.isExpired()).isFalse();

        // Checks that one day is added to the expiry time if the current time is past the next update time to
        // avoid spamming the endpoint
        TimeTravelUtil.fastForward(1, TimeUnit.DAYS);
        assertThat(monitor.isExpired()).isTrue();
    }
}
