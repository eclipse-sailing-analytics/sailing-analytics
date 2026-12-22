package com.sap.sailing.selenium.pages.adminconsole.advanced;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import com.sap.sailing.selenium.core.BySeleniumId;
import com.sap.sailing.selenium.core.FindBy;
import com.sap.sailing.selenium.pages.PageArea;
import com.sap.sailing.selenium.pages.adminconsole.ActionsHelper;
import com.sap.sailing.selenium.pages.gwt.CellTablePO;
import com.sap.sailing.selenium.pages.gwt.DataEntryPO;

/**
 * The apps that the server offers to competitors in addition to Sail Insight. The panel uses unmarked callbacks, so
 * {@link #waitForAjaxRequests()} does not wait for its requests. It shows a change only after having received it from
 * the server; therefore, wait for the expected result, for example with {@link #waitForAppNames(String...)}.
 */
public class CompetitorAppLinksPanelPO extends PageArea {
    public static class AppEntryPO extends DataEntryPO {
        private static final String NAME_COLUMN = "Name";
        private static final String INVITATION_URL_TEMPLATE_COLUMN = "Invitation link";
        private static final String OPEN_REGATTA_URL_TEMPLATE_COLUMN = "Open regatta link";

        private AppEntryPO(final AppTablePO table, final WebElement element) {
            super(table, element);
        }

        @Override
        public String getIdentifier() {
            return getName();
        }

        public String getName() {
            return getColumnContent(NAME_COLUMN);
        }

        public String getInvitationUrlTemplate() {
            return getColumnContent(INVITATION_URL_TEMPLATE_COLUMN);
        }

        public String getOpenRegattaUrlTemplate() {
            return getColumnContent(OPEN_REGATTA_URL_TEMPLATE_COLUMN);
        }
    }

    private static class AppTablePO extends CellTablePO<AppEntryPO> {
        private AppTablePO(final WebDriver driver, final WebElement element) {
            super(driver, element);
        }

        /**
         * Leaves out the row in which an empty table shows its message. Its only cell spans all columns.
         */
        @Override
        protected List<WebElement> getRows() {
            return super.getRows().stream()
                    .filter((final WebElement row) -> row.findElements(By.xpath("./td[@colspan]")).isEmpty())
                    .collect(Collectors.toList());
        }

        @Override
        protected AppEntryPO createDataEntry(final WebElement element) {
            return new AppEntryPO(this, element);
        }
    }

    private static final String SUCCESS_MESSAGE = "Successfully updated the apps for competitors";

    @FindBy(how = BySeleniumId.class, using = "StatusLabel")
    private WebElement statusLabel;

    @FindBy(how = BySeleniumId.class, using = "AddButton")
    private WebElement addButton;

    @FindBy(how = BySeleniumId.class, using = "ResetToDefaultButton")
    private WebElement resetToDefaultButton;

    @FindBy(how = BySeleniumId.class, using = "CompetitorAppLinksTable")
    private WebElement appsTable;

    CompetitorAppLinksPanelPO(final WebDriver driver, final WebElement element) {
        super(driver, element);
    }

    /**
     * Adds an app and waits until the table shows it.
     */
    public void addApp(final String name, final String invitationUrlTemplate, final String openRegattaUrlTemplate) {
        final CompetitorAppLinkDialogPO dialog = startAddingApp();
        dialog.setName(name);
        dialog.setInvitationUrlTemplate(invitationUrlTemplate);
        dialog.setOpenRegattaUrlTemplate(openRegattaUrlTemplate);
        dialog.clickOkButtonOrThrow();
        waitForNotificationAndDismiss(SUCCESS_MESSAGE);
        waitUntil(() -> getApp(name) != null);
    }

    public CompetitorAppLinkDialogPO startAddingApp() {
        clickWhenInteractable(() -> addButton);
        return waitForPO(CompetitorAppLinkDialogPO::new, "CompetitorAppLinkDialog");
    }

    /**
     * Gives the app {@code name} another name and waits until the table shows it.
     */
    public void renameApp(final String name, final String newName) {
        getApp(name).clickActionImage(ActionsHelper.UPDATE_ACTION);
        final CompetitorAppLinkDialogPO dialog = waitForPO(CompetitorAppLinkDialogPO::new, "CompetitorAppLinkDialog");
        dialog.setName(newName);
        dialog.clickOkButtonOrThrow();
        waitForNotificationAndDismiss(SUCCESS_MESSAGE);
        waitUntil(() -> getApp(newName) != null);
    }

    /**
     * Removes an app, confirms this and waits until the table does not show the app anymore.
     */
    public void removeApp(final String name) {
        getApp(name).clickActionImage(ActionsHelper.DELETE_ACTION);
        waitForAlertContainingMessageAndAccept("remove the app \"" + name + "\"?");
        waitForNotificationAndDismiss(SUCCESS_MESSAGE);
        waitUntil(() -> getApp(name) == null);
    }

    /**
     * Replaces the server's own list by the default list, confirms this and waits until the panel says so.
     */
    public void resetToDefault() {
        clickWhenInteractable(() -> resetToDefaultButton);
        waitForAlertContainingMessageAndAccept("replace this server's own list of apps with the default list?");
        waitForNotificationAndDismiss(SUCCESS_MESSAGE);
        waitUntil(() -> !isUsingOwnList());
    }

    /**
     * Waits until the panel has received the list.
     * 
     * @return {@code true} if the server has its own list, which may be empty; {@code false} if it uses the default
     *         list
     */
    public boolean isUsingOwnList() {
        waitUntil(() -> addButton.isEnabled());
        return "This server uses its own list.".equals(statusLabel.getText());
    }

    /**
     * @return {@code null} if the table shows no app with this name
     */
    public AppEntryPO getApp(final String name) {
        return getAppsTable().getEntry(name);
    }

    public List<String> getAppNames() {
        return getAppsTable().getEntries().stream().map(AppEntryPO::getName).collect(Collectors.toList());
    }

    /**
     * Waits until the table shows exactly these apps in this order.
     */
    public void waitForAppNames(final String... names) {
        waitUntil(() -> getAppNames().equals(Arrays.asList(names)));
    }

    private AppTablePO getAppsTable() {
        return new AppTablePO(driver, appsTable);
    }
}
