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
package com.sun.identity.saml.assertion;

import static com.sun.identity.saml.common.SAMLConstants.assertionDeclareStr;
import static com.sun.identity.saml.common.SAMLConstants.assertionSAMLNameSpaceURI;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.sun.identity.shared.xml.XMLUtils;

public class NameIdentifierTest {

    @Test
    void toStringShouldEscapeXmlSpecialCharacters() throws Exception {
        // Given
        String name = "attacker<AttributeStatement>injected</AttributeStatement>";
        String nameQualifier = "example\".com&<>";
        NameIdentifier nameIdentifier = new NameIdentifier(name, nameQualifier,
            "http://schemas.xmlsoap.org/claims/UPN");

        // When
        String xml = nameIdentifier.toString(true, true);

        // Then
        assertThat(xml).doesNotContain("<AttributeStatement>");
        Document doc = XMLUtils.toDOMDocument(xml);
        assertThat(doc).isNotNull();
        NameIdentifier reparsed = new NameIdentifier(doc.getDocumentElement());
        assertThat(reparsed.getName()).isEqualTo(name);
        assertThat(reparsed.getNameQualifier()).isEqualTo(nameQualifier);
    }

    @Test
    void toStringShouldEscapeAttributeBreakoutInFormat() throws Exception {
        // Given
        String format = "urn:format\" Injected=\"oops";
        NameIdentifier nameIdentifier = new NameIdentifier("user@example.com", "example.com", format);

        // When
        String xml = nameIdentifier.toString(true, true);

        // Then
        Document doc = XMLUtils.toDOMDocument(xml);
        assertThat(doc).isNotNull();
        assertThat(doc.getDocumentElement().hasAttribute("Injected")).isFalse();
        NameIdentifier reparsed = new NameIdentifier(doc.getDocumentElement());
        assertThat(reparsed.getFormat()).isEqualTo(format);
    }

    @Test
    void toStringShouldNotAllowElementStructureInjectionThroughName() throws Exception {
        // Given: a balanced payload that, unescaped, would close the element and inject a sibling NameIdentifier.
        String name = "victim@corp</saml:NameIdentifier><saml:NameIdentifier>attacker@corp";
        NameIdentifier nameIdentifier = new NameIdentifier(name);

        // When
        String xml = "<saml:Subject" + assertionDeclareStr + ">"
                + nameIdentifier.toString(true, false) + "</saml:Subject>";

        // Then
        Document doc = XMLUtils.toDOMDocument(xml);
        assertThat(doc).isNotNull();
        NodeList nameIdentifiers = doc.getElementsByTagNameNS(assertionSAMLNameSpaceURI, "NameIdentifier");
        assertThat(nameIdentifiers.getLength())
                .as("injected markup must not create additional NameIdentifier elements")
                .isEqualTo(1);
        assertThat(XMLUtils.getElementValue((Element) nameIdentifiers.item(0))).isEqualTo(name);
    }
}
