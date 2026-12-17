package com.sap.sailing.domain.racelogtracking.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Dictionary;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.mail.BodyPart;
import javax.mail.Multipart;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceRegistration;

import com.sap.sailing.domain.base.Competitor;
import com.sap.sailing.domain.base.DomainFactory;
import com.sap.sailing.domain.base.Event;
import com.sap.sailing.domain.base.Regatta;
import com.sap.sailing.domain.common.CompetitorAppLink;
import com.sap.sailing.domain.common.MailInvitationType;
import com.sap.sailing.domain.common.racelog.tracking.DeviceMappingConstants;
import com.sap.sailing.domain.leaderboard.Leaderboard;
import com.sap.sse.i18n.ResourceBundleStringMessages;
import com.sap.sse.mail.MailService;
import com.sap.sse.mail.SerializableMultipartSupplier;
import com.sap.sse.shared.util.impl.NonGwtUrlHelper;

/**
 * Organizers invite competitors by e-mail to track with their smartphones. Such a mail always offers Sail Insight. If
 * the server has been configured to offer other apps as well, each described by a {@link CompetitorAppLink}, then
 * {@link RaceLogTrackingInvitationMailBuilder#addCompetitorAppDeeplinks(String, Iterable)} adds one button for each of
 * them to the HTML part of the mail, and one link to its text part.
 * <p>
 * The tests compare with literal HTML where characters have to be replaced by character references. The app's name and
 * its URL template are entered by an administrator, so an unescaped character could break the mail or inject HTML into
 * it.
 */
public class CompetitorAppLinksInvitationMailTest {
    private static final String CHECKIN_URL = "https://sailing.example.com/tracking/checkin?event_id=1&secret=2";
    private static final String ENCODED_CHECKIN_URL = "https%3A%2F%2Fsailing.example.com%2Ftracking%2Fcheckin"
            + "%3Fevent_id%3D1%26secret%3D2";

    // Not in alphabetical order, so that sorting the apps by name would be noticed
    private static final CompetitorAppLink FIRST_APP = new CompetitorAppLink("Zulu App",
            "https://zulu.example.com/join#checkin={checkinUrl}", /* openRegattaUrlTemplateOrNull */ null);
    private static final CompetitorAppLink SECOND_APP = new CompetitorAppLink("Alpha App",
            "https://alpha.example.com/invite?url={checkinUrl}", /* openRegattaUrlTemplateOrNull */ null);

    private final Event event = mock(Event.class);
    private final Leaderboard leaderboard = mock(Leaderboard.class);

    @BeforeEach
    public void setUp() {
        when(event.getId()).thenReturn(UUID.fromString("b9777623-3afb-48d6-98fc-dd154129e773"));
        when(event.getName()).thenReturn("Autumn Cup");
        when(leaderboard.getName()).thenReturn("Autumn Cup 2026");
    }

    @Test
    public void testMailWithoutOtherAppsIsUnchanged() {
        for (final MailInvitationType type : MailInvitationType.values()) {
            final RaceLogTrackingInvitationMailBuilder expected = createSailInsightMail(type, Locale.ENGLISH,
                    CHECKIN_URL);
            final RaceLogTrackingInvitationMailBuilder actual = createSailInsightMail(type, Locale.ENGLISH, CHECKIN_URL)
                    .addCompetitorAppDeeplinks(CHECKIN_URL, /* competitorAppLinks */ Collections.emptyList());
            assertEquals(expected.getSubject(), actual.getSubject(), type.name());
            assertEquals(expected.html.toString(), actual.html.toString(), type.name());
            assertEquals(expected.text.toString(), actual.text.toString(), type.name());
            assertEquals(expected.pngAttachAndInline.keySet(), actual.pngAttachAndInline.keySet(), type.name());
        }
    }

    @Test
    public void testOtherAppsFollowSailInsightInConfiguredOrder() {
        final String zuluLink = "https://zulu.example.com/join#checkin=" + ENCODED_CHECKIN_URL;
        final String alphaLink = "https://alpha.example.com/invite?url=" + ENCODED_CHECKIN_URL;
        final String expectedHtml = getExpectedHtml("You can also register with one of these apps:",
                getExpectedHtmlOfApp(zuluLink, "Register with Zulu App"),
                getExpectedHtmlOfApp(alphaLink, "Register with Alpha App"));
        final String expectedText = "You can also register with one of these apps:\r\n\r\n"
                + getExpectedTextOfApp(zuluLink, "Register with Zulu App")
                + getExpectedTextOfApp(alphaLink, "Register with Alpha App");
        for (final MailInvitationType type : MailInvitationType.values()) {
            final RaceLogTrackingInvitationMailBuilder sailInsightMail = createSailInsightMail(type, Locale.ENGLISH,
                    CHECKIN_URL);
            final RaceLogTrackingInvitationMailBuilder mail = createSailInsightMail(type, Locale.ENGLISH, CHECKIN_URL)
                    .addCompetitorAppDeeplinks(CHECKIN_URL, Arrays.asList(FIRST_APP, SECOND_APP));
            assertEquals(sailInsightMail.html + expectedHtml, mail.html.toString(), type.name());
            assertEquals(sailInsightMail.text + expectedText, mail.text.toString(), type.name());
        }
    }

