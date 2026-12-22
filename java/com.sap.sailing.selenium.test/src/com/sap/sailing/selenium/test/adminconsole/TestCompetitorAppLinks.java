package com.sap.sailing.selenium.test.adminconsole;

import static com.sap.sailing.domain.common.CompetitorRegistrationType.OPEN_UNMODERATED;
import static com.sap.sailing.selenium.api.core.ApiContext.SERVER_CONTEXT;
import static com.sap.sailing.selenium.api.core.ApiContext.createAdminApiContext;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.BeforeEach;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.WebDriverWait;

import com.sap.sailing.selenium.api.core.ApiContext;
import com.sap.sailing.selenium.api.event.EventApi;
import com.sap.sailing.selenium.api.event.EventApi.Event;
import com.sap.sailing.selenium.api.regatta.RegattaApi;
import com.sap.sailing.selenium.core.SeleniumTestCase;
import com.sap.sailing.selenium.pages.PageObject;
import com.sap.sailing.selenium.pages.adminconsole.AdminConsolePage;
import com.sap.sailing.selenium.pages.adminconsole.advanced.CompetitorAppLinkDialogPO;
import com.sap.sailing.selenium.pages.adminconsole.advanced.CompetitorAppLinksPanelPO;
import com.sap.sailing.selenium.pages.adminconsole.connectors.SmartphoneTrackingEventManagementPanelPO;
import com.sap.sailing.selenium.pages.adminconsole.regatta.RegattaListCompositePO.RegattaDescriptor;
import com.sap.sailing.selenium.pages.adminconsole.regatta.RegistrationLinkWithQRCodeDialogPO;
import com.sap.sailing.selenium.pages.adminconsole.tracking.TrackedRacesCompetitorTablePO;
import com.sap.sailing.selenium.test.AbstractSeleniumTest;
import com.sap.sailing.selenium.test.adminconsole.smartphonetracking.AddDeviceMappingsDialogPO;

/**
 * Tests how an administrator configures the apps offered to competitors in addition to Sail Insight, and the links
 * created for such an app. No link is opened, so this test does not need a connection to the Internet.
 */
public class TestCompetitorAppLinks extends AbstractSeleniumTest {
    private static final String INVITATION_URL_TEMPLATE = "https://app.example.com/join#checkin={checkinUrl}";
    private static final String OPEN_REGATTA_URL_TEMPLATE = "https://app.example.com/open?server={server}"
            + "&event_id={event_id}&regatta_name={regatta_name}&secret={secret}";

    @Override
    @BeforeEach
    public void setUp() {
        clearState(getContextRoot());
        super.setUp();
    }

    /**
     * The event's name, which is also the name of its regatta and leaderboard, contains characters with a special
     * meaning in URLs. They are encoded once in the link for the open regatta. The invitation contains a check-in URL
     * as a parameter, so they are encoded twice there.
     */
    @SeleniumTestCase
    public void testLinksOfConfiguredApp() {
        final String eventName = "Friends & Family Cup (49er)";
        final ApiContext apiContext = createAdminApiContext(getContextRoot(), SERVER_CONTEXT);
        final Event event = new EventApi().createEvent(apiContext, eventName, /* boatclassname */ "49er",
                OPEN_UNMODERATED, /* venuename */ "Duckburg Harbor");
        final String competitorId = new RegattaApi().createAndAddCompetitor(apiContext, eventName,
                /* boatclass */ "49er", /* competitorEmail */ null, "Donald Duck", /* nationalityIOC */ "USA").getId()
                .toString();
        final String encodedServerUrl = getContextRoot().replaceFirst("/$", "").replace(":", "%3A").replace("/", "%2F");
        final AdminConsolePage adminConsole = AdminConsolePage.goToPage(getWebDriver(), getContextRoot());
        adminConsole.goToLocalServerPanel().getCompetitorAppLinksPanel().addApp("Example App", INVITATION_URL_TEMPLATE,
                OPEN_REGATTA_URL_TEMPLATE);
        // link for the open regatta
        final RegistrationLinkWithQRCodeDialogPO registrationLinkDialog = adminConsole.goToRegattaStructure()
                .getRegattaDetails(new RegattaDescriptor("Friends & Family Cup", "49er")).configureRegistrationURL();
        final String sailInsightPattern = "https://sailinsight30-app\\.sapsailing\\.com/publicInvite\\?.*";
        final String sailInsightUrl = registrationLinkDialog.getRegistrationLinkUrl(sailInsightPattern);
        final String sailInsightQrCode = registrationLinkDialog.getQrCodeImageUrl();
        assertEquals("App", registrationLinkDialog.getAppSelectionAccessibleName());
        registrationLinkDialog.selectApp("Example App");
        assertEquals(
                "https://app.example.com/open?server=" + encodedServerUrl + "&event_id=" + event.getId()
                        + "&regatta_name=Friends%20%26%20Family%20Cup%20(49er)&secret=" + event.getSecret(),
                registrationLinkDialog.getRegistrationLinkUrl("https://app\\.example\\.com/.*"));
        assertNotEquals(sailInsightQrCode, registrationLinkDialog.getQrCodeImageUrl());
        registrationLinkDialog.selectApp("Sail Insight");
        assertEquals(sailInsightUrl, registrationLinkDialog.getRegistrationLinkUrl(sailInsightPattern));
        assertEquals(sailInsightQrCode, registrationLinkDialog.getQrCodeImageUrl());
        registrationLinkDialog.pressCancel();
        // invitation of a single competitor
        final SmartphoneTrackingEventManagementPanelPO smartphoneTrackingPanel = adminConsole
                .goToSmartphoneTrackingPanel();
        final AddDeviceMappingsDialogPO deviceMappingDialog = smartphoneTrackingPanel
                .pushMapDevicesActionButton(smartphoneTrackingPanel.waitForLeaderboardEntry(eventName)).addMapping();
        final TrackedRacesCompetitorTablePO competitors = deviceMappingDialog.getCompetitorTable();
        new WebDriverWait(getWebDriver(), Duration.ofSeconds(PageObject.DEFAULT_WAIT_TIMEOUT_SECONDS))
                .until((final WebDriver driver) -> competitors.getEntry(competitorId)).select();
        final String encodedCheckinUrl = encodedServerUrl + "%2Ftracking%2Fcheckin%3Fevent_id%3D" + event.getId()
                + "%26leaderboard_name%3DFriends%2B%2526%2BFamily%2BCup%2B(49er)%26competitor_id%3D" + competitorId
                + "%26secret%3D" + event.getSecret();
        assertEquals("App", deviceMappingDialog.getAppSelectionAccessibleName());
        deviceMappingDialog.selectApp("Example App");
        assertEquals("https://app.example.com/join#checkin=" + encodedCheckinUrl,
                deviceMappingDialog.getQrCodeUrl("https://app\\.example\\.com/.*"));
        deviceMappingDialog.selectApp("Sail Insight");
        assertEquals("https://sailinsight30-app.sapsailing.com/invite?checkinUrl=" + encodedCheckinUrl,
                deviceMappingDialog.getQrCodeUrl("https://sailinsight30-app\\.sapsailing\\.com/.*"));
    }

