package com.sap.sailing.domain.common;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

import com.sap.sailing.domain.common.racelog.tracking.DeviceMappingConstants;
import com.sap.sse.common.util.UrlHelper;

/**
 * Describes how a smartphone app other than Sail Insight is opened for a competitor who shall track with it. Organizers
 * invite competitors by e-mail or by QR code. These invitations always offer Sail Insight; the apps described by
 * objects of this class are offered in addition, so that competitors who already sail with another app that can deliver
 * its GPS fixes to this server can register with it in the same way.
 * <p>
 * An app is described by its name, as shown to organizers and competitors, and by one or two URL templates. A template
 * is an {@code https} URL of the app's provider, containing placeholders in its query or its fragment. Example for the
 * invitation of a single competitor:
 * 
 * <pre>
 * https://app.example.com/join#checkin={checkinUrl}
 * </pre>
 * 
 * <ul>
 * <li>The {@link #getInvitationUrlTemplate() invitation template} is used when a certain competitor or boat is invited.
 * Its only placeholder, {@link #CHECKIN_URL_PLACEHOLDER}, is replaced by the same check-in URL that Sail Insight
 * receives in its {@link DeviceMappingConstants#URL_CHECKIN_URL} parameter. See
 * {@link #getInvitationUrl(String, UrlHelper)}.</li>
 * <li>The optional {@link #getOpenRegattaUrlTemplate() open regatta template} is used when a link or QR code is shared
 * with which competitors register themselves for an open regatta. Its placeholders are spelled like the parameters of
 * Sail Insight's link for the same purpose. See
 * {@link #getOpenRegattaUrl(String, String, String, String, UrlHelper)}.</li>
 * </ul>
 * 
 * All of these URLs carry the regatta's registration secret to the app's provider. A template with its placeholders in
 * the fragment (after the {@code #}) keeps the secret away from the provider's web server because browsers do not
 * transmit the fragment.
 * <p>
 * Objects of this class can't be modified, but they can be invalid, e.g., because they were entered by an administrator
 * or received from a client. Use {@link #getProblems()} before storing or using them.
 * 
 * @see CompetitorAppLinksConfiguration
 */
public class CompetitorAppLink implements Serializable {
    /**
     * The reasons why a {@link CompetitorAppLink}, or a list of them, can't be used. User interfaces map these
     * constants to localized messages.
     */
    public static enum Problem {
        /**
         * The name is missing or has no visible character, is longer than
         * {@link CompetitorAppLink#MAXIMUM_NAME_LENGTH}, starts or ends with a space or contains control characters,
         * line or paragraph separators, controls that embed, override or isolate the direction of text, or half of a
         * character that needs two {@code char}s.
         */
        INVALID_NAME,

        /**
         * Another app in the same list has the same name, or the name is {@link CompetitorAppLink#SAIL_INSIGHT_NAME},
         * so users could not tell the apps apart. Names count as the same if they differ only in invisible characters,
         * in the kind or number of white space characters where they have white space, or in the case of the letters of
         * Latin-1 and Latin Extended-A. See {@link CompetitorAppLinksConfiguration#getProblems(Iterable)}.
         */
        DUPLICATE_NAME,

        /**
         * The template used to invite a single competitor is missing, malformed or longer than
         * {@link CompetitorAppLink#MAXIMUM_URL_TEMPLATE_LENGTH}, lacks
         * {@link CompetitorAppLink#CHECKIN_URL_PLACEHOLDER} or contains unknown placeholders.
         */
        INVALID_INVITATION_URL_TEMPLATE,

        /**
         * There is a template for open regattas, but it is malformed or longer than
         * {@link CompetitorAppLink#MAXIMUM_URL_TEMPLATE_LENGTH}, lacks a required placeholder or contains unknown ones.
         */
        INVALID_OPEN_REGATTA_URL_TEMPLATE;
    }

    private static final long serialVersionUID = -4313402222439628110L;

    public static final int MAXIMUM_NAME_LENGTH = 40;

    /**
     * Sail Insight's name in the dialogs with QR codes, which always offer it. No other app may have this name; see
     * {@link Problem#DUPLICATE_NAME}.
     */
    public static final String SAIL_INSIGHT_NAME = "Sail Insight";

    /**
     * More than a link needs. A much longer one would not fit into a QR code.
     */
    public static final int MAXIMUM_URL_TEMPLATE_LENGTH = 500;

    public static final String CHECKIN_URL_PLACEHOLDER = "{" + DeviceMappingConstants.URL_CHECKIN_URL + "}";
    public static final String SERVER_PLACEHOLDER = "{server}";
    public static final String REGATTA_NAME_PLACEHOLDER = "{regatta_name}";
    public static final String SECRET_PLACEHOLDER = "{" + DeviceMappingConstants.URL_SECRET + "}";
    public static final String EVENT_ID_PLACEHOLDER = "{" + DeviceMappingConstants.URL_EVENT_ID + "}";

