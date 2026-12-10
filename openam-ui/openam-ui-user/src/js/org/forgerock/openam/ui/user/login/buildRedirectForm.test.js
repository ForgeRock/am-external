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

import { expect } from "chai";
import $ from "jquery";

import buildRedirectForm from "./buildRedirectForm";

/*
 * Regression tests for OPENAM-28983. RedirectCallback values (redirectUrl and redirectData keys/values)
 * must be preserved as literal form attributes and values.
 */
const QUOTE_BREAKOUT_URL = "https://idp.example.com/sso' onsubmit='window.__pwned=1";
const DOUBLE_QUOTE_BREAKOUT_URL = "https://idp.example.com/sso\" onsubmit=\"window.__pwned=4";
const SCRIPT_TAG_URL = "x'><script>window.__pwned=6</script>";
const ELEMENT_INJECTION_VALUE = "x'/><img src=x onerror='window.__pwned=2'/><input type='hidden";
const KEY_INJECTION_KEY = "k' type='text' autofocus onfocus='window.__pwned=5";

describe("org/forgerock/openam/ui/user/login/buildRedirectForm", () => {
    it("builds a POST form whose action and hidden inputs reflect the given values", () => {
        const form = buildRedirectForm("https://idp.example.com/sso", { SAMLRequest: "PHNhbWw+", RelayState: "abc123" });

        expect(form.is("form")).to.equal(true);
        expect(form.attr("action")).to.equal("https://idp.example.com/sso");
        expect(form.attr("method")).to.equal("POST");

        const inputs = form.children();
        expect(inputs).to.have.lengthOf(2);
        inputs.each((index, input) => {
            expect(input.tagName).to.equal("INPUT");
            expect($(input).attr("type")).to.equal("hidden");
            expect($(input).attr("aria-hidden")).to.equal("true");
        });
        expect(form.find("input[name='SAMLRequest']").val()).to.equal("PHNhbWw+");
        expect(form.find("input[name='RelayState']").val()).to.equal("abc123");
    });

    it("builds an empty form when there is no redirect data", () => {
        const form = buildRedirectForm("https://idp.example.com/sso", undefined);

        expect(form.attr("action")).to.equal("https://idp.example.com/sso");
        expect(form.children()).to.have.lengthOf(0);
    });

    context("redirect URL attribute handling", () => {
        it("covers single-quoted URL handling in legacy form construction", () => {
            // Verifies that the fixture has the expected legacy parsing behaviour. See OPENAM-28983.
            const legacyForm = $(`<form action='${QUOTE_BREAKOUT_URL}' method='POST'></form>`);

            expect(legacyForm.attr("onsubmit")).to.equal("window.__pwned=1");
            expect(legacyForm.attr("action")).to.not.equal(QUOTE_BREAKOUT_URL);
        });

        it("preserves a single-quoted URL as a literal value", () => {
            const form = buildRedirectForm(QUOTE_BREAKOUT_URL, {});

            expect(form.attr("action")).to.equal(QUOTE_BREAKOUT_URL);
            expect(form.attr("onsubmit")).to.equal(undefined);
            expect(form.prop("onsubmit")).to.equal(null);
        });

        it("preserves a double-quoted URL as a literal value", () => {
            const form = buildRedirectForm(DOUBLE_QUOTE_BREAKOUT_URL, {});

            expect(form.attr("action")).to.equal(DOUBLE_QUOTE_BREAKOUT_URL);
            expect(form.attr("onsubmit")).to.equal(undefined);
        });

        it("does not create elements from markup in the redirect URL", () => {
            const form = buildRedirectForm(SCRIPT_TAG_URL, {});

            expect(form.attr("action")).to.equal(SCRIPT_TAG_URL);
            expect(form.children()).to.have.lengthOf(0);
            expect(form.find("script")).to.have.lengthOf(0);
        });
    });

    context("redirect data handling", () => {
        it("covers structured value handling in legacy form construction", () => {
            // Verifies that the fixture has the expected legacy parsing behaviour. See OPENAM-28983.
            const legacyForm = $("<form></form>");
            legacyForm.append(`<input type='hidden' name='k' value='${ELEMENT_INJECTION_VALUE}' aria-hidden='true' />`);

            expect(legacyForm.find("img")).to.have.lengthOf(1);
            expect(legacyForm.find("img").attr("onerror")).to.equal("window.__pwned=2");
        });

        it("preserves structured characters in a data value", () => {
            const form = buildRedirectForm("https://idp.example.com/sso", { SAMLRequest: ELEMENT_INJECTION_VALUE });

            const inputs = form.children();
            expect(inputs).to.have.lengthOf(1);
            expect(inputs.eq(0).is("input[type='hidden']")).to.equal(true);
            expect(inputs.eq(0).attr("name")).to.equal("SAMLRequest");
            expect(inputs.eq(0).val()).to.equal(ELEMENT_INJECTION_VALUE);
            expect(form.find("img")).to.have.lengthOf(0);
        });

        it("preserves structured characters in a data key", () => {
            const form = buildRedirectForm("https://idp.example.com/sso", { [KEY_INJECTION_KEY]: "value" });

            const inputs = form.children();
            expect(inputs).to.have.lengthOf(1);
            expect(inputs.eq(0).attr("name")).to.equal(KEY_INJECTION_KEY);
            expect(inputs.eq(0).attr("type")).to.equal("hidden");
            expect(inputs.eq(0).attr("autofocus")).to.equal(undefined);
            expect(inputs.eq(0).attr("onfocus")).to.equal(undefined);
        });
    });
});
