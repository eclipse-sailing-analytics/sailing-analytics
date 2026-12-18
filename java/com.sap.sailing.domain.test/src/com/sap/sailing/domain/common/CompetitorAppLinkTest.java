package com.sap.sailing.domain.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.UnsupportedEncodingException;
import java.lang.reflect.Field;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.sap.sailing.domain.common.CompetitorAppLink.Problem;
import com.sap.sailing.domain.common.racelog.tracking.DeviceMappingConstants;
import com.sap.sse.common.util.UrlHelper;
import com.sap.sse.shared.util.impl.NonGwtUrlHelper;

/**
 * Tests how a {@link CompetitorAppLink} checks and expands its URL templates, and how a
 * {@link CompetitorAppLinksConfiguration} chooses between a server's own and its default links.
 * <p>
 * The templates are entered by administrators, and the values inserted into them, such as the name of a regatta, are
 * chosen by organizers. An app can use a link only if it finds every value in it exactly as it was inserted.
 */
public class CompetitorAppLinkTest {
    private static final String INVITATION_URL_TEMPLATE = "https://app.example.com/join#checkin={checkinUrl}";
    private static final String OPEN_REGATTA_URL_TEMPLATE = "https://app.example.com/join#server={server}&event_id={event_id}&regatta_name={regatta_name}&secret={secret}";
    private static final String SERVER_URL = "https://my.example.com:8888";
    private static final Set<Problem> NO_PROBLEMS = Collections.emptySet();

