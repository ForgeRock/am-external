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
 * Copyright 2015-2026 Ping Identity Corporation.
 */
package org.forgerock.am.saml2.impl;

import static com.sun.identity.saml2.common.SAML2Constants.RELAY_STATE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.forgerock.am.saml2.impl.Saml2ClientConstants.AM_LOCATION_COOKIE;
import static org.forgerock.am.saml2.impl.Saml2ClientConstants.ERROR_CODE_PARAM_KEY;
import static org.forgerock.am.saml2.impl.Saml2ClientConstants.ERROR_MESSAGE_PARAM_KEY;
import static org.forgerock.am.saml2.impl.Saml2ClientConstants.ERROR_PARAM_KEY;
import static org.forgerock.am.saml2.impl.Saml2ClientConstants.RESPONSE_KEY;
import static org.forgerock.http.util.Uris.urlEncodeQueryParameterNameOrValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.http.NameValuePair;
import org.apache.http.client.utils.URLEncodedUtils;
import org.forgerock.util.encode.Base64url;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.sun.identity.federation.common.FSUtils;
import com.sun.identity.plugin.monitoring.MonitorManager;
import com.sun.identity.saml.common.SAMLUtils;
import com.sun.identity.saml2.assertion.Assertion;
import com.sun.identity.saml2.assertion.Subject;
import com.sun.identity.saml2.common.SAML2Constants;
import com.sun.identity.saml2.common.SAML2FailoverUtils;
import com.sun.identity.saml2.common.SAML2Utils;
import com.sun.identity.saml2.meta.SAML2MetaManager;
import com.sun.identity.saml2.meta.SAML2MetaUtils;
import com.sun.identity.saml2.profile.ResponseInfo;
import com.sun.identity.saml2.profile.SPACSUtils;

public class Saml2ProxyTest {

    private static final String AUTH_INDEX_TYPE_PARAM = "authIndexType";
    private static final String AUTH_INDEX_TYPE = "test";
    private static final String AUTH_INDEX_VALUE_PARAM = "authIndexValue";
    private static final String AUTH_INDEX_VALUE = "true";
    private static final String QUERY_PARAMS = AUTH_INDEX_TYPE_PARAM + "=" + AUTH_INDEX_TYPE + "&"
            + AUTH_INDEX_VALUE_PARAM + "=" + AUTH_INDEX_VALUE;
    private static final String COOKIE_LOCATION = "/openam/XUI/#login?" + QUERY_PARAMS;
    private static final String KEY = "key";
    private static final String RELAY_STATE_VALUE = "testRelayState";
    private Cookie[] validCookies;
    private static final Optional<String> LOCAL_AUTH_URL = Optional.ofNullable(null);

    @BeforeEach
    void setUp() {
        validCookies = new Cookie[1];
        validCookies[0] = new Cookie(AM_LOCATION_COOKIE, Base64url.encode(COOKIE_LOCATION));
    }

    @Test
    void shouldCreateValidUrlFromDataViaPOST() {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getCookies()).willReturn(validCookies);
        given(mockRequest.getMethod()).willReturn("POST");

        //when
        String result = Saml2Proxy.getUrlWithKey(mockRequest, KEY, RELAY_STATE_VALUE, LOCAL_AUTH_URL);

