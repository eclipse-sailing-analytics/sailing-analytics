package com.sap.sailing.selenium.pages.adminconsole.advanced;

import java.util.Arrays;
import java.util.List;

import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import com.sap.sailing.selenium.core.BySeleniumId;
import com.sap.sailing.selenium.core.FindBy;
import com.sap.sailing.selenium.pages.adminconsole.common.ErrorDialogPO;
import com.sap.sailing.selenium.pages.common.DataEntryDialogPO;
import com.sap.sailing.selenium.pages.gwt.TextBoxPO;

/**
 * The dialog that adds or edits an entry of the {@link CompetitorAppLinksPanelPO}.
 */
public class CompetitorAppLinkDialogPO extends DataEntryDialogPO {
    @FindBy(how = BySeleniumId.class, using = "NameTextBox")
    private WebElement nameTextBox;

    @FindBy(how = BySeleniumId.class, using = "InvitationUrlTemplateTextBox")
    private WebElement invitationUrlTemplateTextBox;

    @FindBy(how = BySeleniumId.class, using = "OpenRegattaUrlTemplateTextBox")
    private WebElement openRegattaUrlTemplateTextBox;

    CompetitorAppLinkDialogPO(final WebDriver driver, final WebElement element) {
        super(driver, element);
    }

    public void setName(final String name) {
        TextBoxPO.create(driver, nameTextBox).setText(name);
    }

    public void setInvitationUrlTemplate(final String invitationUrlTemplate) {
        TextBoxPO.create(driver, invitationUrlTemplateTextBox).setText(invitationUrlTemplate);
    }

    public void setOpenRegattaUrlTemplate(final String openRegattaUrlTemplate) {
        TextBoxPO.create(driver, openRegattaUrlTemplateTextBox).setText(openRegattaUrlTemplate);
    }

    /**
     * @return what screen readers announce for the name and the two templates
     */
    public List<String> getAccessibleNames() {
        return Arrays.asList(nameTextBox.getAttribute("aria-label"),
                invitationUrlTemplateTextBox.getAttribute("aria-label"),
                openRegattaUrlTemplateTextBox.getAttribute("aria-label"));
    }

    /**
     * Confirms this dialog and expects that the server refuses the change because the user lacks
     * {@code missingPermission}.
     */
    public void clickOkButtonAndExpectPermissionError(final String missingPermission) {
        clickOkButtonOrThrow();
        waitForPO(ErrorDialogPO::new, "ErrorDialog").assertServerResponseContainsTextAndClose(missingPermission);
    }
}
