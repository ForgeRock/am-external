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
 * Copyright 2018-2026 Ping Identity Corporation.
 */
package com.sun.identity.saml.assertion;

import static com.sun.identity.saml.assertion.AssertionTestUtil.getSignedWSFedAssertionXml;
import static com.sun.identity.saml.common.SAMLConstants.TAG_ASSERTION_ID;
import static com.sun.identity.saml.common.SAMLConstants.assertionSAMLNameSpaceURI;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.forgerock.guice.core.GuiceExtension;
import org.forgerock.openam.audit.AuditEventPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.google.inject.AbstractModule;
import com.sun.identity.saml.xmlsig.AMSignatureProvider;
import com.sun.identity.saml.xmlsig.JKSKeyProvider;
import com.sun.identity.saml.xmlsig.SignatureProvider;
import com.sun.identity.shared.xml.XMLUtils;

public class AssertionSigningTest {

    @RegisterExtension
    GuiceExtension guiceExtension = new GuiceExtension.Builder()
        .installModule(new TestGuiceModule())
        .build();

    private static AMSignatureProvider signatureProvider;

    @Test
    void testAssertionSigning() throws Exception {
        assertThat(signatureProvider.verifyXMLSignature(getSignedWSFedAssertionXml(),
            TAG_ASSERTION_ID, "defaultkey")).isTrue();
    }

    @Test
    void signingShouldNotInjectStructureFromXmlMetacharactersInNameIdentifier() throws Exception {
        // Given: a balanced payload that, unescaped, would close the NameIdentifier and inject a second subject
        // name into the assertion before it is serialized, re-parsed and signed.
        String payloadName = "victim@corp</saml:NameIdentifier><saml:NameIdentifier>attacker@corp";

        // When
        String signedXml = getSignedWSFedAssertionXml(payloadName);

        // Then
        assertThat(signatureProvider.verifyXMLSignature(signedXml, TAG_ASSERTION_ID, "defaultkey")).isTrue();
        Document doc = XMLUtils.toDOMDocument(signedXml);
        assertThat(doc).isNotNull();
        NodeList nameIdentifiers = doc.getElementsByTagNameNS(assertionSAMLNameSpaceURI, "NameIdentifier");
        assertThat(nameIdentifiers.getLength()).isEqualTo(1);
        assertThat(XMLUtils.getElementValue((Element) nameIdentifiers.item(0))).isEqualTo(payloadName);
    }

    public static class TestGuiceModule extends AbstractModule {

        @Override
        protected void configure() {
            signatureProvider = new AMSignatureProvider();
            signatureProvider.initialize(new JKSKeyProvider());
            bind(AuditEventPublisher.class).toInstance(mock(AuditEventPublisher.class));
            bind(SignatureProvider.class).toInstance(signatureProvider);
        }
    }
}
