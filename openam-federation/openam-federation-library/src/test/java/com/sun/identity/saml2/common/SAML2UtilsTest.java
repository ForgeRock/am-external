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
 * Copyright 2014-2026 Ping Identity Corporation.
 */

package com.sun.identity.saml2.common;

import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import com.google.common.collect.ImmutableMap;
import com.sun.identity.saml2.assertion.Assertion;
import com.sun.identity.saml2.assertion.AudienceRestriction;
import com.sun.identity.saml2.assertion.AuthnContext;
import com.sun.identity.saml2.assertion.AuthnStatement;
import com.sun.identity.saml2.assertion.Conditions;
import com.sun.identity.saml2.assertion.Issuer;
import com.sun.identity.saml2.assertion.Subject;
import com.sun.identity.saml2.assertion.SubjectConfirmation;
import com.sun.identity.saml2.assertion.SubjectConfirmationData;
import com.sun.identity.saml2.assertion.impl.AssertionImpl;
import com.sun.identity.saml2.assertion.impl.AudienceRestrictionImpl;
import com.sun.identity.saml2.assertion.impl.AuthnContextImpl;
import com.sun.identity.saml2.assertion.impl.AuthnStatementImpl;
import com.sun.identity.saml2.assertion.impl.ConditionsImpl;
import com.sun.identity.saml2.assertion.impl.IssuerImpl;
import com.sun.identity.saml2.assertion.impl.SubjectConfirmationDataImpl;
import com.sun.identity.saml2.assertion.impl.SubjectConfirmationImpl;
import com.sun.identity.saml2.assertion.impl.SubjectImpl;
import com.sun.identity.saml2.jaxb.metadata.EntityDescriptorElement;
import com.sun.identity.saml2.jaxb.metadata.EntityDescriptorType;
import com.sun.identity.saml2.jaxb.metadata.ExtensionsType;
import com.sun.identity.saml2.jaxb.metadata.IDPSSODescriptorType;
import com.sun.identity.saml2.jaxb.metadata.IndexedEndpointType;
import com.sun.identity.saml2.jaxb.metadata.SPSSODescriptorType;
import com.sun.identity.saml2.key.KeyUtil;
import com.sun.identity.saml2.meta.SAML2MetaException;
import com.sun.identity.saml2.meta.SAML2MetaManager;
import com.sun.identity.saml2.meta.SAML2MetaUtils.MetadataUpdateType;
import com.sun.identity.saml2.profile.SPCache;
import com.sun.identity.saml2.protocol.Response;
import com.sun.identity.saml2.protocol.Status;
import com.sun.identity.saml2.protocol.StatusCode;
import com.sun.identity.saml2.protocol.impl.ResponseImpl;
import com.sun.identity.saml2.protocol.impl.StatusImpl;
import com.sun.identity.saml2.protocol.impl.StatusCodeImpl;
import com.sun.identity.shared.encode.URLEncDec;

public class SAML2UtilsTest {

    @Test
    void encodeDecodeTest() {

        // the max length of each random String to encode
        int maxStringLength = 300;
        // the number of encode/decode iterations we want to test
        int randomStringsCount = 3000;
        Random R = new Random();

        int i = 0;
        while (i < randomStringsCount) {
            int size = R.nextInt(maxStringLength);
            // We don't want any 0 length arrays
            while (size == 0) {
                size = R.nextInt(maxStringLength);
            }
            i++;
            String randomString = RandomStringUtils.randomAlphanumeric(size);
            String encoded = SAML2Utils.encodeForRedirect(randomString);
            String decoded = SAML2Utils.decodeFromRedirect(URLEncDec.decode(encoded));
            assertThat(decoded).isEqualTo(randomString);
        }
    }