    /**
     * The buttons are shown because the user had the permission when the page was loaded. The server must check it
     * again for each change.
     */
    @SeleniumTestCase
    public void testChangeWithoutPermissionIsRefused() {
        final CompetitorAppLinksPanelPO panel = goToCompetitorAppLinksPanel();
        panel.addApp("First", INVITATION_URL_TEMPLATE, OPEN_REGATTA_URL_TEMPLATE);
        clearSession(getWebDriver());
        final CompetitorAppLinkDialogPO dialog = panel.startAddingApp();
        dialog.setName("Second");
        dialog.setInvitationUrlTemplate(INVITATION_URL_TEMPLATE);
        dialog.clickOkButtonAndExpectPermissionError("SERVER:CONFIGURE_COMPETITOR_APP_LINKS");
        // look at what the server has
        setUpAuthenticatedSession(getWebDriver());
        goToCompetitorAppLinksPanel().waitForAppNames("First");
    }

    /**
     * The dialog refuses what the server would refuse and tells why, so nothing is sent to the server.
     */
    @SeleniumTestCase
    public void testDialogRefusesInvalidApp() {
        final CompetitorAppLinksPanelPO panel = goToCompetitorAppLinksPanel();
        final CompetitorAppLinkDialogPO dialog = panel.startAddingApp();
        assertEquals(Arrays.asList("Name", "Invitation link", "Open regatta link"), dialog.getAccessibleNames());
        dialog.setName("sail insight");
        dialog.setInvitationUrlTemplate(INVITATION_URL_TEMPLATE);
        assertEquals("An app with this name already exists.", dialog.getStatusMessage());
        assertFalse(dialog.isOkButtonEnabled());
        dialog.setName("Example App");
        dialog.setInvitationUrlTemplate("https://app..example.com/join#checkin={checkinUrl}");
        final String statusMessage = dialog.getStatusMessage();
        assertTrue(statusMessage != null && statusMessage.startsWith("The invitation link must be a valid link"),
                statusMessage);
        assertFalse(dialog.isOkButtonEnabled());
        dialog.setInvitationUrlTemplate(INVITATION_URL_TEMPLATE);
        assertTrue(dialog.isOkButtonEnabled());
        dialog.pressCancel();
        assertFalse(goToCompetitorAppLinksPanel().isUsingOwnList());
    }

    @SeleniumTestCase
    public void testEditRemoveAndReset() {
        final CompetitorAppLinksPanelPO panel = goToCompetitorAppLinksPanel();
        assertFalse(panel.isUsingOwnList());
        panel.addApp("First", INVITATION_URL_TEMPLATE, OPEN_REGATTA_URL_TEMPLATE);
        panel.addApp("Second", INVITATION_URL_TEMPLATE, /* openRegattaUrlTemplate */ "");
        // edit
        panel.renameApp("First", /* newName */ "Renamed");
        assertEquals(Arrays.asList("Renamed", "Second"), panel.getAppNames());
        assertEquals(INVITATION_URL_TEMPLATE, panel.getApp("Renamed").getInvitationUrlTemplate());
        assertEquals(OPEN_REGATTA_URL_TEMPLATE, panel.getApp("Renamed").getOpenRegattaUrlTemplate());
        // remove; the server must distinguish its own empty list from having no list
        panel.removeApp("Renamed");
        panel.removeApp("Second");
        final CompetitorAppLinksPanelPO panelWithEmptyList = goToCompetitorAppLinksPanel();
        assertTrue(panelWithEmptyList.isUsingOwnList());
        assertEquals(Collections.emptyList(), panelWithEmptyList.getAppNames());
        // reset
        panelWithEmptyList.resetToDefault();
        assertFalse(goToCompetitorAppLinksPanel().isUsingOwnList());
    }

    private CompetitorAppLinksPanelPO goToCompetitorAppLinksPanel() {
        return AdminConsolePage.goToPage(getWebDriver(), getContextRoot()).goToLocalServerPanel()
                .getCompetitorAppLinksPanel();
    }
}
