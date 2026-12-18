package com.sap.sailing.server.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

import com.sap.sailing.domain.common.CompetitorAppLink;
import com.sap.sailing.domain.common.CompetitorAppLink.Problem;
import com.sap.sailing.domain.common.CompetitorAppLinksConfiguration;

/**
 * Reads the {@link CompetitorAppLink}s that a server uses by default from the JSON text in the server's environment.
 * Example:
 * 
 * <pre>
 * {"apps": [{
 *   "name": "My App",
 *   "invitationUrlTemplate": "https://app.example.com/join#checkin={checkinUrl}",
 *   "openRegattaUrlTemplate": "https://app.example.com/join#server={server}&amp;event_id={event_id}&amp;regatta_name={regatta_name}&amp;secret={secret}"
 * }]}
 * </pre>
 * 
 * The {@code openRegattaUrlTemplate} is optional. Unknown keys are ignored.
 * <p>
 * The text is written by hand into a server's environment. A mistake in it must not keep the server from starting.
 * Therefore, an app that can't be used is left out, a text that can't be read at all leads to an empty list, and both
 * are logged as a warning that tells what to correct.
 */
class CompetitorAppLinksJsonParser {
    private static final Logger logger = Logger.getLogger(CompetitorAppLinksJsonParser.class.getName());

    private static final String APPS = "apps";
    private static final String NAME = "name";
    private static final String INVITATION_URL_TEMPLATE = "invitationUrlTemplate";
    private static final String OPEN_REGATTA_URL_TEMPLATE = "openRegattaUrlTemplate";

    /**
     * @param jsonOrNull
     *            {@code null} or empty if no default apps are provided
     * @return the valid apps in the order in which they were found; never {@code null}
     */
    List<CompetitorAppLink> parse(final String jsonOrNull) {
        final List<CompetitorAppLink> result = new ArrayList<>();
        if (jsonOrNull != null && !jsonOrNull.trim().isEmpty()) {
            try {
                final Object json = new JSONParser().parse(jsonOrNull);
                final Object apps = json instanceof JSONObject ? ((JSONObject) json).get(APPS) : null;
                if (apps instanceof JSONArray) {
                    int index = 0;
                    for (final Object app : (JSONArray) apps) {
                        addIfValid(app, index++, result);
                    }
                } else {
                    logger.warning(
                            "Ignoring the default links to apps offered to competitors because they are not a JSON"
                                    + " object with an array named \"" + APPS + "\"");
                }
            } catch (final ParseException e) {
                // the exceptions themselves aren't logged because their messages may quote a part of the text
                logger.warning("Ignoring the default links to apps offered to competitors because they are not valid"
                        + " JSON; see position " + e.getPosition());
            } catch (final RuntimeException e) {
                logger.warning("Ignoring the default links to apps offered to competitors because they can't be read: "
                        + e.getClass().getName());
            }
        }
        return result;
    }

    private void addIfValid(final Object app, final int index, final List<CompetitorAppLink> validLinks) {
        if (app instanceof JSONObject && isStringOrNull(app, NAME) && isStringOrNull(app, INVITATION_URL_TEMPLATE)
                && isStringOrNull(app, OPEN_REGATTA_URL_TEMPLATE)) {
            final JSONObject appObject = (JSONObject) app;
            final List<CompetitorAppLink> validLinksAndNewLink = new ArrayList<>(validLinks);
            validLinksAndNewLink.add(
                    new CompetitorAppLink((String) appObject.get(NAME), (String) appObject.get(INVITATION_URL_TEMPLATE),
                            (String) appObject.get(OPEN_REGATTA_URL_TEMPLATE)));
            final Set<Problem> problems = CompetitorAppLinksConfiguration.getProblems(validLinksAndNewLink);
            if (problems.isEmpty()) {
                validLinks.add(validLinksAndNewLink.get(validLinks.size()));
            } else {
                logger.warning("Ignoring the default app offered to competitors at index " + index + ": " + problems);
            }
        } else {
            logger.warning("Ignoring the default app offered to competitors at index " + index
                    + " because it is not a JSON object with strings");
        }
    }

    private boolean isStringOrNull(final Object app, final String key) {
        final Object value = ((JSONObject) app).get(key);
        return value == null || value instanceof String;
    }
}