    /**
     * Behaves like GWT's {@code URL.encodeQueryString(String)}, which builds the links in the AdminConsole. It uses the
     * browser's {@code encodeURIComponent} and hence leaves some characters as they are which {@link NonGwtUrlHelper},
     * used for the links in e-mails, replaces.
     */
    private static final UrlHelper BROWSER_URL_HELPER = text -> NonGwtUrlHelper.INSTANCE.encodeQueryString(text)
            .replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")").replace("%7E", "~");

    private static final List<UrlHelper> URL_HELPERS = Arrays.asList(NonGwtUrlHelper.INSTANCE, BROWSER_URL_HELPER);

    /**
     * Contain the characters that separate the parts of a URL, those that the two {@link #URL_HELPERS} treat
     * differently, characters outside of ASCII, one of them consisting of two {@code char}s, and text that looks like a
     * placeholder or like something already encoded.
     */
    private static final List<String> DIFFICULT_TEXTS = Arrays.asList("Tom & Jerry", "a+b c", "Women's (Gold) ~!*",
            "a=b?c#d/e\\f", "100% %41 %2B", "\u00d5hutuulte p\u00fchap\u00e4ev \u0141\u00f3d\u017a \u26f5 \ud83d\ude00",
            "{checkinUrl}", "{server}{event_id}{regatta_name}{secret}", "$1 \\1", "\"<b>\"");

    private static CompetitorAppLink createLink(final String name) {
        return new CompetitorAppLink(name, INVITATION_URL_TEMPLATE, OPEN_REGATTA_URL_TEMPLATE);
    }

    private static Set<Problem> getProblemsOfInvitationUrlTemplate(final String invitationUrlTemplate) {
        return new CompetitorAppLink("My App", invitationUrlTemplate, /* openRegattaUrlTemplateOrNull */ null)
                .getProblems();
    }

    private static Set<Problem> getProblemsOfOpenRegattaUrlTemplate(final String openRegattaUrlTemplate) {
        return new CompetitorAppLink("My App", INVITATION_URL_TEMPLATE, openRegattaUrlTemplate).getProblems();
    }

    /**
     * Creates an object in the same way as GWT RPC does when a client sends one: by setting the fields, without the
     * constructor that removes surrounding white space. The fields are private, and a client decides what they contain.
     */
    private static CompetitorAppLink createLinkReceivedFromClient(final String name, final String invitationUrlTemplate,
            final String openRegattaUrlTemplate) throws ReflectiveOperationException {
        final CompetitorAppLink result = createLink("Other App");
        setField(result, "name", name);
        setField(result, "invitationUrlTemplate", invitationUrlTemplate);
        setField(result, "openRegattaUrlTemplate", openRegattaUrlTemplate);
        return result;
    }

    private static void setField(final CompetitorAppLink link, final String fieldName, final String value)
            throws ReflectiveOperationException {
        final Field field = CompetitorAppLink.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(link, value);
    }

    @SuppressWarnings("unchecked")
    private static <T> T serializeAndDeserialize(final T object) throws IOException, ClassNotFoundException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final T result;
        try (final ObjectOutputStream objectOutputStream = new ObjectOutputStream(bytes)) {
            objectOutputStream.writeObject(object);
        }
        try (final ObjectInputStream objectInputStream = new ObjectInputStream(
                new ByteArrayInputStream(bytes.toByteArray()))) {
            result = (T) objectInputStream.readObject();
        }
        return result;
    }

    /**
     * Reads the parameters from the fragment of a URL in the same way as an app would do it. All characters that
     * separate parameters must have been encoded, or else this finds wrong names or values. Some decoders turn a "+"
     * into a space, and others leave it as it is, so there must not be any.
     */
    private static Map<String, String> getFragmentParameters(final String url)
            throws URISyntaxException, UnsupportedEncodingException {
        final Map<String, String> result = new LinkedHashMap<>();
        assertFalse(url.contains("+"), url);
        for (final String parameter : new URI(url).getRawFragment().split("&")) {
            final String[] nameAndValue = parameter.split("=", /* limit */ -1);
            assertEquals(/* expected */ 2, nameAndValue.length, url);
            result.put(nameAndValue[0], URLDecoder.decode(nameAndValue[1], "UTF-8"));
        }
        return result;
    }

    @Test
    public void testInvitationUrl() {
        assertEquals(
                "https://app.example.com/join#checkin=https%3A%2F%2Fmy.example.com%2Ftracking%2Fcheckin%3Fevent_id%3D1%26leaderboard_name%3DTom%2B%2526%2BJerry",
                createLink("My App").getInvitationUrl(
                        "https://my.example.com/tracking/checkin?event_id=1&leaderboard_name=Tom+%26+Jerry",
                        NonGwtUrlHelper.INSTANCE));
    }

    @Test
    public void testInvitationUrlContainsExactCheckinUrl() throws Exception {
        final CompetitorAppLink link = createLink("My App");
        for (final UrlHelper urlHelper : URL_HELPERS) {
            for (final String text : DIFFICULT_TEXTS) {
                final String checkinUrl = DeviceMappingConstants.getDeviceMappingForRegattaLogUrl(SERVER_URL,
                        "event ID", /* leaderboardName */ text, DeviceMappingConstants.URL_COMPETITOR_ID_AS_STRING,
                        "competitor ID", "the secret", urlHelper);
                assertEquals(Collections.singletonMap("checkin", checkinUrl),
                        getFragmentParameters(link.getInvitationUrl(checkinUrl, urlHelper)));
                // the app must also find characters which the check-in URL itself should not contain
                assertEquals(Collections.singletonMap("checkin", text),
                        getFragmentParameters(link.getInvitationUrl(text, urlHelper)));
            }
        }
    }

    @Test
    public void testInvitationUrlWithPlaceholderInQueryAndFragment() {
        final CompetitorAppLink link = new CompetitorAppLink("My App",
                "https://app.example.com/join?checkin={checkinUrl}&lang=en#checkin={checkinUrl}",
                /* openRegattaUrlTemplateOrNull */ null);
        assertEquals(NO_PROBLEMS, link.getProblems());
        assertEquals("https://app.example.com/join?checkin=a%26b&lang=en#checkin=a%26b",
                link.getInvitationUrl("a&b", NonGwtUrlHelper.INSTANCE));
    }

    @Test
    public void testOpenRegattaUrl() {
        final CompetitorAppLink link = createLink("My App");
        assertTrue(link.isSupportsOpenRegattas());
        assertEquals(
                "https://app.example.com/join#server=https%3A%2F%2Fmy.example.com%3A8888&event_id=1-2&regatta_name=Tom%20%26%20Jerry&secret=s%2B1",
                link.getOpenRegattaUrl(SERVER_URL, "1-2", "Tom & Jerry", "s+1", NonGwtUrlHelper.INSTANCE));
        assertEquals(
                "https://app.example.com/join#server=https%3A%2F%2Fmy.example.com%3A8888&event_id=&regatta_name=Tom%20%26%20Jerry&secret=s%2B1",
                link.getOpenRegattaUrl(SERVER_URL, /* eventIdOrNull */ null, "Tom & Jerry", "s+1",
                        NonGwtUrlHelper.INSTANCE));
    }

    /**
     * A value that contains the placeholder of another value must not be expanded a second time. Otherwise, the name of
     * a regatta could, e.g., make its secret appear in a place where the app does not expect it.
     */
    @Test
    public void testOpenRegattaUrlContainsExactValues() throws Exception {
        final CompetitorAppLink link = createLink("My App");
        for (final UrlHelper urlHelper : URL_HELPERS) {
            for (final String text : DIFFICULT_TEXTS) {
                final Map<String, String> expected = new LinkedHashMap<>();
                expected.put("server", "1" + text);
                expected.put("event_id", "2" + text);
                expected.put("regatta_name", "3" + text);
                expected.put("secret", "4" + text);
                assertEquals(expected, getFragmentParameters(
                        link.getOpenRegattaUrl("1" + text, "2" + text, "3" + text, "4" + text, urlHelper)));
            }
        }
    }

    @Test
    public void testAcceptedInvitationUrlTemplates() {
        for (final String template : Arrays.asList(INVITATION_URL_TEMPLATE, "https://localhost:8443?x={checkinUrl}",
                "https://localhost#{checkinUrl}", "https://a?{checkinUrl}",
                "https://app.example.com:65535/join#{checkinUrl}", "https://app.example.com:10000/join#{checkinUrl}",
                "https://APP-1.example.com:1/a%20b/?x=%c3%A4&checkin={checkinUrl}#/route?a=b",
                "https://xn--phapev-cxa.my--app.example/join#{checkinUrl}",
                "https://app.example.com/a/../join?x=..&y=-.-#{checkinUrl}..",
                // the host ends before "?", "#" or ":", and its last label is no number
                "https://app.example.com?x=..&y=-.-#{checkinUrl}", "https://app.example.com#..{checkinUrl}-.",
                "https://app.example.com:8443?a=.-&c={checkinUrl}", "https://1.example.com/join?x=1.2#{checkinUrl}",
                "https://0x1f.app.example1/join#{checkinUrl}", "https://app.example.1a#{checkinUrl}",
                " \t" + INVITATION_URL_TEMPLATE + "\r\n")) {
            assertEquals(NO_PROBLEMS, getProblemsOfInvitationUrlTemplate(template), template);
        }
    }

    @Test
    public void testRefusedInvitationUrlTemplates() {
        for (final String template : Arrays.asList(/* missing */ null, "", " ",
                // scheme
                "http://app.example.com/join#{checkinUrl}", "HTTPS://app.example.com/join#{checkinUrl}",
                "javascript:alert(1)//https://app.example.com/join#{checkinUrl}", "app.example.com/join#{checkinUrl}",
                "//app.example.com/join#{checkinUrl}", "https:app.example.com/join#{checkinUrl}",
                // host and port
                "https://#{checkinUrl}", "https:///join#{checkinUrl}", "https://user@app.example.com/join#{checkinUrl}",
                "https://user:password@app.example.com/join#{checkinUrl}", "https://app.example.com:/join#{checkinUrl}",
                "https://app.example.com:0/join#{checkinUrl}", "https://app.example.com:0443/join#{checkinUrl}",
                "https://app.example.com:65536/join#{checkinUrl}", "https://app.example.com:99999/join#{checkinUrl}",
                "https://app.example.com:123456/join#{checkinUrl}", "https://app.example.com:80a/join#{checkinUrl}",
                "https://-app.example.com/join#{checkinUrl}", "https://app.example.com-/join#{checkinUrl}",
                "https://.example.com/join#{checkinUrl}", "https://app_1.example.com/join#{checkinUrl}",
                "https://app..example.com/join#{checkinUrl}", "https://app.example..com:8443/join#{checkinUrl}",
                "https://app-.example.com/join#{checkinUrl}", "https://app.-example.com/join#{checkinUrl}",
                "https://app.example.com../join#{checkinUrl}", "https://app..example.com?{checkinUrl}",
                "https://999.1.1.1/join#{checkinUrl}", "https://192.168.0.1:8443/join#{checkinUrl}",
                "https://app.example.123/join#{checkinUrl}", "https://app.0x1F?{checkinUrl}",
                "https://app.0x#{checkinUrl}", "https://1#{checkinUrl}",
                "https://[::1]/join#{checkinUrl}", "https://app.ex%61mple.com/join#{checkinUrl}",
                // path, query and fragment
                "https://app.example.com/join#a#{checkinUrl}", "https://app.example.com/join#{checkinUrl}#",
                "https://app.example.com/join#{checkinUrl}%4", "https://app.example.com/join#{checkinUrl}%",
                "https://app.example.com/%zz/join#{checkinUrl}", "https://app.example.com/join?%4g#{checkinUrl}",
                "https://app.example.com/my join#{checkinUrl}", "https://app.example.com/join#{checkinUrl} b",
                "https://app.example.com/join#\n{checkinUrl}", "https://app.example.com/join?a=\"#{checkinUrl}",
                // placeholders
                "https://app.example.com/join", "https://app.example.com/join#checkin=",
                "https://app.example.com/join#{checkinUrl", "https://app.example.com/join#checkinUrl}",
                "https://app.example.com/join#{checkinurl}", "https://app.example.com/join#{ checkinUrl }",
                "https://app.example.com/join#{{checkinUrl}}", "https://app.example.com/join#{checkinUrl}{",
                "https://app.example.com/join#{checkinUrl}}", "https://app.example.com/join#{checkinUrl}{}",
                "https://app.example.com/join#{checkinUrl}&s={secret}",
                "https://app.example.com/join#{che{checkinUrl}}",
                "https://app.example.com/join#{checkin{checkinUrl}Url}", "https://{checkinUrl}",
                "https://{checkinUrl}/join#{checkinUrl}", "https://app.example.com/{checkinUrl}",
                "https://app.example.com/{checkinUrl}/join#{checkinUrl}")) {
            assertEquals(EnumSet.of(Problem.INVALID_INVITATION_URL_TEMPLATE),
                    getProblemsOfInvitationUrlTemplate(template), template);
        }
    }

    @Test
    public void testOpenRegattaUrlTemplates() {
        for (final String template : Arrays.asList(OPEN_REGATTA_URL_TEMPLATE,
                "https://app.example.com/join#{server}{regatta_name}{secret}",
                "https://app.example.com/join?{secret}&{server}#{regatta_name}&{event_id}&{server}",
                // the app can't be used for open regattas
                /* no template */ null, "", " ")) {
            assertEquals(NO_PROBLEMS, getProblemsOfOpenRegattaUrlTemplate(template), template);
        }
        for (final String template : Arrays.asList(
                // a required placeholder is missing
                "https://app.example.com/join#{event_id}{regatta_name}{secret}",
                "https://app.example.com/join#{server}{event_id}{secret}",
                "https://app.example.com/join#{server}{event_id}{regatta_name}", INVITATION_URL_TEMPLATE,
                // unknown or malformed placeholders
                OPEN_REGATTA_URL_TEMPLATE + "{checkinUrl}", OPEN_REGATTA_URL_TEMPLATE + "{",
                "https://app.example.com/join#{server}{regatta_name}{secret}{sec{server}ret}",
                "https://app.example.com/join#{server}{regatta_name}{secret}{server{event_id}}",
                "https://app.example.com/join#{server}{regatta_name}{sec{server}ret}",
                // malformed URLs
                OPEN_REGATTA_URL_TEMPLATE.replace("https:", "http:"),
                "https://app.example.com/{server}#{regatta_name}{secret}", "https://{server}#{regatta_name}{secret}")) {
            assertEquals(EnumSet.of(Problem.INVALID_OPEN_REGATTA_URL_TEMPLATE),
                    getProblemsOfOpenRegattaUrlTemplate(template), template);
        }
    }

    /**
     * Compares the characters that are accepted in each part of a template with those that RFC 3986 allows there. For
     * every accepted template, the URL created from it must also be valid for {@link URI}, which is stricter than the
     * apps and browsers that will open the URL.
     */
    @Test
    public void testAcceptedCharacters() throws URISyntaxException {
        final String hostCharacters = "-.0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
        final String pathCharacters = hostCharacters + "_~" + "!$&'()*+,;=" + ":@/";
        // "/", "?" and "#" end the part in which they occur, and what follows them is then a valid later part; the "%"
        // is never accepted here because no two hexadecimal digits follow
        assertAcceptedCharacters(hostCharacters + "/?#", "https://app", "pp.example.com/join?checkin={checkinUrl}");
        assertAcceptedCharacters(pathCharacters + "?#", "https://app.example.com/jo", "in?checkin={checkinUrl}");
        assertAcceptedCharacters(pathCharacters + "?#", "https://app.example.com/join?ch", "kin={checkinUrl}");
        assertAcceptedCharacters(pathCharacters + "?", "https://app.example.com/join#ch", "kin={checkinUrl}");
    }

    private static void assertAcceptedCharacters(final String expectedCharacters, final String textBefore,
            final String textAfter) throws URISyntaxException {
        final StringBuilder acceptedCharacters = new StringBuilder();
        for (char character = 0; character < Character.MAX_VALUE; character++) {
            final CompetitorAppLink link = new CompetitorAppLink("My App", textBefore + character + textAfter,
                    /* openRegattaUrlTemplateOrNull */ null);
            if (link.getProblems().isEmpty()) {
                acceptedCharacters.append(character);
                final String url = link.getInvitationUrl(SERVER_URL, BROWSER_URL_HELPER);
                assertEquals(url, new URI(url).toString());
            }
        }
        final char[] sortedExpectedCharacters = expectedCharacters.toCharArray();
        Arrays.sort(sortedExpectedCharacters);
        assertEquals(new String(sortedExpectedCharacters), acceptedCharacters.toString(), textBefore);
    }

    @Test
    public void testPorts() {
        for (int port = 0; port < 100000; port++) {
            final String template = INVITATION_URL_TEMPLATE.replace(".com/", ".com:" + port + "/");
            assertEquals(port >= 1 && port <= 65535, getProblemsOfInvitationUrlTemplate(template).isEmpty(), template);
        }
    }

    /**
     * A link with a much longer template would not fit into a QR code.
     */
    @Test
    public void testMaximumLengthOfUrlTemplates() {
        final String padding = String.join("", Collections.nCopies(/* n */ 500, "a"));
        final String longestInvitationUrlTemplate = INVITATION_URL_TEMPLATE
                + padding.substring(INVITATION_URL_TEMPLATE.length());
        final String longestOpenRegattaUrlTemplate = OPEN_REGATTA_URL_TEMPLATE
                + padding.substring(OPEN_REGATTA_URL_TEMPLATE.length());
        assertEquals(NO_PROBLEMS,
                new CompetitorAppLink("My App", longestInvitationUrlTemplate + " ", longestOpenRegattaUrlTemplate + " ")
                        .getProblems());
        assertEquals(EnumSet.of(Problem.INVALID_INVITATION_URL_TEMPLATE, Problem.INVALID_OPEN_REGATTA_URL_TEMPLATE),
                new CompetitorAppLink("My App", longestInvitationUrlTemplate + "a", longestOpenRegattaUrlTemplate + "a")
                        .getProblems());
    }

    @Test
    public void testNames() {
        final String nameOfMaximumLength = String.join("", Collections.nCopies(/* n */ 40, "a"));
        for (final String name : Arrays.asList("A", nameOfMaximumLength, "Tom & Jerry's <b>\"App\"</b>",
                "P\u00fchap\u00e4eva \u5e06\u8239", "Sail \ud83d\ude00", "  My App\r\n")) {
            assertEquals(NO_PROBLEMS, createLink(name).getProblems(), name);
        }
        for (final String name : Arrays.asList(/* missing */ null, "", " ", "\n", nameOfMaximumLength + "a", "\u00a0",
                "\u200b", "\u3164", "\u2007\u200b\u00ad", "\udb40\udc20", "\ud834\udd73\udb40\udd00", "My App\ud83d",
                "\ude00My App", "My \ude00\ud83d App", "My \ud83d\udb40\udc01\ude00")) {
            assertEquals(EnumSet.of(Problem.INVALID_NAME), createLink(name).getProblems(), name);
        }
    }

    @Test
    public void testControlCharactersInNames() {
        for (char character = 0; character < 0x200; character++) {
            final boolean isControlCharacter = character < 0x20 || character >= 0x7f && character <= 0x9f;
            assertEquals(isControlCharacter ? EnumSet.of(Problem.INVALID_NAME) : NO_PROBLEMS,
                    createLink("My" + character + "App").getProblems(), "character " + (int) character);
        }
    }

    /**
     * A line or paragraph separator would break a line in an invitation mail like a control character, and controls
     * that embed, override or isolate the direction of text could make a name look like another one.
     */
    @Test
    public void testSeparatorsAndDirectionalCharactersInNames() {
        final String refusedCharacters = "\u2028\u2029\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069";
        for (final char character : refusedCharacters.toCharArray()) {
            assertEquals(EnumSet.of(Problem.INVALID_NAME), createLink("My" + character + "App").getProblems(),
                    "character " + (int) character);
        }
        for (final char character : "\u00a0\u200e\u200f\u2027\u202f\u206a".toCharArray()) {
            assertEquals(NO_PROBLEMS, createLink("My" + character + "App").getProblems(),
                    "character " + (int) character);
        }
    }

    @Test
    public void testSurroundingWhiteSpaceIsRemoved() {
        final CompetitorAppLink link = new CompetitorAppLink(" My App\n", "\t" + INVITATION_URL_TEMPLATE + " ",
                " " + OPEN_REGATTA_URL_TEMPLATE + "\r\n");
        assertEquals("My App", link.getName());
        assertEquals(INVITATION_URL_TEMPLATE, link.getInvitationUrlTemplate());
        assertEquals(OPEN_REGATTA_URL_TEMPLATE, link.getOpenRegattaUrlTemplate());
        assertEquals(createLink("My App"), link);
        final CompetitorAppLink linkWithoutOpenRegattas = new CompetitorAppLink("My App", INVITATION_URL_TEMPLATE, " ");
        assertNull(linkWithoutOpenRegattas.getOpenRegattaUrlTemplate());
        assertFalse(linkWithoutOpenRegattas.isSupportsOpenRegattas());
    }

    @Test
    public void testProblemsOfLinkWithoutContent() {
        assertEquals(EnumSet.of(Problem.INVALID_NAME, Problem.INVALID_INVITATION_URL_TEMPLATE),
                new CompetitorAppLink(/* name */ null, /* invitationUrlTemplate */ null,
                        /* openRegattaUrlTemplateOrNull */ null).getProblems());
    }

    @Test
    public void testProblemsOfLinksReceivedFromClient() throws ReflectiveOperationException {
        assertEquals(NO_PROBLEMS,
                createLinkReceivedFromClient("My App", INVITATION_URL_TEMPLATE, OPEN_REGATTA_URL_TEMPLATE)
                        .getProblems());
        assertEquals(EnumSet.of(Problem.INVALID_NAME, Problem.INVALID_INVITATION_URL_TEMPLATE),
                createLinkReceivedFromClient(/* name */ null, /* invitationUrlTemplate */ null,
                        /* openRegattaUrlTemplate */ null).getProblems());
        assertEquals(EnumSet.complementOf(EnumSet.of(Problem.DUPLICATE_NAME)),
                createLinkReceivedFromClient("", "", "").getProblems());
        for (final String whiteSpace : Arrays.asList(" ", "\t", "\n", "\r\n", "\u0000")) {
            assertEquals(EnumSet.complementOf(EnumSet.of(Problem.DUPLICATE_NAME)),
                    createLinkReceivedFromClient("My App" + whiteSpace, INVITATION_URL_TEMPLATE + whiteSpace,
                            OPEN_REGATTA_URL_TEMPLATE + whiteSpace).getProblems());
            assertEquals(EnumSet.complementOf(EnumSet.of(Problem.DUPLICATE_NAME)),
                    createLinkReceivedFromClient(whiteSpace + "My App", whiteSpace + INVITATION_URL_TEMPLATE,
                            whiteSpace + OPEN_REGATTA_URL_TEMPLATE).getProblems());
        }
    }

    @Test
    public void testEqualsAndHashCode() {
        final CompetitorAppLink link = createLink("My App");
        assertEquals(link, createLink("My App"));
        assertEquals(link.hashCode(), createLink("My App").hashCode());
        assertNotEquals(link, createLink("my app"));
        assertNotEquals(link,
                new CompetitorAppLink("My App", INVITATION_URL_TEMPLATE + "&a", OPEN_REGATTA_URL_TEMPLATE));
        assertNotEquals(link,
                new CompetitorAppLink("My App", INVITATION_URL_TEMPLATE, OPEN_REGATTA_URL_TEMPLATE + "&a"));
        assertNotEquals(link,
                new CompetitorAppLink("My App", INVITATION_URL_TEMPLATE, /* openRegattaUrlTemplateOrNull */ null));
        assertNotEquals(link, /* unexpected */ null);
    }

    /**
     * Replicas receive the links in Java's serialization format, with their initial load as well as with later changes.
     */
    @Test
    public void testSerialization() throws Exception {
        final CompetitorAppLink link = createLink("P\u00fchap\u00e4ev \ud83d\ude00");
        assertEquals(link, serializeAndDeserialize(link));
        final CompetitorAppLink linkWithoutOpenRegattas = new CompetitorAppLink("My App", INVITATION_URL_TEMPLATE,
                /* openRegattaUrlTemplateOrNull */ null);
        assertEquals(linkWithoutOpenRegattas, serializeAndDeserialize(linkWithoutOpenRegattas));
        final List<CompetitorAppLink> ownLinks = Arrays.asList(link, linkWithoutOpenRegattas);
        final List<CompetitorAppLink> defaultLinks = Arrays.asList(linkWithoutOpenRegattas);
        for (final List<CompetitorAppLink> ownLinksOrNull : Arrays.asList(ownLinks,
                Collections.<CompetitorAppLink> emptyList(), /* no own links */ null)) {
            final CompetitorAppLinksConfiguration configuration = serializeAndDeserialize(
                    new CompetitorAppLinksConfiguration(ownLinksOrNull, defaultLinks));
            assertEquals(ownLinksOrNull, configuration.getOwnLinksOrNull());
            assertEquals(defaultLinks, configuration.getDefaultLinks());
        }
    }

    @Test
    public void testEffectiveLinks() {
        final List<CompetitorAppLink> ownLinks = Arrays.asList(createLink("B"), createLink("A"));
        final List<CompetitorAppLink> defaultLinks = Arrays.asList(createLink("D"), createLink("C"));
        final CompetitorAppLinksConfiguration withoutOwnLinks = new CompetitorAppLinksConfiguration(
                /* ownLinksOrNull */ null, defaultLinks);
        assertNull(withoutOwnLinks.getOwnLinksOrNull());
        assertEquals(defaultLinks, withoutOwnLinks.getEffectiveLinks());
        final CompetitorAppLinksConfiguration withOwnLinks = new CompetitorAppLinksConfiguration(ownLinks,
                defaultLinks);
        assertEquals(ownLinks, withOwnLinks.getOwnLinksOrNull());
        assertEquals(defaultLinks, withOwnLinks.getDefaultLinks());
        assertEquals(ownLinks, withOwnLinks.getEffectiveLinks());
        // an administrator has decided to offer no other app
        final CompetitorAppLinksConfiguration withEmptyOwnLinks = new CompetitorAppLinksConfiguration(
                Collections.emptyList(), defaultLinks);
        assertEquals(Collections.emptyList(), withEmptyOwnLinks.getOwnLinksOrNull());
        assertEquals(Collections.emptyList(), withEmptyOwnLinks.getEffectiveLinks());
    }

    @Test
    public void testConfigurationCannotBeModified() {
        final CompetitorAppLink link = createLink("My App");
        final List<CompetitorAppLink> ownLinks = new ArrayList<>(Arrays.asList(link));
        final List<CompetitorAppLink> defaultLinks = new ArrayList<>(Arrays.asList(link));
        final CompetitorAppLinksConfiguration configuration = new CompetitorAppLinksConfiguration(ownLinks,
                defaultLinks);
        ownLinks.clear();
        defaultLinks.clear();
        assertEquals(Arrays.asList(link), configuration.getOwnLinksOrNull());
        assertEquals(Arrays.asList(link), configuration.getDefaultLinks());
        assertThrows(UnsupportedOperationException.class, () -> configuration.getOwnLinksOrNull().clear());
        assertThrows(UnsupportedOperationException.class, () -> configuration.getDefaultLinks().clear());
        assertThrows(UnsupportedOperationException.class, () -> configuration.getEffectiveLinks().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> new CompetitorAppLinksConfiguration(/* ownLinksOrNull */ null, Arrays.asList(link))
                        .getEffectiveLinks().clear());
    }

    @Test
    public void testProblemsOfList() {
        assertEquals(NO_PROBLEMS, CompetitorAppLinksConfiguration.getProblems(Collections.emptyList()));
        assertEquals(NO_PROBLEMS, CompetitorAppLinksConfiguration
                .getProblems(Arrays.asList(createLink("My App"), createLink("MyApp"), createLink("My App 2"))));
        assertEquals(EnumSet.of(Problem.DUPLICATE_NAME), CompetitorAppLinksConfiguration
                .getProblems(Arrays.asList(createLink("My App"), createLink("Other App"), createLink(" My App "))));
        // names that differ only in the kind or number of white space characters, in invisible characters or in the
        // case of Latin-1 and Latin Extended-A letters look alike
        for (final String name : Arrays.asList("my app", "MY APP", "My  App", "My\u00a0App", "My \u3000App",
                "\u00a0My App\u2009", "My App\u200b", "\u200eMy\u00ad App", "\ufeffMy App\u2060", "My App\u034f",
                "My\u206a App", "My App\ufe0f", "My \udb40\udc01App", "My\ud82f\udca0 App")) {
            assertEquals(EnumSet.of(Problem.DUPLICATE_NAME),
                    CompetitorAppLinksConfiguration.getProblems(Arrays.asList(createLink("My App"), createLink(name))),
                    name);
        }
        assertEquals(EnumSet.of(Problem.DUPLICATE_NAME), CompetitorAppLinksConfiguration.getProblems(
                Arrays.asList(createLink("\u00c4pp \u0160\u0178\u0152"), createLink("\u00e4PP \u0161\u00ff\u0153"))));
        assertEquals(EnumSet.of(Problem.DUPLICATE_NAME), CompetitorAppLinksConfiguration
                .getProblems(Arrays.asList(createLink("Stra\u00dfe"), createLink("STRASSE"))));
        // other letters keep their case, because Java and JavaScript don't put all of them in lower case alike
        assertEquals(NO_PROBLEMS, CompetitorAppLinksConfiguration
                .getProblems(Arrays.asList(createLink("\u039f\u03a3"), createLink("\u03bf\u03c3"))));
        // invitations always offer Sail Insight, so no other app may have its name
        for (final String name : Arrays.asList(CompetitorAppLink.SAIL_INSIGHT_NAME, " Sail Insight ", "sail insight",
                "Sail\u00a0Insight", "Sail Insight\u200b", "SAIL INSIGHT\u034f", "Sail In\u017fight",
                "Sail Insight\udb40\udc01")) {
            assertEquals(EnumSet.of(Problem.DUPLICATE_NAME),
                    CompetitorAppLinksConfiguration.getProblems(Arrays.asList(createLink("My App"), createLink(name))),
                    name);
        }
        // a missing element is an app without name and template
        assertEquals(EnumSet.of(Problem.INVALID_NAME, Problem.INVALID_INVITATION_URL_TEMPLATE),
                CompetitorAppLinksConfiguration.getProblems(Arrays.asList(createLink("My App"), /* missing */ null)));
        assertEquals(EnumSet.allOf(Problem.class),
                CompetitorAppLinksConfiguration.getProblems(Arrays.asList(createLink("My App"),
                        createLink(/* name */ null),
                        new CompetitorAppLink("My App", "https://app.example.com", OPEN_REGATTA_URL_TEMPLATE),
                        new CompetitorAppLink("Other App", INVITATION_URL_TEMPLATE, "https://app.example.com"))));
    }
}
