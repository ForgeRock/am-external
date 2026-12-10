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

package com.sun.identity.authentication.modules.nt;

import static java.nio.file.attribute.PosixFilePermission.OWNER_READ;
import static java.nio.file.attribute.PosixFilePermission.OWNER_WRITE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.util.EnumSet;

import org.junit.jupiter.api.Test;

public class NTTest {

    @Test
    public void shouldCreateCredentialsFileReadableByTheOwnerOnly() throws IOException {
        // Given
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));

        // When
        File credentials = NT.createCredentialsFile();

        // Then
        try {
            assertThat(Files.getPosixFilePermissions(credentials.toPath()))
                    .isEqualTo(EnumSet.of(OWNER_READ, OWNER_WRITE));
        } finally {
            credentials.delete();
        }
    }
}
