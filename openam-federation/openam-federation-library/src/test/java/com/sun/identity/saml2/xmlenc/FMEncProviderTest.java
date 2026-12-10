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
 * Copyright 2021-2026 Ping Identity Corporation.
 */

package com.sun.identity.saml2.xmlenc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;

import org.apache.xml.security.encryption.XMLCipher;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Answers;
import org.w3c.dom.Element;

import org.forgerock.openam.feature.Feature;
import org.forgerock.openam.feature.FeatureEnablementMonitor;
import org.forgerock.openam.feature.Features;

import com.sun.identity.saml2.common.SAML2Exception;
import com.sun.identity.saml2.common.SAML2SDKUtils;
import com.sun.identity.saml2.key.EncryptionConfig;
import com.sun.identity.saml2.key.RsaOaepConfig;
import com.sun.identity.shared.xml.XMLUtils;
import com.sun.identity.xmlenc.EncryptionConstants;

public class FMEncProviderTest {

    private static final String XMLENC_NS = "http://www.w3.org/2001/04/xmlenc#";

    private static KeyPair keyPair;

    private Features features;
    private FeatureEnablementMonitor rsa15Monitor;
    private FMEncProvider encProvider;

    @BeforeAll
    static void generateKeyPair() throws Exception {
        keyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
    }

    @BeforeEach
    void setUpFeatureSeams() {
        features = mock(Features.class, Answers.RETURNS_DEEP_STUBS);
        rsa15Monitor = mock(FeatureEnablementMonitor.class);
        encProvider = new FMEncProvider(features);
    }

    private void strictKeyTransport(boolean enabled) {
        given(features.saml2StrictDecryptionKeyTransportAlgorithms().isEnabled()).willReturn(enabled);
    }

    private void countRsa15KeyTransportArrivals() {
        Feature.MonitorBuilder builder = mock(Feature.MonitorBuilder.class);
        given(builder.name(anyString())).willReturn(builder);
        given(builder.description(anyString())).willReturn(builder);
        given(builder.build()).willReturn(rsa15Monitor);
        given(features.saml2StrictDecryptionKeyTransportAlgorithms().monitor()).willReturn(builder);
    }

    public static Object[][] dataEncryptionAlgorithms() {
        return new Object[][] {
                { XMLCipher.AES_128, 128 },
                { XMLCipher.AES_192, 192 },
                { XMLCipher.AES_256, 256 },
                { XMLCipher.AES_128_GCM, 128 },
                { XMLCipher.AES_192_GCM, 192 },
                { XMLCipher.AES_256_GCM, 256 },
        };
    }

    @ParameterizedTest
    @MethodSource("dataEncryptionAlgorithms")
    public void shouldEncryptAndDecryptData(String dataEncryptionAlgorithm, int keySize) throws Exception {
        // Given
        String xml = "<test><foo/></test>";
        EncryptionConfig config = new EncryptionConfig(keyPair.getPublic(), dataEncryptionAlgorithm, keySize,
                XMLCipher.RSA_OAEP_11, RsaOaepConfig.getDefaultConfigForKeyTransportAlgorithm(XMLCipher.RSA_OAEP_11));

        // When
        Element encrypted = encProvider.encrypt(xml, config, null, "test");
        Element decrypted = encProvider.decrypt(XMLUtils.print(encrypted), Set.of(keyPair.getPrivate()));

        // Then
        assertThat(XMLUtils.print(decrypted)).isEqualToIgnoringWhitespace(xml);
        assertThat(XMLUtils.print(encrypted)).contains(
                "<xenc11:MGF xmlns:xenc11=\"http://www.w3.org/2009/xmlenc11#\"",
                "Algorithm=\"" + RsaOaepConfig.getDefaultConfigForKeyTransportAlgorithm(XMLCipher.RSA_OAEP_11).get()
                        .getMaskGenerationFunction() + "\"");
    }