    @Test
    void getMappedAttributesTest() {

        List<String> mappings = new ArrayList<>(6);

        mappings.add("invalid entry");
        mappings.add("name1=value");
        mappings.add("name2=\"static value\"");
        mappings.add("name3=\"static cn=value\"");
        mappings.add("urn:oasis:names:tc:SAML:2.0:attrname-format:uri|urn:mace:dir:attribute-def:name4=value");
        mappings.add("urn:oasis:names:tc:SAML:2.0:attrname-format:uri|name5=\"static value\"");

        Map<String, String> mappedAttributes = SAML2Utils.getMappedAttributes(mappings);

        assertThat(mappedAttributes).isNotNull().hasSize(5);
        assertThat(mappedAttributes).containsEntry("name1", "value");
        assertThat(mappedAttributes).containsEntry("name2", "\"static value\"");
        assertThat(mappedAttributes).containsEntry("name3", "\"static cn=value\"");
        assertThat(mappedAttributes).containsEntry("urn:oasis:names:tc:SAML:2.0:attrname-format:uri|urn:mace:dir:attribute-def:name4", "value");
        assertThat(mappedAttributes).containsEntry("urn:oasis:names:tc:SAML:2.0:attrname-format:uri|name5", "\"static value\"");
    }

    public static Object[][] cookies() {
        String jsessionId = "JSESSIONID=testjsessionidvalue";
        String sessionCookie = "iPlanetDirectoryPro=r3RWxelZgS5tgL8Zgbn46-WfXjw."
                + "*AAJTSQACMDEAAlNLABxNK1hGSHkwL1lHRkhQdFlsVnIzWFpGYWVud2c9AAR0eXBlAANDVFMAAlMxAAA.*";
        return new Object[][]{
                {ImmutableMap.of("Cookie", singletonList(jsessionId))},
                {ImmutableMap.of("Cookie", singletonList(sessionCookie))},
                {ImmutableMap.of("Cookie", singletonList(String.join(";", jsessionId, sessionCookie)))},
                {ImmutableMap.of("Cookie", emptyList())},
                {null}
        };
    }

    /**
     * Perform processing of cookies and verify that no exceptions are thrown.
     * @param headers The set of headers that include 'cookie's
     */
    @ParameterizedTest
    @MethodSource("cookies")
    public void processCookiesTest(Map<String, List<?>> headers) {
        HttpServletResponse response = mockHttpServletResponse();
        HttpServletRequest request = mock(HttpServletRequest.class);
        SAML2Utils.processCookies(headers, request, response);
    }