        //then
        assertThat(result).contains(COOKIE_LOCATION);
        assertThat(result).contains(RESPONSE_KEY + "=" + KEY);
        assertThat(result).contains(ERROR_PARAM_KEY + "=" + "false");
        assertThat(result).contains(RELAY_STATE + "=" + RELAY_STATE_VALUE);
    }

    @Test
    void shouldAddQueryParamsToLocalAuthUrl() {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getCookies()).willReturn(validCookies);
        Optional<String> localAuthUrl = Optional.of("http://local.test.me");

        //when
        String result = Saml2Proxy.getUrlWithKey(mockRequest, KEY, RELAY_STATE_VALUE, localAuthUrl);

        //then
        assertThat(result).contains(localAuthUrl.get());
        assertThat(result).contains(RESPONSE_KEY + "=" + KEY);
        assertThat(result).contains(ERROR_PARAM_KEY + "=" + "false");
        assertThat(result).contains(RELAY_STATE + "=" + RELAY_STATE_VALUE);
        assertThat(result).contains("?" + QUERY_PARAMS);
    }

    @Test
    void shouldCorrectlyAppendQueryParamsToLocalAuthUrlWithParams() throws MalformedURLException,
            URISyntaxException {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getCookies()).willReturn(validCookies);
        String localAuthUrlParams = "?existingParam1=123&existingParam2=two";
        Optional<String> localAuthUrl = Optional.of("http://local.test.me" + localAuthUrlParams);

        //when
        URL result = new URL(Saml2Proxy.getUrlWithKey(mockRequest, KEY, RELAY_STATE_VALUE, localAuthUrl));

        //then
        Map<String, String> expectedParams = Map.of(
                "existingParam1", "123",
                "existingParam2", "two",
                RESPONSE_KEY, KEY,
                ERROR_PARAM_KEY, "false",
                RELAY_STATE, RELAY_STATE_VALUE,
                AUTH_INDEX_TYPE_PARAM, AUTH_INDEX_TYPE,
                AUTH_INDEX_VALUE_PARAM, AUTH_INDEX_VALUE);
        verifyURL(result, "http", "local.test.me", expectedParams);
    }

    @Test
    void shouldNotAddQueryParamsToLocalAuthUrlIfNoParams() throws MalformedURLException, URISyntaxException {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        String urlNoParams = "/am/XUI/#test";
        Cookie[] cookies = {new Cookie(AM_LOCATION_COOKIE, Base64url.encode(urlNoParams))};
        given(mockRequest.getCookies()).willReturn(cookies);
        Optional<String> localAuthUrl = Optional.of("http://local.test.me");

        //when
        URL result = new URL(Saml2Proxy.getUrlWithKey(mockRequest, KEY, RELAY_STATE_VALUE, localAuthUrl));

        //then
        Map<String, String> expectedParams = Map.of(
                RESPONSE_KEY, KEY,
                ERROR_PARAM_KEY, "false",
                RELAY_STATE, RELAY_STATE_VALUE);
        verifyURL(result, "http", "local.test.me", expectedParams);
    }

    @Test
    void shouldCreateValidUrlFromDataViaGET() {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getCookies()).willReturn(validCookies);
        given(mockRequest.getMethod()).willReturn("GET");

        //when
        String result = Saml2Proxy.getUrlWithKey(mockRequest, KEY, RELAY_STATE_VALUE, LOCAL_AUTH_URL);

        //then
        assertThat(result).contains(COOKIE_LOCATION);
        assertThat(result).contains(RESPONSE_KEY + "=" + KEY);
        assertThat(result).contains(ERROR_PARAM_KEY + "=" + "false");
        assertThat(result).contains(RELAY_STATE + "=" + RELAY_STATE_VALUE);
    }

    @Test
    void shouldErrorDueToEmptyAuthenticationStepCookiePOST() {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getMethod()).willReturn("POST");

        //when - then
        assertThatThrownBy(() -> Saml2Proxy.getUrlWithKey(mockRequest, KEY, null, LOCAL_AUTH_URL))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldErrorDueToEmptyAuthenticationStepCookieGET() {

        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getMethod()).willReturn("GET");

        //when - then
        assertThatThrownBy(() -> Saml2Proxy.getUrlWithKey(mockRequest, KEY, null, LOCAL_AUTH_URL))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldCreateDefaultErrorHTMLPostFromDataViaPOST() {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getCookies()).willReturn(validCookies);
        given(mockRequest.getMethod()).willReturn("POST");
        String errorType = "200";

        //when
        String response = Saml2Proxy.getUrlWithError(mockRequest, errorType);

        //then
        assertThat(response).contains(urlEncodeQueryParameterNameOrValue(Saml2Proxy.DEFAULT_ERROR_MESSAGE));
    }

    @Test
    void shouldCreateDefaultErrorHTMLPostFromDataViaGET() {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getCookies()).willReturn(validCookies);
        given(mockRequest.getMethod()).willReturn("POST");
        String errorType = "200";

        //when
        String url = Saml2Proxy.getUrlWithError(mockRequest, errorType);

        //then
        assertThat(url).contains(urlEncodeQueryParameterNameOrValue(Saml2Proxy.DEFAULT_ERROR_MESSAGE));
    }

    @Test
    void shouldCreateErrorHTMLPostFromDataViaPOST() {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getCookies()).willReturn(validCookies);
        given(mockRequest.getMethod()).willReturn("POST");
        String errorType = "200";
        given(mockRequest.getParameter(SAML2Constants.SAML_RESPONSE)).willReturn("SAMLResponse");

        //when
        String result = Saml2Proxy.getUrlWithError(mockRequest, errorType, "messageDetail");

        //then
        assertThat(result).contains(COOKIE_LOCATION);
        assertThat(result).contains("&" + ERROR_PARAM_KEY + "=" + true);
        assertThat(result).contains("&" + ERROR_CODE_PARAM_KEY + "=" + errorType);
        assertThat(result).contains("&" + ERROR_MESSAGE_PARAM_KEY + "=" + "messageDetail");
    }

    @Test
    void shouldCreateErrorHTMLPostFromDataViaGET() {
        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getCookies()).willReturn(validCookies);
        given(mockRequest.getMethod()).willReturn("GET");
        String errorType = "200";

        //when
        String result = Saml2Proxy.getUrlWithError(mockRequest, errorType, "MyMessage");

        //then
        assertThat(result).contains(COOKIE_LOCATION);
        assertThat(result).contains("&" + ERROR_PARAM_KEY + "=" + true);
        assertThat(result).contains("&" + ERROR_CODE_PARAM_KEY + "=" + errorType);
        assertThat(result).contains("&" + ERROR_MESSAGE_PARAM_KEY + "=" + "MyMessage");
    }

    @Test
    void shouldCreateErrorHTMLPostFromDataWithMessage() {

        //given
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        given(mockRequest.getCookies()).willReturn(validCookies);
        given(mockRequest.getMethod()).willReturn("POST");
        String errorType = "200";

        //when
        String result = Saml2Proxy.getUrlWithError(mockRequest, errorType, "MyMessage");

        //then
        assertThat(result).contains(COOKIE_LOCATION);
        assertThat(result).contains("&" + ERROR_PARAM_KEY + "=" + true);
        assertThat(result).contains("&" + ERROR_CODE_PARAM_KEY + "=" + errorType);
        assertThat(result).contains("&" + ERROR_MESSAGE_PARAM_KEY + "=" + "MyMessage");
    }

    private void verifyURL(URL result, String expectedProtocol, String expectedHost,
                           Map<String, String> expectedParams) throws URISyntaxException {
        assertThat(result.getProtocol()).isEqualTo(expectedProtocol);
        assertThat(result.getHost()).isEqualTo(expectedHost);
        List<NameValuePair> params = URLEncodedUtils.parse(result.toURI(), StandardCharsets.UTF_8);
        assertThat(params).hasSize(expectedParams.size());
        params.stream().forEach(param -> assertThat(param.getValue()).isEqualTo(expectedParams.get(param.getName())));
        assertThat(result.getPath()).isNullOrEmpty();
        assertThat(result.getRef()).isNullOrEmpty();
    }

    @Test
    void shouldApplyOneTimeUseProtectionForPaosBinding() throws Exception {
        // Given
        try (MockedStatic<SAMLUtils> samlUtilsMock = mockStatic(SAMLUtils.class);
             MockedStatic<FSUtils> fsUtilsMock = mockStatic(FSUtils.class);
             MockedStatic<SAML2MetaUtils> saml2MetaUtilsMock = mockStatic(SAML2MetaUtils.class);
             MockedStatic<SAML2Utils> saml2UtilsMock = mockStatic(SAML2Utils.class);
             MockedStatic<SPACSUtils> spacsUtilsMock = mockStatic(SPACSUtils.class);
             MockedStatic<SAML2FailoverUtils> saml2FailoverUtilsMock = mockStatic(SAML2FailoverUtils.class);
             MockedStatic<MonitorManager> monitorManagerMock = mockStatic(MonitorManager.class)) {

            String spEntityId = "testSpEntityId";
            String metaAlias = "testMetaAlias";
            String realm = "testRealm";
            String relayStateUrl = "https://sp.example.com/relay";

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            given(mockRequest.getRequestURL()).willReturn(new StringBuffer(
                    "https://sp.example.com/openam/Consumer/metaAlias/testMetaAlias"));
            given(mockRequest.getCookies()).willReturn(validCookies);
            HttpServletResponse mockResponse = mock(HttpServletResponse.class);

            SAML2MetaManager metaManager = mock(SAML2MetaManager.class);
            when(metaManager.getEntityByMetaAlias(any())).thenReturn(spEntityId);
            saml2UtilsMock.when(SAML2Utils::getSAML2MetaManager).thenReturn(metaManager);

            saml2MetaUtilsMock.when(() -> SAML2MetaUtils.getMetaAliasByUri(anyString())).thenReturn(metaAlias);
            saml2MetaUtilsMock.when(() -> SAML2MetaUtils.getRealmByMetaAlias(metaAlias)).thenReturn(realm);

            ResponseInfo responseInfo = mock(ResponseInfo.class);
            given(responseInfo.getProfileBinding()).willReturn(SAML2Constants.PAOS);
            given(responseInfo.getRelayState()).willReturn(null);
            spacsUtilsMock.when(() -> SPACSUtils.getResponse(any(), any(), any(), any(), any()))
                    .thenReturn(responseInfo);

            Map smap = mockSamlMap("idpEntityId");
            Assertion assertion = (Assertion) smap.get(SAML2Constants.POST_ASSERTION);
            when(assertion.getID()).thenReturn("testEcpAssertionId");

            saml2UtilsMock.when(() -> SAML2Utils.verifyResponse(mockRequest, mockResponse,
                            responseInfo.getResponse(), realm, spEntityId, responseInfo.getProfileBinding()))
                    .thenReturn(smap);

            spacsUtilsMock.when(() -> SPACSUtils.getRelayState(any(), any(), any(), any()))
                    .thenReturn(relayStateUrl);
            spacsUtilsMock.when(() -> SPACSUtils.getAttributeValueFromSPSSOConfig(any(), any(), any(), any()))
                    .thenReturn(null);

            // When
            Saml2Proxy.processSamlResponse(mockRequest, mockResponse);

            // Then — PAOS responses get the same one-time-use replay protection as POST
            saml2FailoverUtilsMock.verify(() -> SAML2FailoverUtils.saveSAML2TokenWithoutSecondaryKey(
                    "testEcpAssertionId", SAML2Constants.ONETIME, 123L));

            ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
            verify(mockResponse).sendRedirect(urlCaptor.capture());
            assertThat(urlCaptor.getValue()).startsWith(COOKIE_LOCATION).contains(RESPONSE_KEY + "=");
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Map mockSamlMap(String idpEntityId) {
        Subject subject = mock(Subject.class);
        Assertion assertion = mock(Assertion.class);
        var issuer = mock(com.sun.identity.saml2.assertion.Issuer.class);
        when(assertion.getIssuer()).thenReturn(issuer);
        when(issuer.getValue()).thenReturn(idpEntityId);

        Map smap = new java.util.HashMap();
        smap.put(SAML2Constants.AUTHN_REQUEST, null);
        smap.put(SAML2Constants.SUBJECT, subject);
        smap.put(SAML2Constants.POST_ASSERTION, assertion);
        smap.put(SAML2Constants.NOTONORAFTER, 123456L);
        return smap;
    }

}
