package com.sap.sailing.server.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sap.sailing.domain.common.CompetitorAppLink;

/**
 * Tests that {@link CompetitorAppLinksJsonParser} reads as many apps as possible from a text that somebody has written
 * by hand into the environment of a server, and that it tells in the server's log what is wrong with the rest. The
 * parser runs while the server starts, and an exception would keep the server from starting.
 */
public class CompetitorAppLinksJsonParserTest {
    private static final String INVITATION_URL_TEMPLATE = "https://app.example.com/join#checkin={checkinUrl}";
    private static final String OPEN_REGATTA_URL_TEMPLATE = "https://app.example.com/join#server={server}&event_id={event_id}&regatta_name={regatta_name}&secret={secret}";

    private final Logger logger = Logger.getLogger(CompetitorAppLinksJsonParser.class.getName());
    private final List<LogRecord> logRecords = new ArrayList<>();
    private final Handler handler = new Handler() {
        @Override
        public void publish(final LogRecord record) {
            logRecords.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    public void setUp() {
        // keep the many warnings that these tests provoke out of the log of the build
        logger.setUseParentHandlers(false);
        logger.addHandler(handler);
    }

    @AfterEach
    public void tearDown() {
        logger.removeHandler(handler);
        logger.setUseParentHandlers(true);
    }

    private static CompetitorAppLink createLink(final String name) {
        return new CompetitorAppLink(name, INVITATION_URL_TEMPLATE, /* openRegattaUrlTemplateOrNull */ null);
    }

    /**
     * @return the JSON text of a valid app without a link for open regattas
     */
    private static String app(final String name) {
        return "{\"name\": \"" + name + "\", \"invitationUrlTemplate\": \"" + INVITATION_URL_TEMPLATE + "\"}";
    }

    private static String apps(final String... apps) {
        return "{\"apps\": [" + String.join(", ", apps) + "]}";
    }

    /**
     * Parses {@code json} and returns only the links, after checking that this has not written anything to the log.
     */
    private List<CompetitorAppLink> parseWithoutWarning(final String json) {
        final List<CompetitorAppLink> result = new CompetitorAppLinksJsonParser().parse(json);
        assertEquals(Collections.emptyList(), getLog(), json);
        return result;
    }

    /**
     * Asserts that {@code json} can't be used at all, and that a single warning tells so.
     */
    private void assertIgnoredWithOneWarning(final String json) {
        logRecords.clear();
        assertEquals(Collections.emptyList(), new CompetitorAppLinksJsonParser().parse(json), json);
        assertEquals(/* expected */ 1, logRecords.size(), json);
        assertEquals(Level.WARNING, logRecords.get(/* index */ 0).getLevel(), json);
    }

    /**
     * Asserts that, from a list with a valid app before and another one after {@code invalidApp}, these two are used,
     * and that a single warning contains the index of {@code invalidApp} in the list and all {@code expectedProblems}.
     */
    private void assertAppIgnoredWithOneWarning(final String invalidApp, final String... expectedProblems) {
        logRecords.clear();
        assertEquals(Arrays.asList(createLink("First App"), createLink("Last App")),
                new CompetitorAppLinksJsonParser().parse(apps(app("First App"), invalidApp, app("Last App"))),
                invalidApp);
        assertEquals(/* expected */ 1, logRecords.size(), invalidApp);
        assertEquals(Level.WARNING, logRecords.get(/* index */ 0).getLevel(), invalidApp);
        final String log = getLog().get(/* index */ 0);
        assertTrue(log.contains("index 1"), log);
        for (final String expectedProblem : expectedProblems) {
            assertTrue(log.contains(expectedProblem), log);
        }
        assertFalse(log.contains("example.com"), log);
    }

    /**
     * @return the log as the server's administrator sees it, including the exceptions, with one element per record
     */
    private List<String> getLog() {
        final List<String> result = new ArrayList<>();
        for (final LogRecord logRecord : logRecords) {
            result.add(new SimpleFormatter().format(logRecord));
        }
        return result;
    }

    @Test
    public void testNoAppsProvided() {
        for (final String json : Arrays.asList(/* variable not set */ null, "", " \t\r\n ", "{\"apps\":[]}",
                " { \"apps\" : [ ] } ")) {
            assertEquals(Collections.emptyList(), parseWithoutWarning(json), json);
        }
    }

    @Test
    public void testAppsKeepTheirOrder() {
        assertEquals(
                Arrays.asList(new CompetitorAppLink("B", INVITATION_URL_TEMPLATE, OPEN_REGATTA_URL_TEMPLATE),
                        createLink("C"), createLink("A")),
                parseWithoutWarning(apps("{\"openRegattaUrlTemplate\": \"" + OPEN_REGATTA_URL_TEMPLATE
                        + "\", \"invitationUrlTemplate\": \"" + INVITATION_URL_TEMPLATE + "\", \"name\": \"B\"}",
                        app("C"), app("A"))));
    }

    /**
     * In the environment of a server, the name of an app is more likely to survive with all non-ASCII characters
     * escaped.
     */
    @Test
    public void testNonAsciiAndEscapedCharacters() {
        assertEquals(
                Arrays.asList(createLink("P\u00fchap\u00e4ev \ud83d\ude00"), createLink("\"A\" / B \\ C"),
                        createLink("\u5e06\u8239")),
                parseWithoutWarning(apps(app("P\\u00fchap\\u00E4ev \\uD83D\\uDE00"), app("\\\"A\\\" \\/ B \\\\ C"),
                        app("\u5e06\u8239"))));
    }

    @Test
    public void testOpenRegattaUrlTemplateIsOptional() {
        for (final String json : Arrays.asList(app("My App"),
                app("My App").replace("}\"}", "}\", \"openRegattaUrlTemplate\": null}"),
                app("My App").replace("}\"}", "}\", \"openRegattaUrlTemplate\": \" \"}"))) {
            final List<CompetitorAppLink> links = parseWithoutWarning(apps(json));
            assertEquals(Arrays.asList(createLink("My App")), links, json);
            assertFalse(links.get(/* index */ 0).isSupportsOpenRegattas(), json);
        }
    }

    @Test
    public void testUnknownKeysAreIgnored() {
        assertEquals(Arrays.asList(createLink("My App")),
                parseWithoutWarning("{\"version\": 2, \"comment\": {\"a\": [1.5, true, null]}, \"apps\": ["
                        + app("My App").replace("{\"name\"", "{\"Name\": 5, \"icon\": {\"url\": []}, \"name\"")
                        + "], \"Apps\": 1}"));
    }

    @Test
    public void testTextThatIsNotJson() {
        for (final String json : Arrays.asList("My App", "'{\"apps\": []}'", "{", "}", "[", "{\"apps\"", "{\"apps\": ",
                "{\"apps\": [", "{\"apps\": [" + app("My App"), "{\"apps\": [" + app("My App") + "]",
                // without the double quotes, as a shell leaves it if the single quotes around the text are missing
                apps(app("My App")).replace("\"", ""),
                // the end of the text has been cut off
                "{\"apps\": [{\"name\": \"My A", "{\"apps\": [{\"name\": \"My App\\", "{\"apps\": [{\"name\": \"\\u00",
                // more than one value
                apps(app("My App")) + apps(app("My App")), apps(app("My App")) + "]",
                // json-simple throws a NumberFormatException here instead of a ParseException
                "{\"version\": 99999999999999999999, \"apps\": [" + app("My App") + "]}", "\ufeff{}")) {
            assertIgnoredWithOneWarning(json);
        }
    }

    @Test
    public void testJsonWithoutListOfApps() {
        for (final String json : Arrays.asList("[]", "[" + app("My App") + "]", "5", "1.5", "true", "null", "\"apps\"",
                "{}", app("My App"), "{\"Apps\": [" + app("My App") + "]}", "{\"apps\": null}",
                "{\"apps\": " + app("My App") + "}", "{\"apps\": \"My App\"}", "{\"apps\": 5}", "{\"apps\": false}")) {
            assertIgnoredWithOneWarning(json);
            assertTrue(getLog().get(/* index */ 0).contains("\"apps\""), getLog().get(/* index */ 0));
        }
    }

    @Test
    public void testInvalidAppsAreIgnored() {
        // missing and invalid values
        assertAppIgnoredWithOneWarning("{}", "INVALID_NAME", "INVALID_INVITATION_URL_TEMPLATE");
        assertAppIgnoredWithOneWarning("{\"name\": \"My App\"}", "INVALID_INVITATION_URL_TEMPLATE");
        assertAppIgnoredWithOneWarning("{\"name\": null, \"invitationUrlTemplate\": null}", "INVALID_NAME",
                "INVALID_INVITATION_URL_TEMPLATE");
        assertAppIgnoredWithOneWarning(app("My\\nApp"), "INVALID_NAME");
        assertAppIgnoredWithOneWarning(app("My App").replace("https:", "http:"), "INVALID_INVITATION_URL_TEMPLATE");
        assertAppIgnoredWithOneWarning(app("My App").replace("{checkinUrl}", "{unknown}"),
                "INVALID_INVITATION_URL_TEMPLATE");
        assertAppIgnoredWithOneWarning(
                app("My App").replace("}\"}", "}\", \"openRegattaUrlTemplate\": \"" + INVITATION_URL_TEMPLATE + "\"}"),
                "INVALID_OPEN_REGATTA_URL_TEMPLATE");
        // wrong types
        for (final String app : Arrays.asList("null", "5", "true", "\"" + INVITATION_URL_TEMPLATE + "\"", "[]",
                "[" + app("My App") + "]", app("My App").replace("\"My App\"", "5"),
                app("My App").replace("\"My App\"", "[\"My App\"]"),
                app("My App").replace("\"" + INVITATION_URL_TEMPLATE + "\"",
                        "{\"url\": \"" + INVITATION_URL_TEMPLATE + "\"}"),
                app("My App").replace("}\"}", "}\", \"openRegattaUrlTemplate\": false}"))) {
            assertAppIgnoredWithOneWarning(app, "not a JSON object with strings");
        }
    }

    @Test
    public void testEachInvalidAppHasItsOwnWarning() {
        assertEquals(Arrays.asList(createLink("My App")),
                new CompetitorAppLinksJsonParser().parse(apps("5", "{\"name\": \"A\"}", app("My App"), "null")));
        final List<String> log = getLog();
        assertEquals(/* expected */ 3, log.size());
        assertTrue(log.get(/* index */ 0).contains("index 0"), log.get(/* index */ 0));
        assertTrue(log.get(/* index */ 1).contains("index 1"), log.get(/* index */ 1));
        assertTrue(log.get(/* index */ 2).contains("index 3"), log.get(/* index */ 2));
    }

    @Test
    public void testFirstOfSeveralAppsWithTheSameNameIsUsed() {
        final String otherUrlTemplate = "https://other.example.com/#{checkinUrl}";
        for (final String name : Arrays.asList("First App", " First App ")) {
            assertAppIgnoredWithOneWarning(app(name).replace(INVITATION_URL_TEMPLATE, otherUrlTemplate),
                    "DUPLICATE_NAME");
        }
        // an app that is left out does not reserve its name
        logRecords.clear();
        assertEquals(
                Arrays.asList(
                        new CompetitorAppLink("My App", otherUrlTemplate, /* openRegattaUrlTemplateOrNull */ null)),
                new CompetitorAppLinksJsonParser().parse(apps("{\"name\": \"My App\"}",
                        app("My App").replace(INVITATION_URL_TEMPLATE, otherUrlTemplate))));
        assertEquals(/* expected */ 1, logRecords.size());
    }

    @Test
    public void testAppWithTheNameOfSailInsightIsIgnored() {
        assertAppIgnoredWithOneWarning(app(CompetitorAppLink.SAIL_INSIGHT_NAME), "DUPLICATE_NAME");
        assertAppIgnoredWithOneWarning(app("sail insight"), "DUPLICATE_NAME");
    }

    /**
     * Runs {@code runnable} in a thread whose stack has the default size of Java on a 64 bit system. The build runs the
     * tests with a stack that is a hundred times larger, which could hide a {@link StackOverflowError}.
     */
    private static void runWithDefaultStackSize(final Runnable runnable)
            throws InterruptedException, ExecutionException {
        final FutureTask<Void> task = new FutureTask<>(runnable, /* result */ null);
        new Thread(/* group */ null, task, "Test with default stack size", /* stackSize */ 1024 * 1024).start();
        // throws an exception with any failure, including assertions, as its cause
        task.get();
    }

    /**
     * A parser that calls itself for each level of nesting would end with a {@link StackOverflowError}, which is not
     * caught because it is not an exception.
     */
    @Test
    public void testDeeplyNestedText() throws InterruptedException, ExecutionException {
        final int depth = 200_000;
        for (final String[] openAndClose : new String[][] { { "[", "]" }, { "{\"a\":", "}" } }) {
            final String open = String.join("", Collections.nCopies(depth, openAndClose[0]));
            final String close = String.join("", Collections.nCopies(depth, openAndClose[1]));
            final String nested = open + "1" + close;
            runWithDefaultStackSize(() -> {
                assertIgnoredWithOneWarning(nested);
                assertIgnoredWithOneWarning(open);
                assertAppIgnoredWithOneWarning(nested);
                assertAppIgnoredWithOneWarning(app("My App").replace("\"My App\"", nested));
                logRecords.clear();
                assertEquals(Arrays.asList(createLink("My App")), parseWithoutWarning(
                        apps(app("My App").replace("{\"name\"", "{\"icon\": " + nested + ", \"name\""))));
            });
        }
    }

    @Test
    public void testLongText() {
        final String longText = String.join("", Collections.nCopies(/* n */ 1_000_000, "a"));
        assertAppIgnoredWithOneWarning(app(longText), "INVALID_NAME");
        assertAppIgnoredWithOneWarning(app("My App").replace("{checkinUrl}", "{" + longText + "}"),
                "INVALID_INVITATION_URL_TEMPLATE");
        assertAppIgnoredWithOneWarning(app("My App").replace("{checkinUrl}", "{checkinUrl}" + longText),
                "INVALID_INVITATION_URL_TEMPLATE");
    }

    /**
     * The exceptions that json-simple throws if something follows after the end of the JSON object or if a number is
     * too large quote what it has found. No warning shall repeat a part of the text, not even as part of such an
     * exception.
     */
    @Test
    public void testWarningDoesNotContainPartsOfTheText() {
        final String largeNumber = "99999999999999999999";
        for (final String quotedText : Arrays.asList("\"" + INVITATION_URL_TEMPLATE + "\"", largeNumber)) {
            assertIgnoredWithOneWarning(apps(app("My App")) + " " + quotedText);
            final String log = getLog().get(/* index */ 0);
            assertFalse(log.contains(INVITATION_URL_TEMPLATE), log);
            assertFalse(log.contains(largeNumber), log);
        }
    }
}
