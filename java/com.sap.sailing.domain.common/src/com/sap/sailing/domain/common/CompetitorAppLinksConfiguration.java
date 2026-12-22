package com.sap.sailing.domain.common;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.sap.sailing.domain.common.CompetitorAppLink.Problem;
import com.sap.sse.common.Util;

/**
 * Tells which apps a server offers to competitors in addition to Sail Insight, and where this list comes from. There
 * are two sources:
 * <ul>
 * <li>The server's <em>own</em> links are edited by an administrator and stored in the server's database.</li>
 * <li>The <em>default</em> links are provided by whoever operates the server, through the server's environment. They
 * are used only as long as the server has no own links.</li>
 * </ul>
 * 
 * Having no own links ({@link #getOwnLinksOrNull()} returns {@code null}) is different from having an empty list of own
 * links: with the latter, an administrator has decided that this server offers no other app, regardless of any default.
 * Callers who only want to know which apps to offer use {@link #getEffectiveLinks()}.
 * <p>
 * Objects of this class can't be modified. This allows a server to replace its configuration in one step while other
 * threads are reading it.
 */
public class CompetitorAppLinksConfiguration implements Serializable {
    private static final long serialVersionUID = -6312188821364329542L;

    /**
     * White space that {@link String#trim()} leaves in place, and the space; not {@code \s}, which means something else
     * in Java than in JavaScript
     */
    private static final String SPACES = "[ \\u00a0\\u1680\\u2000-\\u200a\\u202f\\u205f\\u3000]+";

    /**
     * The characters that Unicode marks as default ignorable, except those that need two {@code char}s; for these, see
     * {@link #isInvisibleCharacterOfTwoChars(int)}
     */
    private static final String INVISIBLE_CHARACTERS = "[\\u00ad\\u034f\\u061c\\u115f\\u1160\\u17b4\\u17b5"
            + "\\u180b-\\u180f\\u200b-\\u200f\\u202a-\\u202e\\u2060-\\u206f\\u3164\\ufe00-\\ufe0f\\ufeff\\uffa0"
            + "\\ufff0-\\ufff8]";

    /**
     * The last character whose case is ignored when names are compared. Up to here, in Latin-1 and Latin Extended-A,
     * Java and JavaScript change the case alike; beyond, they don't for letters that Unicode has added since Java 8.
     */
    private static final char LAST_CHARACTER_TO_LOWER_CASE = '\u017f';

    // The following fields are deliberately not final because GWT RPC does not serialize final fields
    private ArrayList<CompetitorAppLink> ownLinks;
    private ArrayList<CompetitorAppLink> defaultLinks;

    @Deprecated
    CompetitorAppLinksConfiguration() {
        // for GWT RPC serialization only
    }

    /**
     * @param ownLinksOrNull
     *            {@code null} if the server has no own links and hence uses the {@code defaultLinks}
     */
    public CompetitorAppLinksConfiguration(final Iterable<CompetitorAppLink> ownLinksOrNull,
            final Iterable<CompetitorAppLink> defaultLinks) {
        this.ownLinks = ownLinksOrNull == null ? null : copy(ownLinksOrNull);
        this.defaultLinks = copy(defaultLinks);
    }

    private static ArrayList<CompetitorAppLink> copy(final Iterable<CompetitorAppLink> links) {
        final ArrayList<CompetitorAppLink> copy = new ArrayList<>();
        Util.addAll(links, copy);
        return copy;
    }

    /**
     * @return {@code null} if the server has no own links; an empty list if the server has been configured to offer no
     *         other app
     */
    public List<CompetitorAppLink> getOwnLinksOrNull() {
        return ownLinks == null ? null : Collections.unmodifiableList(ownLinks);
    }

    public List<CompetitorAppLink> getDefaultLinks() {
        return Collections.unmodifiableList(defaultLinks);
    }

    /**
     * @return the apps to offer to competitors, in the order in which to show them: the server's own links if there are
     *         any, even if their list is empty, or else the default links
     */
    public List<CompetitorAppLink> getEffectiveLinks() {
        return ownLinks == null ? getDefaultLinks() : getOwnLinksOrNull();
    }

    /**
     * Checks a list of links before it becomes part of a configuration.
     * 
     * @param links
     *            a {@code null} element counts as an app without name and invitation template
     * @return the problems of all {@code links} as described by {@link CompetitorAppLink#getProblems()}, plus
     *         {@link Problem#DUPLICATE_NAME} if a name occurs more than once or is
     *         {@link CompetitorAppLink#SAIL_INSIGHT_NAME}; an empty set if the list can be used
     */
    public static Set<Problem> getProblems(final Iterable<CompetitorAppLink> links) {
        final Set<Problem> problems = EnumSet.noneOf(Problem.class);
        // invitations always offer Sail Insight, so its name is taken
        final Set<String> comparableNames = new HashSet<>(
                Collections.singleton(getComparableName(CompetitorAppLink.SAIL_INSIGHT_NAME)));
        for (final CompetitorAppLink link : links) {
            if (link == null) {
                problems.add(Problem.INVALID_NAME);
                problems.add(Problem.INVALID_INVITATION_URL_TEMPLATE);
            } else {
                problems.addAll(link.getProblems());
                if (link.getName() != null && !comparableNames.add(getComparableName(link.getName()))) {
                    problems.add(Problem.DUPLICATE_NAME);
                }
            }
        }
        return problems;
    }

    /**
     * @return {@code name} without invisible characters, with each run of white space inside it replaced by a single
     *         space and none at its ends, and with the case of the characters up to
     *         {@link #LAST_CHARACTER_TO_LOWER_CASE} removed; names with the same result look alike, and a name with an
     *         empty result looks blank
     */
    static String getComparableName(final String name) {
        // a regular expression would see a character of two chars as one in Java, but as two in JavaScript
        final StringBuilder withoutInvisibleCharactersOfTwoChars = new StringBuilder();
        int index = 0;
        while (index < name.length()) {
            final int codePoint = name.codePointAt(index);
            final int end = index + Character.charCount(codePoint);
            if (!isInvisibleCharacterOfTwoChars(codePoint)) {
                withoutInvisibleCharactersOfTwoChars.append(name.substring(index, end));
            }
            index = end;
        }
        final String visibleName = withoutInvisibleCharactersOfTwoChars.toString().replaceAll(INVISIBLE_CHARACTERS, "")
                .replaceAll(SPACES, " ").trim();
        final StringBuilder result = new StringBuilder();
        for (final char character : visibleName.toCharArray()) {
            // via upper case, so that, e.g., the long s counts as an s
            result.append(character <= LAST_CHARACTER_TO_LOWER_CASE
                    ? String.valueOf(character).toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT)
                    : String.valueOf(character));
        }
        return result.toString();
    }

    /**
     * @return whether Unicode marks {@code codePoint}, which needs two {@code char}s, as default ignorable
     */
    private static boolean isInvisibleCharacterOfTwoChars(final int codePoint) {
        return codePoint >= 0x1bca0 && codePoint <= 0x1bca3 || codePoint >= 0x1d173 && codePoint <= 0x1d17a
                || codePoint >= 0xe0000 && codePoint <= 0xe0fff;
    }

    @Override
    public String toString() {
        return "CompetitorAppLinksConfiguration [ownLinks=" + ownLinks + ", defaultLinks=" + defaultLinks + "]";
    }
}