    @ParameterizedTest
    @MethodSource("dataEncryptionAlgorithms")
    public void shouldEncryptAndDecryptDataOAEPMGF1SHA1(String dataEncryptionAlgorithm, int keySize) throws Exception {
        // Given
        String xml = "<test><foo/></test>";
        EncryptionConfig config = new EncryptionConfig(keyPair.getPublic(), dataEncryptionAlgorithm, keySize,
                XMLCipher.RSA_OAEP, RsaOaepConfig.getDefaultConfigForKeyTransportAlgorithm(XMLCipher.RSA_OAEP));

        // When
        Element encrypted = encProvider.encrypt(xml, config, null, "test");
        Element decrypted = encProvider.decrypt(XMLUtils.print(encrypted), Set.of(keyPair.getPrivate()));

        // Then
        assertThat(XMLUtils.print(decrypted)).isEqualToIgnoringWhitespace(xml);
        assertThat(XMLUtils.print(encrypted)).doesNotContain(
                "<xenc11:MGF xmlns:xenc11=\"http://www.w3.org/2009/xmlenc11#\" " +
                        "Algorithm=\"http://www.w3.org/2009/xmlenc11#mgf1sha1\"/>");
    }

    @ParameterizedTest
    @MethodSource("dataEncryptionAlgorithms")
    public void shouldTreatOAEPEncryptionMethodMGFP1MaskAsOptional(String dataEncryptionAlgorithm, int keySize)
            throws Exception {
        // Given
        String xml = "<test><foo/></test>";
        EncryptionConfig config = new EncryptionConfig(keyPair.getPublic(), dataEncryptionAlgorithm, keySize,
                XMLCipher.RSA_OAEP_11, Optional.of(new RsaOaepConfig(XMLCipher.SHA256,
                EncryptionConstants.ENC_KEY_ENC_METHOD_MGF_MGF1_SHA1, null)));

        // When
        Element encrypted = encProvider.encrypt(xml, config, null, "test");
        Element decrypted = encProvider.decrypt(XMLUtils.print(encrypted), Set.of(keyPair.getPrivate()));

        // Then
        assertThat(XMLUtils.print(decrypted)).isEqualToIgnoringWhitespace(xml);
        assertThat(XMLUtils.print(encrypted)).doesNotContain(
                "<xenc11:MGF xmlns:xenc11=\"http://www.w3.org/2009/xmlenc11#\"",
                "Algorithm=\"" + EncryptionConstants.ENC_KEY_ENC_METHOD_MGF_MGF1_SHA1 + "\"");
    }

    @Test
    public void shouldAcceptAndCountRsa15KeyTransportWhenStrictKeyTransportDisabled() throws Exception {
        // Given
        strictKeyTransport(false);
        countRsa15KeyTransportArrivals();
        String xml = "<test><foo/></test>";
        EncryptionConfig config = new EncryptionConfig(keyPair.getPublic(), XMLCipher.AES_128, 128,
                XMLCipher.RSA_v1dot5, Optional.empty());
        Element encrypted = encProvider.encrypt(xml, config, null, "test");

        // When
        Element decrypted = encProvider.decrypt(XMLUtils.print(encrypted), Set.of(keyPair.getPrivate()));

        // Then
        assertThat(XMLUtils.print(decrypted)).isEqualToIgnoringWhitespace(xml);
        verify(rsa15Monitor).checkMismatch(any());
    }

    @Test
    public void shouldRejectRsa15KeyTransportWhenStrictKeyTransportEnabled() throws Exception {
        // Given
        strictKeyTransport(true);
        String xml = "<test><foo/></test>";
        EncryptionConfig config = new EncryptionConfig(keyPair.getPublic(), XMLCipher.AES_128, 128,
                XMLCipher.RSA_v1dot5, Optional.empty());
        Element encrypted = encProvider.encrypt(xml, config, null, "test");

        // When - Then
        assertThatThrownBy(() -> encProvider.decrypt(XMLUtils.print(encrypted), Set.of(keyPair.getPrivate())))
                .isInstanceOf(SAML2Exception.class)
                .hasMessage(SAML2SDKUtils.bundle.getString("unsupportedKeyAlg"));
        verifyNoInteractions(rsa15Monitor);
    }