    @Test
    void shouldVerifyAssertionConsumerServiceLocation() throws SAML2Exception {
        // Given
        String spEntityID = "testEntityId_1";
        String acsUrl = getBaseUrl() + "Consumer/metaAlias/sp1";
        createEntityDescriptor(getDefaultRealm(), spEntityID, acsUrl);
        // When
        assertThatCode(() -> SAML2Utils.verifyAssertionConsumerServiceLocation(getDefaultRealm(), spEntityID,
                mockHttpServletRequest(acsUrl), mockHttpServletResponse()))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldFailToVerifyAssertionConsumerServiceLocationGivenNoLocationMatch() throws SAML2Exception {
        assertThatThrownBy(() -> {
            // Given
            String spEntityID = "testEntityId_2";
            HttpServletRequest request = mockHttpServletRequest(getBaseUrl() + "Consumer/metaAlias/sp1");
            mockRequestDispatcher(request);
            createEntityDescriptor(getDefaultRealm(), spEntityID, getBaseUrl() + "AuthConsumer/metaAlias/sp1");
            // When
            SAML2Utils.verifyAssertionConsumerServiceLocation(
                    getDefaultRealm(), spEntityID, request, mockHttpServletResponse());
        })
                .hasMessageMatching("Invalid Assertion Consumer Location specified")
                .isInstanceOf(SAML2Exception.class);
    }

    private static void generateUrlCombinationTestCase(String[] baseUrls, String[] acsUrls, List<Object[]> params) {
        List<String> testList = new ArrayList<>();
        for (String path : baseUrls) {
            for (String acs : acsUrls) {
                testList.add(path + acs);
            }
        }
        for (String request : testList) {
            for (String acs: testList) {
                params.add(new Object[] { request, acs });
            }
        }
    }

    public static Object[][] spACSPass() {
        List<Object[]> params = new ArrayList<>();
        final String spACSURL = "Consumer/metaAlias/sp1";
        final String[] spACSURLs = new String[] { spACSURL, spACSURL + "?q=1", spACSURL + "?q=2", spACSURL + "?q2=1" };
        generateUrlCombinationTestCase( new String[] { "http://localhost:8080/am/" }, spACSURLs, params);
        generateUrlCombinationTestCase(new String[] { "http://localhost/am/", "http://localhost:80/am/" },
                spACSURLs, params);
        generateUrlCombinationTestCase(new String[] {"https://localhost/am/", "https://localhost:443/am/" },
                spACSURLs, params);
        return params.toArray(new Object[0][0]);
    }
    @ParameterizedTest
    @MethodSource("spACSPass")
    public void shouldVerifyAssertionConsumerServiceLocation(String requestUrl, String acsUrl)  throws SAML2Exception {
        // Given
        String spEntityID = String.format("testEntityId_1_%s_%s", requestUrl, acsUrl);
        createEntityDescriptor(getDefaultRealm(), spEntityID, acsUrl);

        // When
        assertThatCode(() -> SAML2Utils.verifyAssertionConsumerServiceLocation(getDefaultRealm(), spEntityID,
                mockHttpServletRequest(requestUrl), mockHttpServletResponse()))
                .doesNotThrowAnyException();
    }

    public static Object[][] spACSFail() {
        final String spACSURL1 = getBaseUrl() + "Consumer/metaAlias/sp1";
        final String spACSURL2 = getBaseUrl() + "AuthConsumer/metaAlias/sp1";
        final String wrongHostRequestACSURL1 = "http://otherhost/am/" + "Consumer/metaAlias/sp1";
        final String wrongHostRequestACSURL2 = "http://otherhost/am/" + "AuthConsumer/metaAlias/sp1";
        return new Object[][]{
                { spACSURL1, spACSURL2},
                { wrongHostRequestACSURL1, spACSURL1 },
                { wrongHostRequestACSURL1, spACSURL2 },
                { spACSURL2, spACSURL1 },
                { wrongHostRequestACSURL2, spACSURL1 },
                { wrongHostRequestACSURL2, spACSURL2 }
        };
    }
    @ParameterizedTest
    @MethodSource("spACSFail")
    public void shouldFailToVerifyAssertionConsumerServiceLocationGivenNoLocationMatch(
            String requestURL, String acsUrl) {
        assertThatThrownBy(() -> {
            // Given
            String spEntityID = String.format("testEntityId_2_%s_%s", requestURL, acsUrl);
            HttpServletRequest request = mockHttpServletRequest(requestURL);
            mockRequestDispatcher(request);
            createEntityDescriptor(getDefaultRealm(), spEntityID, acsUrl);

            // When
            SAML2Utils.verifyAssertionConsumerServiceLocation(
                    getDefaultRealm(), spEntityID, request, mockHttpServletResponse());
        })
                .isInstanceOf(SAML2Exception.class)
                .hasMessageMatching("Invalid Assertion Consumer Location specified");
    }

    @Test
    void shouldFailToVerifyAssertionConsumerServiceLocationGivenEmptyRequestUrl() throws SAML2Exception {
        assertThatThrownBy(() -> {
            // Given
            HttpServletRequest request = mock(HttpServletRequest.class);
            // When
            SAML2Utils.verifyAssertionConsumerServiceLocation(
                    getDefaultRealm(), "testEntityId_3", request, mockHttpServletResponse());
        })
                .isInstanceOf(IllegalStateException.class)
                .hasMessageMatching("Request URL in request cannot be null");
    }

    @Test
    void shouldConvertSetToMap() {
        var items = Set.of(
            "name=forgerock",
            "forceauth=true",
            "key=val1=val2",
            "invalid"
        );
        var output = SAML2Utils.setToMap(items);
        assertThat(output).hasSize(3);
        assertThat(output).containsEntry("name", "forgerock");
        assertThat(output).containsEntry("forceauth", "true");
        assertThat(output).containsEntry("key", "val1=val2");
        assertThat(output.containsKey("invalid")).isFalse();
    }

    private static String getBaseUrl() {
        return "http://localhost:8080/am/";
    }

    private String getDefaultRealm() {
        return "/";
    }

    private void mockRequestDispatcher(HttpServletRequest request) {
        RequestDispatcher requestDispatcher = mock(RequestDispatcher.class);
        given(request.getRequestDispatcher("/saml2/jsp/saml2error.jsp?errorcode=invalidACSLocation" +
                "&httpstatuscode=400&errormessage=Invalid%20Assertion%20Consumer%20Location%20specified"))
                .willReturn(requestDispatcher);
    }

    private HttpServletResponse mockHttpServletResponse() {
        return mock(HttpServletResponse.class);
    }

    private HttpServletRequest mockHttpServletRequest(String requestUrl) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        given(request.getRequestURL()).willReturn(new StringBuffer(requestUrl));
        return request;
    }

