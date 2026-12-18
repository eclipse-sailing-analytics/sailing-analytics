package com.sap.sailing.gwt.ui.adminconsole;

import java.util.function.Predicate;

import com.google.gwt.aria.client.Roles;
import com.google.gwt.user.client.rpc.AsyncCallback;
import com.google.gwt.user.client.ui.HasVerticalAlignment;
import com.google.gwt.user.client.ui.HorizontalPanel;
import com.google.gwt.user.client.ui.Label;
import com.sap.sailing.domain.common.CompetitorAppLink;
import com.sap.sailing.domain.common.CompetitorAppLinksConfiguration;
import com.sap.sailing.gwt.ui.client.SailingServiceAsync;
import com.sap.sailing.gwt.ui.client.StringMessages;
import com.sap.sse.gwt.client.Notification;
import com.sap.sse.gwt.client.Notification.NotificationType;
import com.sap.sse.gwt.client.controls.GenericListBox;

/**
 * Lets an organizer choose the app for which a link and its QR code are shown. Sail Insight always comes first and is
 * selected initially. The panel becomes visible only if this server has other apps to choose from.
 */
class CompetitorAppSelectionPanel extends HorizontalPanel {
    private final GenericListBox<CompetitorAppLink> appListBox;

    private boolean applicable = true;

    /**
     * @param appFilter
     *            tells which of the server's apps can be used for the link
     * @param selectionChangedCallback
     *            run when the user has selected another app
     */
    CompetitorAppSelectionPanel(final SailingServiceAsync sailingService, final StringMessages stringMessages,
            final Predicate<CompetitorAppLink> appFilter, final Runnable selectionChangedCallback) {
        appListBox = new GenericListBox<>(
                appOrNull -> appOrNull == null ? stringMessages.sailInSightName() : appOrNull.getName());
        appListBox.ensureDebugId("CompetitorAppListBox");
        // the label in front of the list box is not associated with it, so screen readers need this
        Roles.getListboxRole().setAriaLabelProperty(appListBox.getElement(), stringMessages.competitorApp());
        appListBox.addItem((CompetitorAppLink) /* Sail Insight */ null);
        appListBox.addChangeHandler(event -> selectionChangedCallback.run());
        setSpacing(5);
        setVerticalAlignment(HasVerticalAlignment.ALIGN_MIDDLE);
        add(new Label(stringMessages.competitorApp() + ":"));
        add(appListBox);
        updateVisibility();
        sailingService.getCompetitorAppLinksConfiguration(new AsyncCallback<CompetitorAppLinksConfiguration>() {
            @Override
            public void onSuccess(final CompetitorAppLinksConfiguration configuration) {
                for (final CompetitorAppLink app : configuration.getEffectiveLinks()) {
                    if (appFilter.test(app)) {
                        appListBox.addItem(app);
                    }
                }
                updateVisibility();
            }

            @Override
            public void onFailure(final Throwable caught) {
                Notification.notify(stringMessages.errorLoadingCompetitorApps(caught.getMessage()),
                        NotificationType.ERROR);
            }
        });
    }

    /**
     * @return {@code null} if the link shall open Sail Insight
     */
    CompetitorAppLink getSelectedAppOrNull() {
        return applicable ? appListBox.getValue() : null;
    }

    /**
     * @param applicable
     *            {@code false} if the object for which the link is shown can be used with Sail Insight only. The user's
     *            selection is remembered until an object is shown again for which it can be used.
     */
    void setApplicable(final boolean applicable) {
        this.applicable = applicable;
        updateVisibility();
    }

    private void updateVisibility() {
        setVisible(applicable && appListBox.getItemCount() > 1);
    }
}