    /**
     * The text part must show the name and the link as they are, whereas the HTML part needs character references, in
     * the button's label as well as in its link.
     */
    @Test
    public void testSpecialCharactersAreEscapedInHtmlOnly() {
        final CompetitorAppLink app = new CompetitorAppLink("A&B \"Sail\" <Pro> 'X'",
                "https://app.example.com/join?lang=en&source='mail'&checkin={checkinUrl}",
                /* openRegattaUrlTemplateOrNull */ null);
        assertEquals(Collections.emptySet(), app.getProblems());
        final RaceLogTrackingInvitationMailBuilder mail = createEmptyMail(Locale.ENGLISH)
                .addCompetitorAppDeeplinks(CHECKIN_URL, Arrays.asList(app));
        final String linkInHtml = "https://app.example.com/join?lang=en&amp;source=&#39;mail&#39;&amp;checkin="
                + ENCODED_CHECKIN_URL;
        final String linkInText = "https://app.example.com/join?lang=en&source='mail'&checkin=" + ENCODED_CHECKIN_URL;
        assertEquals(
                getExpectedHtml("You can also register with one of these apps:",
                        getExpectedHtmlOfApp(linkInHtml,
                                "Register with A&amp;B &quot;Sail&quot; &lt;Pro&gt; &#39;X&#39;")),
                mail.html.toString());
        assertEquals(
                "You can also register with one of these apps:\r\n\r\n"
                        + getExpectedTextOfApp(linkInText, "Register with A&B \"Sail\" <Pro> 'X'"),
                mail.text.toString());
    }

    /**
     * Both parts of the mail are sent as UTF-8, so characters outside ASCII need no character reference. In particular,
     * the two {@code char}s that represent an emoji must stay together because a character reference for only one of
     * them denotes no character.
     */
    @Test
    public void testNonAsciiCharactersAndEmojisStayAsTheyAre() {
        final String umlautAndKatakana = "S\u00f6ren \u30e8\u30c3\u30c8";
        final String emoji = "Surf \ud83c\udfc4";
        final RaceLogTrackingInvitationMailBuilder mail = createEmptyMail(Locale.ENGLISH).addCompetitorAppDeeplinks(
                CHECKIN_URL,
                Arrays.asList(
                        new CompetitorAppLink(umlautAndKatakana, "https://one.example.com/#{checkinUrl}",
                                /* openRegattaUrlTemplateOrNull */ null),
                        new CompetitorAppLink(emoji, "https://two.example.com/#{checkinUrl}",
                                /* openRegattaUrlTemplateOrNull */ null)));
        final String firstLink = "https://one.example.com/#" + ENCODED_CHECKIN_URL;
        final String secondLink = "https://two.example.com/#" + ENCODED_CHECKIN_URL;
        assertEquals(getExpectedHtml("You can also register with one of these apps:",
                getExpectedHtmlOfApp(firstLink, "Register with S\u00f6ren \u30e8\u30c3\u30c8"),
                getExpectedHtmlOfApp(secondLink, "Register with Surf \ud83c\udfc4")), mail.html.toString());
        assertEquals("You can also register with one of these apps:\r\n\r\n"
                + getExpectedTextOfApp(firstLink, "Register with S\u00f6ren \u30e8\u30c3\u30c8")
                + getExpectedTextOfApp(secondLink, "Register with Surf \ud83c\udfc4"), mail.text.toString());
    }

    @Test
    public void testGerman() {
        final RaceLogTrackingInvitationMailBuilder mail = createEmptyMail(Locale.GERMAN)
                .addCompetitorAppDeeplinks(CHECKIN_URL, Arrays.asList(FIRST_APP));
        final String link = "https://zulu.example.com/join#checkin=" + ENCODED_CHECKIN_URL;
        assertEquals(getExpectedHtml("Du kannst dich auch mit einer dieser Apps registrieren:",
                getExpectedHtmlOfApp(link, "Mit Zulu App registrieren")), mail.html.toString());
        assertEquals("Du kannst dich auch mit einer dieser Apps registrieren:\r\n\r\n"
                + getExpectedTextOfApp(link, "Mit Zulu App registrieren"), mail.text.toString());
    }

