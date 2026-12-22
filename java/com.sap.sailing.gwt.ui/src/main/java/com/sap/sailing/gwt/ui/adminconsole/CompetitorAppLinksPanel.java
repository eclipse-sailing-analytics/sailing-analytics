package com.sap.sailing.gwt.ui.adminconsole;

import static com.sap.sse.security.ui.client.component.DefaultActionsImagesBarCell.ACTION_DELETE;
import static com.sap.sse.security.ui.client.component.DefaultActionsImagesBarCell.ACTION_UPDATE;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import com.google.gwt.core.client.GWT;
import com.google.gwt.event.dom.client.ClickHandler;
import com.google.gwt.user.cellview.client.CellTable;
import com.google.gwt.user.cellview.client.TextColumn;
import com.google.gwt.user.client.Window;
import com.google.gwt.user.client.rpc.AsyncCallback;
import com.google.gwt.user.client.ui.Button;
import com.google.gwt.user.client.ui.CaptionPanel;
import com.google.gwt.user.client.ui.HorizontalPanel;
import com.google.gwt.user.client.ui.Label;
import com.google.gwt.user.client.ui.VerticalPanel;
import com.google.gwt.view.client.ListDataProvider;
import com.sap.sailing.domain.common.CompetitorAppLink;
import com.sap.sailing.domain.common.CompetitorAppLinksConfiguration;
import com.sap.sailing.gwt.ui.client.SailingServiceWriteAsync;
import com.sap.sailing.gwt.ui.client.StringMessages;
import com.sap.sse.gwt.adminconsole.AdminConsoleTableResources;
import com.sap.sse.gwt.client.ErrorReporter;
import com.sap.sse.gwt.client.Notification;
import com.sap.sse.gwt.client.Notification.NotificationType;
import com.sap.sse.gwt.client.celltable.BaseCelltable;
import com.sap.sse.gwt.client.dialog.DataEntryDialog.DialogCallback;
import com.sap.sse.security.shared.impl.SecuredSecurityTypes.ServerActions;
import com.sap.sse.security.ui.client.UserService;
import com.sap.sse.security.ui.client.component.DefaultActionsImagesBarCell;

/**
 * Shows and edits the apps that this server offers to competitors in addition to Sail Insight. Every change is sent to
 * the server immediately. The first change to the server's default list turns it into the server's own list.
 * <p>
 * Use this panel only for users with the permission {@link ServerActions#CONFIGURE_COMPETITOR_APP_LINKS}.
 */
class CompetitorAppLinksPanel extends CaptionPanel {
    private final SailingServiceWriteAsync sailingServiceWrite;
    private final ErrorReporter errorReporter;
    private final StringMessages stringMessages;
    private final Label statusLabel;
    private final ListDataProvider<CompetitorAppLink> linksShown;
    private final Button addButton;
    private final Button resetButton;

    /**
     * {@code false} from sending any request until the panel shows the server's answer to {@link #refresh()}. A change
     * sends the whole list, so it must neither overtake another change nor be based on an outdated list.
     */
    private boolean editable;

    private boolean changeOnItsWay;

    /**
     * Used to ignore an answer to {@link #refresh()} if another request has been sent in the meantime
     */
    private int numberOfRequests;

    CompetitorAppLinksPanel(final SailingServiceWriteAsync sailingServiceWrite, final UserService userService,
            final ErrorReporter errorReporter, final StringMessages stringMessages) {
        super(stringMessages.competitorApps());
        this.sailingServiceWrite = sailingServiceWrite;
        this.errorReporter = errorReporter;
        this.stringMessages = stringMessages;
        ensureDebugId("CompetitorAppLinksPanel");
        statusLabel = new Label();
        statusLabel.ensureDebugId("StatusLabel");
        linksShown = new ListDataProvider<>();
        final Button refreshButton = new Button(stringMessages.refresh(), (ClickHandler) event -> refresh());
        refreshButton.ensureDebugId("RefreshButton");
        addButton = new Button(stringMessages.add(), (ClickHandler) event -> add());
        addButton.ensureDebugId("AddButton");
        resetButton = new Button(stringMessages.resetToDefault(), (ClickHandler) event -> resetToDefault());
        resetButton.ensureDebugId("ResetToDefaultButton");
        // compose the panel
        final HorizontalPanel buttonPanel = new HorizontalPanel();
        buttonPanel.setSpacing(5);
        buttonPanel.add(refreshButton);
        buttonPanel.add(addButton);
        buttonPanel.add(resetButton);
        final VerticalPanel contentPanel = new VerticalPanel();
        contentPanel.setSpacing(5);
        contentPanel.add(new Label(stringMessages.competitorAppsHint()));
        contentPanel.add(statusLabel);
        contentPanel.add(buttonPanel);
        contentPanel.add(createTable(userService));
        setContentWidget(contentPanel);
        refresh();
    }

