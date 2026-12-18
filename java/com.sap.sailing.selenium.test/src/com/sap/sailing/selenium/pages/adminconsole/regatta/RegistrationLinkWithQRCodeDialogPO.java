package com.sap.sailing.selenium.pages.adminconsole.regatta;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import com.sap.sailing.selenium.core.BySeleniumId;
import com.sap.sailing.selenium.core.FindBy;
import com.sap.sailing.selenium.pages.common.DataEntryDialogPO;
import com.sap.sailing.selenium.pages.gwt.ListBoxPO;
import com.sap.sailing.selenium.pages.gwt.TextBoxPO;

public class RegistrationLinkWithQRCodeDialogPO extends DataEntryDialogPO {

    @FindBy(how = BySeleniumId.class, using = "SecretTextBox")
    private WebElement secretTextBox;

    @FindBy(how = BySeleniumId.class, using = "GenerateSecretButton")
    private WebElement generateSecretButton;

    @FindBy(how = BySeleniumId.class, using = "RegistrationLinkUrl")
    private WebElement registrationLinkUrl;

    @FindBy(how = BySeleniumId.class, using = "OpenRegattaRegistrationLinkQrCode")
    private WebElement qrCodeImage;

    @FindBy(how = BySeleniumId.class, using = "CompetitorAppListBox")
    private WebElement competitorAppListBox;
    
    protected RegistrationLinkWithQRCodeDialogPO(WebDriver driver, WebElement element) {
        super(driver, element);
    }
    
    public String getRegistrationLinkUrl() {
        return TextBoxPO.create(driver, registrationLinkUrl).getValue();
    }

    /**
     * Waits until the dialog shows a link matching the regular expression {@code pattern} and returns this link.
     */
    public String getRegistrationLinkUrl(final String pattern) {
        waitUntil(() -> getRegistrationLinkUrl().matches(pattern));
        return getRegistrationLinkUrl();
    }

    /**
     * Waits for the QR code, which is hidden while the one for the link shown is being requested.
     * 
     * @return the image as a data URL
     */
    public String getQrCodeImageUrl() {
        waitUntil(() -> qrCodeImage.isDisplayed());
        return qrCodeImage.getAttribute("src");
    }

    /**
     * @return what screen readers announce for the selection of the app
     */
    public String getAppSelectionAccessibleName() {
        return competitorAppListBox.getAttribute("aria-label");
    }

    /**
     * Selects the app for which the link is shown, after waiting until the dialog has received the app.
     */
    public void selectApp(final String name) {
        waitUntil(() -> competitorAppListBox.findElements(By.tagName("option")).stream()
                .anyMatch((final WebElement option) -> name.equals(option.getText())));
        ListBoxPO.create(driver, competitorAppListBox).selectOptionByLabel(name);
    }

}