    /**
     * There are no Polish messages at all. "default" is the name that GWT reports when no locale has been chosen in the
     * browser.
     */
    @Test
    public void testLocaleWithoutOwnMessagesFallsBackToEnglish() {
        final RaceLogTrackingInvitationMailBuilder english = createEmptyMail(Locale.ENGLISH)
                .addCompetitorAppDeeplinks(CHECKIN_URL, Arrays.asList(FIRST_APP));
        for (final String localeInfoName : Arrays.asList("pl", "default")) {
            final RaceLogTrackingInvitationMailBuilder mail = createEmptyMail(
                    ResourceBundleStringMessages.Util.getLocaleFor(localeInfoName))
                    .addCompetitorAppDeeplinks(CHECKIN_URL, Arrays.asList(FIRST_APP));
            assertEquals(english.html.toString(), mail.html.toString(), localeInfoName);
            assertEquals(english.text.toString(), mail.text.toString(), localeInfoName);
        }
    }

    /**
     * Some of these languages have no translation of the messages for other apps, although they have one for the rest
     * of the mail. The expectations hold with the English messages used instead as well as with a later translation.
     */
    @Test
    public void testAppsAreOfferedInEveryLanguageOfTheMail() {
        for (final String language : Arrays.asList("cs", "da", "de", "es", "fr", "it", "ja", "pt", "ru", "sl", "zh")) {
            final RaceLogTrackingInvitationMailBuilder mail = createEmptyMail(new Locale(language))
                    .addCompetitorAppDeeplinks(CHECKIN_URL, Arrays.asList(FIRST_APP));
            final String link = "https://zulu.example.com/join#checkin=" + ENCODED_CHECKIN_URL;
            final String label = RaceLogTrackingI18n.registerWithApp(new Locale(language), FIRST_APP.getName());
            assertTrue(label.contains("Zulu App"), language + ": " + label);
            // a translation may contain an apostrophe, such as in the French "S'inscrire"
            final String htmlOfLabel = label.replace("'", "&#39;");
            assertTrue(mail.html.toString().contains(getExpectedHtmlOfApp(link, htmlOfLabel)),
                    language + ": " + mail.html);
            assertTrue(mail.text.toString().endsWith(getExpectedTextOfApp(link, label)), language + ": " + mail.text);
        }
    }

    /**
     * Another app must receive exactly the check-in URL that Sail Insight receives, even if the names that it contains
     * have characters with a special meaning in URLs or look like a placeholder of the URL template. Apps and web pages
     * decode parameters in two ways which differ in a plus sign: it is a space in form data, but itself for
     * JavaScript's {@code decodeURIComponent}. The link has to work with both.
     */
    @Test
    public void testLinkCarriesSameCheckinUrlAsSailInsightLink() throws UnsupportedEncodingException {
        final String checkinUrl = DeviceMappingConstants.getDeviceMappingForRegattaLogUrl("https://sailing.example.com",
                event.getId().toString(), /* leaderboardName */ "J\u00fcri's 50% + {checkinUrl} & #1?",
                DeviceMappingConstants.URL_COMPETITOR_ID_AS_STRING, /* mappedItemId */ "a/b c=d",
                /* secret */ "s&c+r%26e=t", NonGwtUrlHelper.INSTANCE);
        final CompetitorAppLink app = new CompetitorAppLink("My App",
                "https://app.example.com/join?lang=en&checkin={checkinUrl}", /* openRegattaUrlTemplateOrNull */ null);
        for (final MailInvitationType type : MailInvitationType.values()) {
            final RaceLogTrackingInvitationMailBuilder mail = createSailInsightMail(type, Locale.ENGLISH, checkinUrl)
                    .addCompetitorAppDeeplinks(checkinUrl, Arrays.asList(app));
            // the link of Sail Insight; a LEGACY mail contains the check-in URL itself instead of a branch.io link
            if (type == MailInvitationType.LEGACY) {
                assertEquals(Arrays.asList(checkinUrl), findRestsOfLinks(mail.text, "comsapsailingtracker://"));
            } else {
                final List<String> sailInsightValues = findRestsOfLinks(mail.text,
                        type.getBranchIOinviteURL() + "?checkinUrl=");
                assertEquals(/* expected */ 1, sailInsightValues.size(), type.name());
                assertEquals(checkinUrl, decodeLikeFormData(sailInsightValues.get(/* index */ 0)), type.name());
            }
            // the link of the other app: once in the text part, twice in the HTML part
            final List<String> values = new ArrayList<>();
            values.addAll(findRestsOfLinks(mail.text, "https://app.example.com/join?lang=en&checkin="));
            values.addAll(findRestsOfLinks(mail.html, "https://app.example.com/join?lang=en&amp;checkin="));
            assertEquals(/* expected */ 3, values.size(), type.name());
            for (final String value : values) {
                assertEquals(checkinUrl, decodeLikeFormData(value), type.name());
                assertEquals(checkinUrl, decodeLikeJavaScript(value), type.name());
            }
        }
    }