    private CellTable<CompetitorAppLink> createTable(final UserService userService) {
        final AdminConsoleTableResources tableResources = GWT.create(AdminConsoleTableResources.class);
        final CellTable<CompetitorAppLink> table = new BaseCelltable<>(/* pageSize */ 10000, tableResources);
        table.ensureDebugId("CompetitorAppLinksTable");
        table.setEmptyTableWidget(new Label(stringMessages.noCompetitorApps()));
        table.addColumn(createTextColumn(CompetitorAppLink::getName), stringMessages.name());
        table.addColumn(createTextColumn(CompetitorAppLink::getInvitationUrlTemplate),
                stringMessages.invitationUrlTemplate());
        table.addColumn(createTextColumn(CompetitorAppLink::getOpenRegattaUrlTemplate),
                stringMessages.openRegattaUrlTemplate());
        final ServerActionsColumn<CompetitorAppLink, DefaultActionsImagesBarCell> actionsColumn = ServerActionsColumn
                .create(new DefaultActionsImagesBarCell(stringMessages), userService);
        actionsColumn.addAction(ACTION_UPDATE, ServerActions.CONFIGURE_COMPETITOR_APP_LINKS, this::edit);
        actionsColumn.addAction(ACTION_DELETE, ServerActions.CONFIGURE_COMPETITOR_APP_LINKS, this::remove);
        table.addColumn(actionsColumn, stringMessages.actions());
        linksShown.addDataDisplay(table);
        return table;
    }

    private TextColumn<CompetitorAppLink> createTextColumn(final Function<CompetitorAppLink, String> valueProvider) {
        return new TextColumn<CompetitorAppLink>() {
            @Override
            public String getValue(final CompetitorAppLink link) {
                return valueProvider.apply(link);
            }
        };
    }

    /**
     * Shows what the server has. While a change is on its way, this method does nothing because the panel will be
     * refreshed when the change has been answered. If the list can't be read, it can't be changed either until another
     * call of this method succeeds.
     */
    void refresh() {
        if (!changeOnItsWay) {
            final int requestNumber = ++numberOfRequests;
            setEditable(/* editable */ false, /* resettable */ false);
            sailingServiceWrite
                    .getCompetitorAppLinksConfiguration(new AsyncCallback<CompetitorAppLinksConfiguration>() {
                        @Override
                        public void onSuccess(final CompetitorAppLinksConfiguration configuration) {
                            if (requestNumber == numberOfRequests) {
                                show(configuration);
                            }
                        }

                        @Override
                        public void onFailure(final Throwable caught) {
                            if (requestNumber == numberOfRequests) {
                                final String message = stringMessages.errorLoadingCompetitorApps(caught.getMessage());
                                statusLabel.setText(message);
                                errorReporter.reportError(message);
                            }
                        }
                    });
        }
    }

    private void show(final CompetitorAppLinksConfiguration configuration) {
        final boolean hasOwnLinks = configuration.getOwnLinksOrNull() != null;
        statusLabel.setText(
                hasOwnLinks ? stringMessages.usingOwnCompetitorApps() : stringMessages.usingDefaultCompetitorApps());
        linksShown.setList(new ArrayList<>(configuration.getEffectiveLinks()));
        setEditable(/* editable */ true, /* resettable */ hasOwnLinks);
    }

    private void setEditable(final boolean editable, final boolean resettable) {
        this.editable = editable;
        addButton.setEnabled(editable);
        resetButton.setEnabled(resettable);
    }

    private void add() {
        final ArrayList<CompetitorAppLink> links = new ArrayList<>(linksShown.getList());
        showDialog(stringMessages.addCompetitorApp(), /* linkToEditOrNull */ null, /* otherLinks */ links,
                (final CompetitorAppLink newLink) -> {
                    links.add(newLink);
                    save(links);
                });
    }

    private void edit(final CompetitorAppLink link) {
        if (editable) {
            final ArrayList<CompetitorAppLink> links = new ArrayList<>(linksShown.getList());
            final int index = links.indexOf(link);
            final ArrayList<CompetitorAppLink> otherLinks = new ArrayList<>(links);
            otherLinks.remove(index);
            showDialog(stringMessages.editCompetitorApp(), link, otherLinks, (final CompetitorAppLink newLink) -> {
                links.set(index, newLink);
                save(links);
            });
        }
    }

    private void showDialog(final String title, final CompetitorAppLink linkToEditOrNull,
            final List<CompetitorAppLink> otherLinks, final Consumer<CompetitorAppLink> newLinkConsumer) {
        new CompetitorAppLinkDialog(title, linkToEditOrNull, otherLinks, stringMessages,
                new DialogCallback<CompetitorAppLink>() {
                    @Override
                    public void ok(final CompetitorAppLink newLink) {
                        newLinkConsumer.accept(newLink);
                    }

                    @Override
                    public void cancel() {
                        // nothing has been changed
                    }
                }).show();
    }

    private void remove(final CompetitorAppLink link) {
        if (editable && Window.confirm(stringMessages.doYouReallyWantToRemoveCompetitorApp(link.getName()))) {
            final ArrayList<CompetitorAppLink> links = new ArrayList<>(linksShown.getList());
            links.remove(link);
            save(links);
        }
    }

    private void resetToDefault() {
        if (Window.confirm(stringMessages.doYouReallyWantToResetCompetitorApps())) {
            save(/* linksOrNull */ null);
        }
    }

    /**
     * @param linksOrNull
     *            {@code null} to use the server's default links
     */
    private void save(final ArrayList<CompetitorAppLink> linksOrNull) {
        setEditable(/* editable */ false, /* resettable */ false);
        changeOnItsWay = true;
        numberOfRequests++;
        sailingServiceWrite.setCompetitorAppLinks(linksOrNull, new AsyncCallback<Void>() {
            @Override
            public void onSuccess(final Void result) {
                Notification.notify(stringMessages.successfullyUpdatedCompetitorApps(), NotificationType.SUCCESS);
                changeAnswered();
            }

            @Override
            public void onFailure(final Throwable caught) {
                errorReporter.reportError(caught.getMessage());
                changeAnswered();
            }
        });
    }

    private void changeAnswered() {
        changeOnItsWay = false;
        refresh();
    }
}