    private void createEntityDescriptor(String realm, String spEntityID, String acsUrl) throws SAML2MetaException {
        SAML2MetaManager saml2MetaManager = SAML2Utils.getSAML2MetaManager();
        EntityDescriptorElement entityDescriptorElement =
                createTestEntityDescriptorElement(spEntityID, acsUrl);
        saml2MetaManager.createEntityDescriptor(
                MetadataUpdateType.CREATE, realm, entityDescriptorElement
        );
    }

    private EntityDescriptorElement createTestEntityDescriptorElement(String spEntityID, String acsUrl) {
        SPSSODescriptorType spssoDescriptorType = new SPSSODescriptorType();
        spssoDescriptorType.setExtensions(new ExtensionsType());
        IndexedEndpointType indexedEndpointType = new IndexedEndpointType();
        indexedEndpointType.setLocation(acsUrl);
        spssoDescriptorType.getAssertionConsumerService().add(indexedEndpointType);
        EntityDescriptorElement entityDescriptorElement = new EntityDescriptorElement(new EntityDescriptorType());
        entityDescriptorElement.getValue()
                .getRoleDescriptorOrIDPSSODescriptorOrSPSSODescriptor().add(spssoDescriptorType);
        entityDescriptorElement.getValue().setEntityID(spEntityID);
        return entityDescriptorElement;
    }

    @Test
    void testParseSamlFragment() throws Exception {
        List<Node> nodes = SAML2Utils.parseSAMLFragment("<saml:Extension>foo</saml:Extension><samlp:Artifact/>");
        assertThat(nodes).hasSize(2);
        assertThat(nodes).allMatch(Element.class::isInstance);
        assertThat(nodes.get(0).getLocalName()).isEqualTo("Extension");
        assertThat(nodes.get(0).getNamespaceURI()).isEqualTo("urn:oasis:names:tc:SAML:2.0:assertion");
        assertThat(nodes.get(0).getTextContent()).isEqualTo("foo");
        assertThat(nodes.get(1).getLocalName()).isEqualTo("Artifact");
        assertThat(nodes.get(1).getNamespaceURI()).isEqualTo("urn:oasis:names:tc:SAML:2.0:protocol");
    }

    @Test
    void shouldFailToVerifyResponseGivenPaosBindingAndNothingSigned() throws Exception {
        // Given
        setUpVerifyResponseMocks();

        // When - Then
        assertThatThrownBy(() -> SAML2Utils.verifyResponse(mockHttpServletRequest("https://sp.example.com/Consumer"),
                mockHttpServletResponse(), unsignedResponse(), DEFAULT_REALM, SP_ENTITY_ID, SAML2Constants.PAOS))
                .isInstanceOf(SAML2Exception.class)
                .hasMessage(SAML2Utils.bundle.getString("assertionNotSigned"));
    }

