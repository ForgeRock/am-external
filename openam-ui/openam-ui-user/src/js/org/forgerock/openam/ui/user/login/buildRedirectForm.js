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

import _ from "lodash";
import $ from "jquery";

/**
 * @module org/forgerock/openam/ui/user/login/buildRedirectForm
 * Builds the self-submitting form used to action a RedirectCallback POST redirect.
 *
 * RedirectCallback values are assigned directly as form attributes and input values.
 * See OPENAM-28983.
 * @param {string} redirectUrl The URL the form posts to.
 * @param {object} redirectData Key/value pairs to submit as hidden form fields.
 * @returns {jQuery} The constructed, detached form element.
 */
const buildRedirectForm = (redirectUrl, redirectData) => {
    const form = $("<form></form>").attr({
        action: redirectUrl,
        method: "POST"
    });
    _.each(redirectData, (value, key) => {
        form.append($("<input>").attr({
            type: "hidden",
            name: key,
            value,
            "aria-hidden": "true"
        }));
    });
    return form;
};

export default buildRedirectForm;