    /**
     * At least one character, none of them a control character, a line or paragraph separator or a control that embeds,
     * overrides or isolates the direction of text
     */
    private static final String NAME_PATTERN = "[^\\x00-\\x1f\\x7f-\\x9f\\u2028\\u2029\\u202a-\\u202e\\u2066-\\u2069]+";

    /**
     * The content of a character class with all characters allowed in path, query and fragment of a URL; the "-" must
     * stay last, or else it would denote a range.
     */
    private static final String URL_CHARACTERS = "A-Za-z0-9._~!$&'()*+,;=:@/%-";

    /**
     * A number from 1 to 65535 without leading zeros
     */
    private static final String PORT_PATTERN = "(?:[1-9][0-9]{0,3}|[1-5][0-9]{4}|6[0-4][0-9]{3}|65[0-4][0-9]{2}"
            + "|655[0-2][0-9]|6553[0-5])";

    /**
     * Matches an {@code https} URL without user info in which curly braces occur only in the query or the fragment.
     * This pattern runs on the server as well as, compiled by GWT, in the browser. Therefore, it uses only syntax that
     * has the same meaning in Java and JavaScript. It contains no repeated group because Java matches those
     * recursively, so that a long text could cause a {@link StackOverflowError}.
     * <p>
     * The host must be a domain name, not an IP address: browsers take a host whose last label is a number for an IPv4
     * address, and refuse, e.g., {@code https://999.1.1.1/}. Labels that start with {@code xn--} are not checked for
     * valid Punycode, which a regular expression can't do.
     */
    private static final String URL_TEMPLATE_PATTERN = "(?!.*%(?![0-9A-Fa-f]{2}))" // "%" only as part of %HH
            + "https://(?![^/?#:]*(?:\\.\\.|\\.-|-\\.))" // no empty label, none starting or ending with "-"
            + "(?!(?:[^/?#:]*\\.)?(?:[0-9]+|0[xX][0-9A-Fa-f]*)(?:[/?#:]|$))" // not an IP address
            + "[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?(?::" + PORT_PATTERN + ")?" // host and port
            + "(?:/[" + URL_CHARACTERS + "]*)?" // path
            + "(?:\\?[?{}" + URL_CHARACTERS + "]*)?" // query
            + "(?:#[?{}" + URL_CHARACTERS + "]*)?"; // fragment

    // The following fields are deliberately not final because GWT RPC does not serialize final fields
    private String name;
    private String invitationUrlTemplate;
    private String openRegattaUrlTemplate;

    @Deprecated
    CompetitorAppLink() {
        // for GWT RPC serialization only
    }

    /**
     * Surrounding white space is removed from all parameters as by {@link String#trim()}. No parameter is checked here;
     * see {@link #getProblems()}.
     * 
     * @param openRegattaUrlTemplateOrNull
     *            {@code null} or an empty string if the app can't be used to register for an open regatta
     */
    public CompetitorAppLink(final String name, final String invitationUrlTemplate,
            final String openRegattaUrlTemplateOrNull) {
        this.name = trimToNull(name);
        this.invitationUrlTemplate = trimToNull(invitationUrlTemplate);
        this.openRegattaUrlTemplate = trimToNull(openRegattaUrlTemplateOrNull);
    }