    @Test
    void shouldVerifyResponseGivenPaosBindingAndSignedResponse() throws Exception {
        // Given
        SAML2MetaManager metaManager = setUpVerifyResponseMocks();
        Response signedResponse = mock(Response.class);
        stubCommonResponseBehaviour(signedResponse, unsignedAssertion());
        given(signedResponse.isSigned()).willReturn(true);
        given(signedResponse.isSignatureValid(any())).willReturn(true);
        given(metaManager.getIDPSSODescriptor(DEFAULT_REALM, IDP_ENTITY_ID)).willReturn(new IDPSSODescriptorType());
        cacheSigningVerificationCertificate(IDP_ENTITY_ID);

        // When
        Map smap = SAML2Utils.verifyResponse(mockHttpServletRequest("https://sp.example.com/Consumer"),
                mockHttpServletResponse(), signedResponse, DEFAULT_REALM, SP_ENTITY_ID, SAML2Constants.PAOS);

        // Then — a signed response protects the enclosed assertion even when the assertion itself is unsigned
        assertThat(smap).isNotNull();
        assertThat(smap.get(SAML2Constants.POST_ASSERTION)).isNotNull();
    }

    @Test
    void shouldVerifyResponseGivenPaosBindingAndSignedAssertion() throws Exception {
        // Given
        SAML2MetaManager metaManager = setUpVerifyResponseMocks();
        Response response = mock(Response.class);
        Assertion signedAssertion = mock(Assertion.class);
        stubCommonResponseBehaviour(response, signedAssertion);
        stubCommonAssertionBehaviour(signedAssertion);
        given(signedAssertion.isSigned()).willReturn(true);
        given(signedAssertion.isSignatureValid(any())).willReturn(true);
        given(metaManager.getIDPSSODescriptor(DEFAULT_REALM, IDP_ENTITY_ID)).willReturn(new IDPSSODescriptorType());
        cacheSigningVerificationCertificate(IDP_ENTITY_ID);

        // When
        Map smap = SAML2Utils.verifyResponse(mockHttpServletRequest("https://sp.example.com/Consumer"),
                mockHttpServletResponse(), response, DEFAULT_REALM, SP_ENTITY_ID, SAML2Constants.PAOS);

        // Then — a signed assertion satisfies the POST-signature rule the ECP profile inherits
        assertThat(smap).isNotNull();
        assertThat(smap.get(SAML2Constants.POST_ASSERTION)).isNotNull();
    }

    @Test
    void shouldVerifyResponseGivenArtifactBindingAndNothingSigned() throws Exception {
        // Given
        setUpVerifyResponseMocks();

        // When
        Map smap = SAML2Utils.verifyResponse(mockHttpServletRequest("https://sp.example.com/Consumer"),
                mockHttpServletResponse(), unsignedResponse(), DEFAULT_REALM, SP_ENTITY_ID, SAML2Constants.HTTP_ARTIFACT);

        // Then — the artifact binding has never required a signature, and is unchanged
        assertThat(smap).isNotNull();
        assertThat(smap.get(SAML2Constants.POST_ASSERTION)).isNotNull();
    }

    private static final String SP_ENTITY_ID = "openam-saml2-sp";
    private static final String IDP_ENTITY_ID = "openam-saml2-idp";
    private static final String DEFAULT_REALM = "/";
    private static final String ACS_URL = "http://openam.example.com:8080/openam/Consumer/metaAlias/sp";

    private SAML2MetaManager originalMetaManager;

    private SAML2MetaManager setUpVerifyResponseMocks() throws Exception {
        SPCache.isFedlet = true;
        SPCache.assertionByIDCache.clear();
        originalMetaManager = SAML2Utils.getSAML2MetaManager();
        SAML2MetaManager metaManager = mock(SAML2MetaManager.class);
        given(metaManager.getSPSSOConfig(DEFAULT_REALM, SP_ENTITY_ID)).willReturn(null);
        given(metaManager.getSPSSODescriptor(DEFAULT_REALM, SP_ENTITY_ID)).willReturn(spDescriptor());
        given(metaManager.isTrustedProvider(DEFAULT_REALM, SP_ENTITY_ID, IDP_ENTITY_ID)).willReturn(true);
        given(metaManager.getAllRemoteIdentityProviderEntities(DEFAULT_REALM)).willReturn(List.of(IDP_ENTITY_ID));
        setStaticFieldValue(SAML2Utils.class, "saml2MetaManager", metaManager);
        return metaManager;
    }

