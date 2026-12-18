package com.sap.sailing.gwt.ui.adminconsole;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import com.google.gwt.aria.client.Roles;
import com.google.gwt.user.client.ui.Focusable;
import com.google.gwt.user.client.ui.Grid;
import com.google.gwt.user.client.ui.Label;
import com.google.gwt.user.client.ui.TextBox;
import com.google.gwt.user.client.ui.Widget;
import com.sap.sailing.domain.common.CompetitorAppLink;
import com.sap.sailing.domain.common.CompetitorAppLink.Problem;
import com.sap.sailing.domain.common.CompetitorAppLinksConfiguration;
import com.sap.sailing.gwt.ui.client.StringMessages;
import com.sap.sse.gwt.client.dialog.DataEntryDialog;

/**
 * Creates or edits a {@link CompetitorAppLink}. The dialog can be confirmed only if the server would accept the result;
 * see {@link CompetitorAppLinksConfiguration#getProblems(Iterable)}.
 */
class CompetitorAppLinkDialog extends DataEntryDialog<CompetitorAppLink> {
    private static final int VISIBLE_LENGTH_OF_URL_TEMPLATES = 100;

    private final StringMessages stringMessages;
    private final TextBox nameTextBox;
    private final TextBox invitationUrlTemplateTextBox;
    private final TextBox openRegattaUrlTemplateTextBox;

    /**
     * @param linkToEditOrNull
     *            {@code null} to create a new link
     * @param otherLinks
     *            the links to which the edited one will be added, without {@code linkToEditOrNull}
     */
    CompetitorAppLinkDialog(final String title, final CompetitorAppLink linkToEditOrNull,
            final List<CompetitorAppLink> otherLinks, final StringMessages stringMessages,
            final DialogCallback<CompetitorAppLink> callback) {
        super(title, /* message */ null, stringMessages.ok(), stringMessages.cancel(),
                link -> getErrorMessageOrNull(link, otherLinks, stringMessages), callback);
        this.stringMessages = stringMessages;
        ensureDebugId("CompetitorAppLinkDialog");
        nameTextBox = createTextBox(linkToEditOrNull == null ? "" : linkToEditOrNull.getName());
        nameTextBox.setMaxLength(CompetitorAppLink.MAXIMUM_NAME_LENGTH);
        nameTextBox.ensureDebugId("NameTextBox");
        // the labels in front of the text boxes are not associated with them, so screen readers need these
        Roles.getTextboxRole().setAriaLabelProperty(nameTextBox.getElement(), stringMessages.name());
        invitationUrlTemplateTextBox = createTextBox(
                linkToEditOrNull == null ? "" : linkToEditOrNull.getInvitationUrlTemplate(),
                VISIBLE_LENGTH_OF_URL_TEMPLATES);
        invitationUrlTemplateTextBox.ensureDebugId("InvitationUrlTemplateTextBox");
        Roles.getTextboxRole().setAriaLabelProperty(invitationUrlTemplateTextBox.getElement(),
                stringMessages.invitationUrlTemplate());
        openRegattaUrlTemplateTextBox = createTextBox(
                linkToEditOrNull == null ? "" : linkToEditOrNull.getOpenRegattaUrlTemplate(),
                VISIBLE_LENGTH_OF_URL_TEMPLATES);
        openRegattaUrlTemplateTextBox.ensureDebugId("OpenRegattaUrlTemplateTextBox");
        Roles.getTextboxRole().setAriaLabelProperty(openRegattaUrlTemplateTextBox.getElement(),
                stringMessages.openRegattaUrlTemplate());
    }

    /**
     * Shows one problem at a time, starting with the first input field, because an empty dialog would otherwise start
     * with a list of errors.
     */
    private static String getErrorMessageOrNull(final CompetitorAppLink link, final List<CompetitorAppLink> otherLinks,
            final StringMessages stringMessages) {
        final List<CompetitorAppLink> allLinks = new ArrayList<>(otherLinks);
        allLinks.add(link);
        final Set<Problem> problems = CompetitorAppLinksConfiguration.getProblems(allLinks);
        final Iterator<Problem> problemsInOrderOfDeclaration = problems.iterator();
        return problemsInOrderOfDeclaration.hasNext()
                ? getErrorMessage(problemsInOrderOfDeclaration.next(), stringMessages)
                : null;
    }

    private static String getErrorMessage(final Problem problem, final StringMessages stringMessages) {
        final String result;
        switch (problem) {
        case INVALID_NAME:
            result = stringMessages.invalidCompetitorAppName(CompetitorAppLink.MAXIMUM_NAME_LENGTH);
            break;
        case DUPLICATE_NAME:
            result = stringMessages.competitorAppWithThisNameAlreadyExists();
            break;
        case INVALID_INVITATION_URL_TEMPLATE:
            result = stringMessages.invalidInvitationUrlTemplate(CompetitorAppLink.CHECKIN_URL_PLACEHOLDER,
                    CompetitorAppLink.MAXIMUM_URL_TEMPLATE_LENGTH);
            break;
        case INVALID_OPEN_REGATTA_URL_TEMPLATE:
            result = stringMessages.invalidOpenRegattaUrlTemplate(CompetitorAppLink.SERVER_PLACEHOLDER,
                    CompetitorAppLink.REGATTA_NAME_PLACEHOLDER, CompetitorAppLink.SECRET_PLACEHOLDER,
                    CompetitorAppLink.EVENT_ID_PLACEHOLDER, CompetitorAppLink.MAXIMUM_URL_TEMPLATE_LENGTH);
            break;
        default:
            throw new IllegalArgumentException("Unknown problem " + problem);
        }
        return result;
    }

    @Override
    protected CompetitorAppLink getResult() {
        return new CompetitorAppLink(nameTextBox.getText(), invitationUrlTemplateTextBox.getText(),
                openRegattaUrlTemplateTextBox.getText());
    }

    @Override
    protected Widget getAdditionalWidget() {
        final Grid formGrid = new Grid(/* rows */ 5, /* columns */ 2);
        formGrid.setWidget(/* row */ 0, /* column */ 0, new Label(stringMessages.name() + ":"));
        formGrid.setWidget(/* row */ 0, /* column */ 1, nameTextBox);
        formGrid.setWidget(/* row */ 1, /* column */ 0, new Label(stringMessages.invitationUrlTemplate() + ":"));
        formGrid.setWidget(/* row */ 1, /* column */ 1, invitationUrlTemplateTextBox);
        formGrid.setWidget(/* row */ 2, /* column */ 1,
                new Label(stringMessages.invitationUrlTemplateHint(CompetitorAppLink.CHECKIN_URL_PLACEHOLDER)));
        formGrid.setWidget(/* row */ 3, /* column */ 0, new Label(stringMessages.openRegattaUrlTemplate() + ":"));
        formGrid.setWidget(/* row */ 3, /* column */ 1, openRegattaUrlTemplateTextBox);
        formGrid.setWidget(/* row */ 4, /* column */ 1,
                new Label(stringMessages.openRegattaUrlTemplateHint(CompetitorAppLink.SERVER_PLACEHOLDER,
                        CompetitorAppLink.REGATTA_NAME_PLACEHOLDER, CompetitorAppLink.SECRET_PLACEHOLDER,
                        CompetitorAppLink.EVENT_ID_PLACEHOLDER)));
        return formGrid;
    }

    @Override
    protected Focusable getInitialFocusWidget() {
        return nameTextBox;
    }
}
