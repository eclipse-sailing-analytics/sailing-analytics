package com.sap.sailing.domain.common;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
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
     * @return the problems of all {@code links} as described by {@link CompetitorAppLink#getProblems()}, plus
     *         {@link Problem#DUPLICATE_NAME} if a name occurs more than once; an empty set if the list can be used
     */
    public static Set<Problem> getProblems(final Iterable<CompetitorAppLink> links) {
        final Set<Problem> problems = EnumSet.noneOf(Problem.class);
        final Set<String> names = new HashSet<>();
        for (final CompetitorAppLink link : links) {
            problems.addAll(link.getProblems());
            if (!names.add(link.getName())) {
                problems.add(Problem.DUPLICATE_NAME);
            }
        }
        return problems;
    }

    @Override
    public String toString() {
        return "CompetitorAppLinksConfiguration [ownLinks=" + ownLinks + ", defaultLinks=" + defaultLinks + "]";
    }
}