    private void stubCommonResponseBehaviour(Response response, Assertion assertion) throws SAML2Exception {
        given(response.getID()).willReturn("response-id");
        given(response.getInResponseTo()).willReturn(null);
        given(response.getIssuer()).willReturn(responseIssuer());
        given(response.getStatus()).willReturn(successStatus());
        given(response.getAssertion()).willReturn(List.of(assertion));
        given(response.getEncryptedAssertion()).willReturn(null);
    }

    private void stubCommonAssertionBehaviour(Assertion assertion) throws SAML2Exception {
        given(assertion.getID()).willReturn("assertion-id");
        given(assertion.getIssuer()).willReturn(assertionIssuer());
        given(assertion.getConditions()).willReturn(conditions());
        given(assertion.getSubject()).willReturn(subject());
        given(assertion.getAuthnStatements()).willReturn(List.of(authnStatement()));
    }

    private Response unsignedResponse() throws SAML2Exception {
        Date now = new Date();
        Date notOnOrAfter = new Date(now.getTime() + 600_000);

        SubjectConfirmationData subjectConfirmationData = new SubjectConfirmationDataImpl();
        subjectConfirmationData.setRecipient(ACS_URL);
        subjectConfirmationData.setNotOnOrAfter(notOnOrAfter);

        SubjectConfirmation subjectConfirmation = new SubjectConfirmationImpl();
        subjectConfirmation.setMethod(SAML2Constants.SUBJECT_CONFIRMATION_METHOD_BEARER);
        subjectConfirmation.setSubjectConfirmationData(subjectConfirmationData);

        Subject subject = new SubjectImpl();
        subject.setSubjectConfirmation(List.of(subjectConfirmation));

        AuthnContext authnContext = new AuthnContextImpl();
        authnContext.setAuthnContextClassRef(SAML2Constants.CLASSREF_PASSWORD_PROTECTED_TRANSPORT);

        AuthnStatement authnStatement = new AuthnStatementImpl();
        authnStatement.setAuthnContext(authnContext);
        authnStatement.setSessionIndex("session-index");

        AudienceRestriction audienceRestriction = new AudienceRestrictionImpl();
        audienceRestriction.setAudience(List.of(SP_ENTITY_ID));
        Conditions conditions = new ConditionsImpl();
        conditions.setAudienceRestrictions(List.of(audienceRestriction));
        conditions.setNotOnOrAfter(notOnOrAfter);

        AssertionImpl assertion = new AssertionImpl();
        assertion.setID("assertion-id");
        assertion.setVersion("2.0");
        assertion.setIssuer(assertionIssuer());
        assertion.setConditions(conditions);
        assertion.setSubject(subject);
        assertion.setAuthnStatements(List.of(authnStatement));

        ResponseImpl response = new ResponseImpl();
        response.setID("response-id");
        response.setIssuer(responseIssuer());
        response.setStatus(successStatus());
        response.setAssertion(List.of((com.sun.identity.saml2.assertion.Assertion) assertion));
        return response;
    }

    private static Issuer responseIssuer() throws SAML2Exception {
        Issuer issuer = new IssuerImpl();
        issuer.setValue(IDP_ENTITY_ID);
        return issuer;
    }

    private static Issuer assertionIssuer() throws SAML2Exception {
        Issuer issuer = new IssuerImpl();
        issuer.setValue(IDP_ENTITY_ID);
        return issuer;
    }

    private static Status successStatus() throws SAML2Exception {
        StatusCode statusCode = new StatusCodeImpl();
        statusCode.setValue(SAML2Constants.SUCCESS);
        Status status = new StatusImpl();
        status.setStatusCode(statusCode);
        return status;
    }

    private static Conditions conditions() throws SAML2Exception {
        AudienceRestriction audienceRestriction = new AudienceRestrictionImpl();
        audienceRestriction.setAudience(List.of(SP_ENTITY_ID));
        Conditions conditions = new ConditionsImpl();
        conditions.setAudienceRestrictions(List.of(audienceRestriction));
        conditions.setNotOnOrAfter(new Date(System.currentTimeMillis() + 600_000));
        return conditions;
    }