    /**
     * Mail clients show only one of the two alternatives, so both have to offer the other apps.
     */
    @Test
    public void testBothAlternativesOfMultipartMailOfferOtherApps() throws Exception {
        for (final MailInvitationType type : MailInvitationType.values()) {
            final RaceLogTrackingInvitationMailBuilder mail = createSailInsightMail(type, Locale.ENGLISH, CHECKIN_URL)
                    .addCompetitorAppDeeplinks(CHECKIN_URL, Arrays.asList(FIRST_APP, SECOND_APP));
            assertEquals(Arrays.asList(mail.text.toString(), mail.html.toString()),
                    getTextAndHtmlPart(mail.getMultipartSupplier()), type.name());
        }
    }

    /**
     * Sends invitations in the same way as the AdminConsole does, with {@link RaceLogTrackingAdapterImpl} looking up
     * the {@link MailService} in the OSGi service registry. A mock takes the place of that service, so no mail leaves
     * this test. Each competitor must receive links with their own ID.
     */
    @Test
    public void testInvitedCompetitorsReceiveLinksOfOtherApps() throws Exception {
        final Regatta regatta = mock(Regatta.class);
        when(regatta.getRegistrationLinkSecret()).thenReturn("secret");
        final MailService mailService = mock(MailService.class);
        final Dictionary<String, Object> properties = new Hashtable<>();
        properties.put(Constants.SERVICE_RANKING, Integer.MAX_VALUE);
        final ServiceRegistration<MailService> registration = Activator.getContext().registerService(MailService.class,
                mailService, properties);
        try {
            for (final MailInvitationType type : MailInvitationType.values()) {
                final Competitor anna = createCompetitor("Anna", type + "-anna@example.com");
                final Competitor ben = createCompetitor("Ben", type + "-ben@example.com");
                new RaceLogTrackingAdapterImpl(DomainFactory.INSTANCE).inviteCompetitorsForTrackingViaEmail(event,
                        leaderboard, regatta, "https://sailing.example.com", new HashSet<>(Arrays.asList(anna, ben)),
                        /* iOSAppUrl */ "https://ios.example.com", /* androidAppUrl */ "https://android.example.com",
                        Locale.ENGLISH, type, Arrays.asList(FIRST_APP, SECOND_APP));
                for (final Competitor competitor : Arrays.asList(anna, ben)) {
                    final ArgumentCaptor<SerializableMultipartSupplier> mail = ArgumentCaptor
                            .forClass(SerializableMultipartSupplier.class);
                    verify(mailService).sendMail(eq(competitor.getEmail()), anyString(), mail.capture());
                    final String expectedCheckinUrl = "https://sailing.example.com/tracking/checkin"
                            + "?event_id=b9777623-3afb-48d6-98fc-dd154129e773&leaderboard_name=Autumn+Cup+2026"
                            + "&competitor_id=ID+of+" + competitor.getName() + "&secret=secret";
                    for (final String part : getTextAndHtmlPart(mail.getValue())) {
                        for (final String link : Arrays.asList("https://zulu.example.com/join#checkin=",
                                "https://alpha.example.com/invite?url=")) {
                            final List<String> values = findRestsOfLinks(part, link);
                            assertFalse(values.isEmpty(), type + ": " + link);
                            for (final String value : values) {
                                assertEquals(expectedCheckinUrl, decodeLikeFormData(value), type.name());
                            }
                        }
                    }
                }
            }
        } finally {
            registration.unregister();
        }
    }

    private static Competitor createCompetitor(final String name, final String email) {
        final Competitor result = mock(Competitor.class);
        when(result.getId()).thenReturn("ID of " + name);
        when(result.getName()).thenReturn(name);
        when(result.getEmail()).thenReturn(email);
        return result;
    }