    @Test
    public void shouldAcceptOaepKeyTransportWhenStrictKeyTransportEnabled() throws Exception {
        // Given
        strictKeyTransport(true);
        String xml = "<test><foo/></test>";
        EncryptionConfig config = new EncryptionConfig(keyPair.getPublic(), XMLCipher.AES_128_GCM, 128,
                XMLCipher.RSA_OAEP, RsaOaepConfig.getDefaultConfigForKeyTransportAlgorithm(XMLCipher.RSA_OAEP));
        Element encrypted = encProvider.encrypt(xml, config, null, "test");

        // When
        Element decrypted = encProvider.decrypt(XMLUtils.print(encrypted), Set.of(keyPair.getPrivate()));

        // Then
        assertThat(XMLUtils.print(decrypted)).isEqualToIgnoringWhitespace(xml);
        verifyNoInteractions(rsa15Monitor);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void shouldSurfaceKeyUnwrapFailureUniformlyAsDataDecryptionFailure(boolean strictKeyTransportEnabled)
            throws Exception {
        // Given
        strictKeyTransport(strictKeyTransportEnabled);
        String xml = "<test><foo/></test>";
        EncryptionConfig config = new EncryptionConfig(keyPair.getPublic(), XMLCipher.AES_128_GCM, 128,
                XMLCipher.RSA_OAEP, RsaOaepConfig.getDefaultConfigForKeyTransportAlgorithm(XMLCipher.RSA_OAEP));
        Element encrypted = encProvider.encrypt(xml, config, null, "test");
        corruptEncryptedKeyCipherValue(encrypted);

        // When - Then
        assertThatThrownBy(() -> encProvider.decrypt(XMLUtils.print(encrypted), Set.of(keyPair.getPrivate())))
                .isInstanceOf(SAML2Exception.class)
                .hasMessage(SAML2SDKUtils.bundle.getString("failedDecryptingData"));
    }

    @Test
    public void shouldFailToReturnSecretKeyOnUnwrapFailure() throws Exception {
        // Given
        strictKeyTransport(false);
        String xml = "<test><foo/></test>";
        EncryptionConfig config = new EncryptionConfig(keyPair.getPublic(), XMLCipher.AES_128_GCM, 128,
                XMLCipher.RSA_OAEP, RsaOaepConfig.getDefaultConfigForKeyTransportAlgorithm(XMLCipher.RSA_OAEP));
        Element encrypted = encProvider.encrypt(xml, config, null, "test");
        corruptEncryptedKeyCipherValue(encrypted);

        // When - Then
        assertThatThrownBy(() -> encProvider.getSecretKey(XMLUtils.print(encrypted), Set.of(keyPair.getPrivate())))
                .isInstanceOf(SAML2Exception.class)
                .hasMessage(SAML2SDKUtils.bundle.getString("failedDecryptingSecretKey"));
    }

    @Test
    public void shouldDecryptWhenOnlyOneOfSeveralDecryptionKeysUnwraps() throws Exception {
        // Given
        strictKeyTransport(false);
        String xml = "<test><foo/></test>";
        KeyPair otherKeyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        EncryptionConfig config = new EncryptionConfig(keyPair.getPublic(), XMLCipher.AES_128_GCM, 128,
                XMLCipher.RSA_OAEP, RsaOaepConfig.getDefaultConfigForKeyTransportAlgorithm(XMLCipher.RSA_OAEP));
        Element encrypted = encProvider.encrypt(xml, config, null, "test");

        // When
        Element decrypted = encProvider.decrypt(XMLUtils.print(encrypted),
                Set.of(otherKeyPair.getPrivate(), keyPair.getPrivate()));

        // Then
        assertThat(XMLUtils.print(decrypted)).isEqualToIgnoringWhitespace(xml);
    }

    private static void corruptEncryptedKeyCipherValue(Element encrypted) {
        Element encryptedKey = (Element) encrypted.getElementsByTagNameNS(XMLENC_NS, "EncryptedKey").item(0);
        Element cipherValue = (Element) encryptedKey.getElementsByTagNameNS(XMLENC_NS, "CipherValue").item(0);
        byte[] cipherBytes = Base64.getMimeDecoder().decode(cipherValue.getTextContent());
        cipherBytes[cipherBytes.length / 2] ^= (byte) 0xFF;
        cipherValue.setTextContent(Base64.getEncoder().encodeToString(cipherBytes));
    }
}