    private static Subject subject() throws SAML2Exception {
        SubjectConfirmationData subjectConfirmationData = new SubjectConfirmationDataImpl();
        subjectConfirmationData.setRecipient(ACS_URL);
        subjectConfirmationData.setNotOnOrAfter(new Date(System.currentTimeMillis() + 600_000));

        SubjectConfirmation subjectConfirmation = new SubjectConfirmationImpl();
        subjectConfirmation.setMethod(SAML2Constants.SUBJECT_CONFIRMATION_METHOD_BEARER);
        subjectConfirmation.setSubjectConfirmationData(subjectConfirmationData);

        Subject subject = new SubjectImpl();
        subject.setSubjectConfirmation(List.of(subjectConfirmation));
        return subject;
    }

    private static AuthnStatement authnStatement() throws SAML2Exception {
        AuthnContext authnContext = new AuthnContextImpl();
        authnContext.setAuthnContextClassRef(SAML2Constants.CLASSREF_PASSWORD_PROTECTED_TRANSPORT);

        AuthnStatement authnStatement = new AuthnStatementImpl();
        authnStatement.setAuthnContext(authnContext);
        authnStatement.setSessionIndex("session-index");
        return authnStatement;
    }

    private Assertion unsignedAssertion() throws SAML2Exception {
        AssertionImpl assertion = new AssertionImpl();
        assertion.setID("assertion-id");
        assertion.setVersion("2.0");
        assertion.setIssuer(assertionIssuer());
        assertion.setConditions(conditions());
        assertion.setSubject(subject());
        assertion.setAuthnStatements(List.of(authnStatement()));
        return (com.sun.identity.saml2.assertion.Assertion) assertion;
    }

    private SPSSODescriptorType spDescriptor() {
        SPSSODescriptorType spDescriptor = new SPSSODescriptorType();
        spDescriptor.setWantAssertionsSigned(false);
        IndexedEndpointType acs = new IndexedEndpointType();
        acs.setLocation(ACS_URL);
        spDescriptor.getAssertionConsumerService().add(acs);
        return spDescriptor;
    }

    /**
     * KeyUtil.getVerificationCerts consults a static cache keyed by (entityId, role, realm) before reading the
     * IdP metadata's KeyDescriptors, so seeding the cache with a certificate lets the signature-verification
     * paths in verifyResponse run without constructing signed JAXB metadata. The certificate is never inspected
     * because the signature-validity check is stubbed on the mocked response/assertion.
     */
    private void cacheSigningVerificationCertificate(String idpEntityId) throws Exception {
        Class<?> cacheKeyClass = Class.forName("com.sun.identity.saml2.key.KeyUtil$CacheKey");
        Constructor<?> cacheKeyConstructor = cacheKeyClass.getDeclaredConstructor(String.class, String.class,
                String.class);
        cacheKeyConstructor.setAccessible(true);
        Object cacheKey = cacheKeyConstructor.newInstance(idpEntityId, SAML2Constants.IDP_ROLE, DEFAULT_REALM);

        Field sigHashField = KeyUtil.class.getDeclaredField("sigHash");
        sigHashField.setAccessible(true);
        Map<Object, Set<X509Certificate>> sigHash = (Map<Object, Set<X509Certificate>>) sigHashField.get(null);
        sigHash.put(cacheKey, Set.of(mock(X509Certificate.class)));
    }

    private static void setStaticFieldValue(Class<?> clazz, String fieldName, Object value) throws Exception {
        Field field = clazz.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(null, value);
    }

    @AfterEach
    void resetVerifyResponseMocks() throws Exception {
        SPCache.isFedlet = false;
        KeyUtil.clear();
        if (originalMetaManager != null) {
            setStaticFieldValue(SAML2Utils.class, "saml2MetaManager", originalMetaManager);
            originalMetaManager = null;
        }
    }
}