    /**
     * Creates the complete mail with the link for Sail Insight, as {@link RaceLogTrackingAdapterImpl} does before it
     * adds the links for other apps.
     */
    private RaceLogTrackingInvitationMailBuilder createSailInsightMail(final MailInvitationType type,
            final Locale locale, final String checkinUrl) {
        final RaceLogTrackingInvitationMailBuilder builder = type == MailInvitationType.LEGACY
                ? new LegacyRaceLogTrackingInvitationMailBuilder(locale)
                : new BranchIORaceLogTrackingInvitationMailBuilder(locale, type);
        return builder.withSubject("Anna") //
                .addEventLogo(event) //
                .addHeadline(event, leaderboard) //
                .addSailInSightIntroductoryText("Anna") //
                .addSailInsightDeeplink(checkinUrl, /* legacyIOSAppUrl */ "https://ios.example.com",
                        /* legacyAndroidAppUrl */ "https://android.example.com");
    }

    /**
     * For tests of the part about other apps, which is the same for all values of {@link MailInvitationType}.
     */
    private static RaceLogTrackingInvitationMailBuilder createEmptyMail(final Locale locale) {
        return new BranchIORaceLogTrackingInvitationMailBuilder(locale, MailInvitationType.SailInsight3);
    }

    private static String getExpectedHtml(final String intro, final String... htmlOfApps) {
        return "<p>" + intro + "</p><table border=\"0\" cellspacing=\"20px\" cellpadding=\"0px\">"
                + String.join("", htmlOfApps) + "</table>";
    }

    /**
     * Both parameters are expected to occur literally in the HTML. Therefore, the caller has to pass them with
     * character references where HTML requires these.
     */
    private static String getExpectedHtmlOfApp(final String htmlOfLink, final String htmlOfLabel) {
        return "<tr><td>" //
                + "<a href=\"" + htmlOfLink + "\" style=\"color:#fff; text-decoration:none;\">"
                + "<table width=\"100%\" style=\"background-color: #337ab7; color:#fff;\"><tr>"
                + "<td style=\"padding: 15px; text-align: center; color:#fff;\">" //
                + "<a href=\"" + htmlOfLink + "\" style=\"color:#fff; text-decoration:none;\">" //
                + htmlOfLabel + "</a></td></tr></table></a></td></tr>";
    }

    private static String getExpectedTextOfApp(final String link, final String label) {
        return label + ":\r\n" + link + "\r\n\r\n";
    }

    /**
     * @return for each occurrence of {@code startOfLink} what follows it, up to the end of the line in the text part or
     *         up to the end of the attribute in the HTML part
     */
    private static List<String> findRestsOfLinks(final CharSequence textOrHtml, final String startOfLink) {
        final Matcher matcher = Pattern.compile(Pattern.quote(startOfLink) + "([^\"\r\n]*)").matcher(textOrHtml);
        final List<String> result = new ArrayList<>();
        while (matcher.find()) {
            result.add(matcher.group(/* group */ 1));
        }
        return result;
    }

    private static String decodeLikeFormData(final String value) throws UnsupportedEncodingException {
        return URLDecoder.decode(value, "UTF-8");
    }

    private static String decodeLikeJavaScript(final String value) throws UnsupportedEncodingException {
        return URLDecoder.decode(value.replace("+", "%2B"), "UTF-8");
    }

    /**
     * Expects the structure created by {@link RaceLogTrackingInvitationMailBuilder#getMultipartSupplier()}: the first
     * part holds the two alternatives, followed by images as attachments. The HTML alternative comes together with the
     * images that it displays.
     */
    private static List<String> getTextAndHtmlPart(final SerializableMultipartSupplier mail) throws Exception {
        final Multipart alternatives = (Multipart) getContent(mail.get().getBodyPart(/* index */ 0),
                "multipart/alternative");
        assertEquals(/* expected */ 2, alternatives.getCount());
        final Multipart htmlWithImages = (Multipart) getContent(alternatives.getBodyPart(/* index */ 1),
                "multipart/related");
        return Arrays.asList((String) getContent(alternatives.getBodyPart(/* index */ 0), "text/plain; charset=UTF-8"),
                (String) getContent(htmlWithImages.getBodyPart(/* index */ 0), "text/html; charset=UTF-8"));
    }

    private static Object getContent(final BodyPart part, final String expectedStartOfContentType) throws Exception {
        final String contentType = part.getDataHandler().getContentType();
        assertTrue(contentType.startsWith(expectedStartOfContentType), contentType);
        return part.getContent();
    }
}
