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

package com.sun.identity.saml2.common;

import static com.sun.identity.saml2.common.QuerySignatureUtil.isValidSignature;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.util.Set;

import javax.security.auth.x500.X500Principal;

import org.forgerock.json.jose.utils.DerUtils;
import org.forgerock.openam.saml2.crypto.signing.SigningConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class QuerySignatureUtilTest {

    private static final String ECDSA_SHA256_URI = "http://www.w3.org/2001/04/xmldsig-more#ecdsa-sha256";
    private static final boolean STRICT_VALIDATION_ENABLED = true;
    private static final boolean STRICT_VALIDATION_DISABLED = false;

    @Mock
    private X509Certificate certificate;

    private KeyPair keyPair;

    @BeforeEach
    void setup() throws Exception {
        KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("EC");
        keyPairGenerator.initialize(new ECGenParameterSpec("secp256r1"));
        keyPair = keyPairGenerator.generateKeyPair();
    }

    @Test
    void shouldRejectInvalidEcdsaSignatureValue() throws Exception {
        stubCertificate();
        Signature signature = Signature.getInstance("SHA256WithECDSA");
        byte[] invalidSig = DerUtils.encodeEcdsaSignature(new byte[64]);

        assertThatThrownBy(() -> isValidSignature(signature, Set.of(certificate), new byte[0], invalidSig))
                .isInstanceOf(SAML2Exception.class)
                .hasMessage("Invalid signature value");
    }

    @Test
    void shouldVerifySignedQueryStringWhenStrictParameterValidationEnabled() throws Exception {
        stubCertificate();
        String signedQueryString = sign("SAMLRequest=legitrequest&RelayState=legitrelay");

        boolean valid = QuerySignatureUtil.verify(signedQueryString, Set.of(certificate),
                STRICT_VALIDATION_ENABLED);

        assertThat(valid).isTrue();
    }

    @Test
    void shouldVerifySignedQueryStringWhenStrictParameterValidationDisabled() throws Exception {
        stubCertificate();
        String signedQueryString = sign("SAMLRequest=legitrequest&RelayState=legitrelay");

        boolean valid = QuerySignatureUtil.verify(signedQueryString, Set.of(certificate),
                STRICT_VALIDATION_DISABLED);

        assertThat(valid).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "SAMLRequest=forgedrequest",   // duplicate message parameter, forged occurrence first
        "%53AMLRequest=forgedrequest", // duplicate once the name is URL-decoded, as the servlet container does
        "SAMLResponse=forgedresponse", // both message parameters present - the verifier prefers SAMLRequest
        "RelayState=forgedrelay",      // duplicate RelayState - consumers redirect using the first occurrence
        "SigAlg=forgedalg",            // duplicate signature algorithm
        "Signature=forgedsig"          // duplicate signature value
    })
    void shouldRejectPollutedQueryStringWhenStrictParameterValidationEnabled(String pollutingParameter)
            throws Exception {
        String pollutedQueryString = pollutingParameter + "&" + sign("SAMLRequest=legitrequest&RelayState=legitrelay");

        assertThatThrownBy(() -> QuerySignatureUtil.verify(pollutedQueryString, Set.of(certificate),
                STRICT_VALIDATION_ENABLED))
                .isInstanceOf(SAML2Exception.class)
                .hasMessage("Invalid query string: duplicate or conflicting SAML protocol parameters.");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "SAMLRequest=forgedrequest&",
        "SAMLResponse=forgedresponse&"
    })
    void shouldVerifyOverLastOccurrenceWhenStrictParameterValidationDisabled(String pollutingParameter)
            throws Exception {
        stubCertificate();
        // Verify the compatibility-mode signature and parameter-selection behaviour. See OPENAM-28806.
        String pollutedQueryString = pollutingParameter + sign("SAMLRequest=legitrequest&RelayState=legitrelay");

        boolean valid = QuerySignatureUtil.verify(pollutedQueryString, Set.of(certificate),
                STRICT_VALIDATION_DISABLED);

        assertThat(valid).isTrue();
    }

    @Test
    void shouldVerifyWithDuplicatedNonProtocolParametersWhenStrictParameterValidationEnabled() throws Exception {
        stubCertificate();
        // Duplicating parameters outside the SAML protocol set is not parameter pollution and must not be rejected
        // - the strict validation flag must only ever reject messages a conformant implementation cannot produce.
        // Appended after the signature because the verifier's reconstruction only carries the protocol parameters.
        String signedQueryString = sign("SAMLRequest=legitrequest") + "&foo=1&foo=2";

        boolean valid = QuerySignatureUtil.verify(signedQueryString, Set.of(certificate),
                STRICT_VALIDATION_ENABLED);

        assertThat(valid).isTrue();
    }

    @Test
    void shouldIgnoreMalformedPercentEncodingWhenCheckingForPollution() throws Exception {
        stubCertificate();
        // A malformed escape is not decoded by the servlet container to a protocol parameter name either, so it
        // must not trip the strict check; the underlying signature is legitimate and verifies.
        String pollutedQueryString = "%ZZAMLRequest=forgedrequest&" + sign("SAMLRequest=legitrequest");

        boolean valid = QuerySignatureUtil.verify(pollutedQueryString, Set.of(certificate),
                STRICT_VALIDATION_ENABLED);

        assertThat(valid).isTrue();
    }

    private void stubCertificate() {
        org.mockito.BDDMockito.given(certificate.getPublicKey()).willReturn(keyPair.getPublic());
        org.mockito.BDDMockito.given(certificate.getSubjectDN()).willReturn(new X500Principal("cn=test"));
        org.mockito.BDDMockito.given(certificate.getSerialNumber()).willReturn(BigInteger.ONE);
    }

    private String sign(String queryString) throws Exception {
        return QuerySignatureUtil.sign(queryString,
                new SigningConfig(keyPair.getPrivate(), null, ECDSA_SHA256_URI, null));
    }
}