    private static String trimToNull(final String textOrNull) {
        final String trimmed = textOrNull == null ? "" : textOrNull.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * @return the app's name as shown to organizers and competitors
     */
    public String getName() {
        return name;
    }

    public String getInvitationUrlTemplate() {
        return invitationUrlTemplate;
    }

    /**
     * @return {@code null} if this app can't be used to register for an open regatta; see also
     *         {@link #isSupportsOpenRegattas()}
     */
    public String getOpenRegattaUrlTemplate() {
        return openRegattaUrlTemplate;
    }

    /**
     * Tells whether competitors can use this app to register themselves for an open regatta, meaning that
     * {@link #getOpenRegattaUrl(String, String, String, String, UrlHelper)} may be called.
     */
    public boolean isSupportsOpenRegattas() {
        return openRegattaUrlTemplate != null;
    }

    /**
     * Constructs the URL that opens this app for one competitor or boat.
     * 
     * @param checkinUrl
     *            the complete and not additionally encoded check-in URL as documented in {@link DeviceMappingConstants}
     * @param urlHelper
     *            encodes the check-in URL so that it becomes the value of a single parameter
     */
    public String getInvitationUrl(final String checkinUrl, final UrlHelper urlHelper) {
        return expand(invitationUrlTemplate, CHECKIN_URL_PLACEHOLDER, checkinUrl, urlHelper);
    }

    /**
     * Constructs the URL that opens this app for registering for an open regatta. May be called only if
     * {@link #isSupportsOpenRegattas()} returns {@code true}. All parameters are passed as they are, without any
     * encoding.
     * 
     * @param serverUrl
     *            base URL of the server to register with
     * @param eventIdOrNull
     *            if {@code null}, the URL contains an empty value for the event ID
     * @param secret
     *            the regatta's registration secret
     */
    public String getOpenRegattaUrl(final String serverUrl, final String eventIdOrNull, final String regattaName,
            final String secret, final UrlHelper urlHelper) {
        // Encoding replaces all curly braces, so that no value inserted here can be mistaken for another placeholder
        final String withServer = expand(openRegattaUrlTemplate, SERVER_PLACEHOLDER, serverUrl, urlHelper);
        final String withEvent = expand(withServer, EVENT_ID_PLACEHOLDER, eventIdOrNull == null ? "" : eventIdOrNull,
                urlHelper);
        final String withRegatta = expand(withEvent, REGATTA_NAME_PLACEHOLDER, regattaName, urlHelper);
        return expand(withRegatta, SECRET_PLACEHOLDER, secret, urlHelper);
    }

    private static String expand(final String urlTemplate, final String placeholder, final String value,
            final UrlHelper urlHelper) {
        // The encoder writes a space as "+" and a plus sign as "%2B". An app may read the fragment of the link with a
        // decoder that leaves "+" as it is, whereas all decoders understand "%20".
        return urlTemplate.replace(placeholder, urlHelper.encodeQueryString(value).replace("+", "%20"));
    }

    /**
     * Checks this object. This works for any object, including those which a client sent with GWT RPC, where the
     * constructor that removes the white space is not used.
     * 
     * @return an empty set if this object can be stored and used
     */
    public Set<Problem> getProblems() {
        final Set<Problem> problems = EnumSet.noneOf(Problem.class);
        if (!isValidName()) {
            problems.add(Problem.INVALID_NAME);
        }
        if (!isValidUrlTemplate(invitationUrlTemplate,
                /* requiredPlaceholders */ Arrays.asList(CHECKIN_URL_PLACEHOLDER),
                /* optionalPlaceholders */ Collections.emptyList())) {
            problems.add(Problem.INVALID_INVITATION_URL_TEMPLATE);
        }
        if (openRegattaUrlTemplate != null && !isValidUrlTemplate(
                openRegattaUrlTemplate, /* requiredPlaceholders */ Arrays.asList(SERVER_PLACEHOLDER,
                        REGATTA_NAME_PLACEHOLDER, SECRET_PLACEHOLDER),
                /* optionalPlaceholders */ Arrays.asList(EVENT_ID_PLACEHOLDER))) {
            problems.add(Problem.INVALID_OPEN_REGATTA_URL_TEMPLATE);
        }
        return problems;
    }

    private boolean isValidName() {
        return name != null && name.length() <= MAXIMUM_NAME_LENGTH && name.equals(name.trim())
                && name.matches(NAME_PATTERN) && hasOnlyWholeCharacters(name)
                && !CompetitorAppLinksConfiguration.getComparableName(name).isEmpty();
    }

    /**
     * @return whether each surrogate in {@code text} is part of a pair; half a character can't be shown, and removing a
     *         character between two halves would join them
     */
    private static boolean hasOnlyWholeCharacters(final String text) {
        boolean result = true;
        int index = 0;
        while (result && index < text.length()) {
            if (Character.isHighSurrogate(text.charAt(index))) {
                result = index + 1 < text.length() && Character.isLowSurrogate(text.charAt(index + 1));
                index += 2;
            } else {
                result = !Character.isLowSurrogate(text.charAt(index));
                index++;
            }
        }
        return result;
    }

    private static boolean isValidUrlTemplate(final String urlTemplate, final Iterable<String> requiredPlaceholders,
            final Iterable<String> optionalPlaceholders) {
        boolean valid = urlTemplate != null && urlTemplate.length() <= MAXIMUM_URL_TEMPLATE_LENGTH
                && urlTemplate.matches(URL_TEMPLATE_PATTERN);
        // Replace the known placeholders by a character other than a curly brace. Replacing them by nothing could join
        // the text around them to a new placeholder.
        String withoutKnownPlaceholders = valid ? urlTemplate : "";
        for (final String placeholder : requiredPlaceholders) {
            valid = valid && urlTemplate.contains(placeholder);
            withoutKnownPlaceholders = withoutKnownPlaceholders.replace(placeholder, "_");
        }
        for (final String placeholder : optionalPlaceholders) {
            withoutKnownPlaceholders = withoutKnownPlaceholders.replace(placeholder, "_");
        }
        return valid && !withoutKnownPlaceholders.contains("{") && !withoutKnownPlaceholders.contains("}");
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, invitationUrlTemplate, openRegattaUrlTemplate);
    }

    @Override
    public boolean equals(final Object obj) {
        final boolean result;
        if (this == obj) {
            result = true;
        } else if (obj == null || getClass() != obj.getClass()) {
            result = false;
        } else {
            final CompetitorAppLink other = (CompetitorAppLink) obj;
            result = Objects.equals(name, other.name)
                    && Objects.equals(invitationUrlTemplate, other.invitationUrlTemplate)
                    && Objects.equals(openRegattaUrlTemplate, other.openRegattaUrlTemplate);
        }
        return result;
    }

    @Override
    public String toString() {
        return "CompetitorAppLink [name=" + name + ", invitationUrlTemplate=" + invitationUrlTemplate
                + ", openRegattaUrlTemplate=" + openRegattaUrlTemplate + "]";
    }
}
