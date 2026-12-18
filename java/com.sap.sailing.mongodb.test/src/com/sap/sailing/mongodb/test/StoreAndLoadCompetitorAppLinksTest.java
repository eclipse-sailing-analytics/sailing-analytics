package com.sap.sailing.mongodb.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mongodb.MongoException;
import com.mongodb.client.MongoCollection;
import com.sap.sailing.domain.base.DomainFactory;
import com.sap.sailing.domain.common.CompetitorAppLink;
import com.sap.sailing.domain.common.CompetitorAppLinksConfiguration;
import com.sap.sailing.domain.persistence.DomainObjectFactory;
import com.sap.sailing.domain.persistence.FieldNames;
import com.sap.sailing.domain.persistence.MongoObjectFactory;
import com.sap.sailing.domain.persistence.PersistenceFactory;
import com.sap.sailing.domain.persistence.impl.CollectionNames;

/**
 * Tests storing and loading a server's {@link CompetitorAppLinksConfiguration#getOwnLinksOrNull() own links} to apps
 * that are offered to competitors in addition to Sail Insight. Having no own links is different from having an empty
 * list of them, and the database must preserve this difference.
 */
public class StoreAndLoadCompetitorAppLinksTest extends AbstractMongoDBTest {
    private static final CompetitorAppLink LINK_WITH_OPEN_REGATTAS = new CompetitorAppLink("Other App",
            "https://other.example.com/join?lang=en#checkin={checkinUrl}",
            "https://other.example.com/join#server={server}&event_id={event_id}&regatta_name={regatta_name}&secret={secret}");
    private static final CompetitorAppLink LINK_WITHOUT_OPEN_REGATTAS = new CompetitorAppLink("My App",
            "https://app.example.com/join#checkin={checkinUrl}", /* openRegattaUrlTemplateOrNull */ null);

    private MongoObjectFactory mongoObjectFactory;
    private DomainObjectFactory domainObjectFactory;

    public StoreAndLoadCompetitorAppLinksTest() throws UnknownHostException, MongoException {
        super();
    }

    @BeforeEach
    public void setUp() {
        mongoObjectFactory = PersistenceFactory.INSTANCE.getMongoObjectFactory(getMongoService());
        domainObjectFactory = PersistenceFactory.INSTANCE.getDomainObjectFactory(getMongoService(),
                DomainFactory.INSTANCE);
    }

    private MongoCollection<Document> getCollection() {
        return getMongoService().getDB().getCollection(CollectionNames.COMPETITOR_APP_LINKS.name());
    }

    @Test
    public void testNothingStored() {
        assertNull(domainObjectFactory.loadCompetitorAppLinks());
    }

    @Test
    public void testLinksAreLoadedInTheOrderInWhichTheyWereStored() {
        for (final List<CompetitorAppLink> links : Arrays.asList(
                Arrays.asList(LINK_WITH_OPEN_REGATTAS, LINK_WITHOUT_OPEN_REGATTAS),
                Arrays.asList(LINK_WITHOUT_OPEN_REGATTAS, LINK_WITH_OPEN_REGATTAS))) {
            mongoObjectFactory.storeCompetitorAppLinks(links);
            assertEquals(links, domainObjectFactory.loadCompetitorAppLinks());
        }
    }

    @Test
    public void testEmptyListIsDifferentFromNothingStored() {
        mongoObjectFactory.storeCompetitorAppLinks(Collections.emptyList());
        assertEquals(Collections.emptyList(), domainObjectFactory.loadCompetitorAppLinks());
        // also when it replaces a list that is not empty
        mongoObjectFactory.storeCompetitorAppLinks(Arrays.asList(LINK_WITHOUT_OPEN_REGATTAS));
        mongoObjectFactory.storeCompetitorAppLinks(Collections.emptyList());
        assertEquals(Collections.emptyList(), domainObjectFactory.loadCompetitorAppLinks());
    }

    @Test
    public void testResetToNothingStored() {
        // nothing to remove
        mongoObjectFactory.storeCompetitorAppLinks(/* competitorAppLinksOrNull */ null);
        assertNull(domainObjectFactory.loadCompetitorAppLinks());
        for (final List<CompetitorAppLink> links : Arrays.asList(Arrays.asList(LINK_WITHOUT_OPEN_REGATTAS),
                Collections.<CompetitorAppLink> emptyList())) {
            mongoObjectFactory.storeCompetitorAppLinks(links);
            mongoObjectFactory.storeCompetitorAppLinks(/* competitorAppLinksOrNull */ null);
            assertNull(domainObjectFactory.loadCompetitorAppLinks());
            assertEquals(/* expected */ 0, getCollection().countDocuments());
        }
        // a server can be configured again after a reset
        mongoObjectFactory.storeCompetitorAppLinks(Arrays.asList(LINK_WITH_OPEN_REGATTAS));
        assertEquals(Arrays.asList(LINK_WITH_OPEN_REGATTAS), domainObjectFactory.loadCompetitorAppLinks());
    }

    @Test
    public void testStoringAgainReplacesTheDocument() {
        mongoObjectFactory.storeCompetitorAppLinks(Arrays.asList(LINK_WITH_OPEN_REGATTAS, LINK_WITHOUT_OPEN_REGATTAS));
        assertEquals(/* expected */ 1, getCollection().countDocuments());
        mongoObjectFactory.storeCompetitorAppLinks(Arrays.asList(LINK_WITHOUT_OPEN_REGATTAS));
        assertEquals(/* expected */ 1, getCollection().countDocuments());
        assertEquals(Arrays.asList(LINK_WITHOUT_OPEN_REGATTAS), domainObjectFactory.loadCompetitorAppLinks());
    }

    /**
     * Databases keep the names of these fields, so that they can't be changed without migrating existing documents.
     */
    @Test
    public void testFieldsOfTheDocument() {
        mongoObjectFactory.storeCompetitorAppLinks(Arrays.asList(LINK_WITH_OPEN_REGATTAS, LINK_WITHOUT_OPEN_REGATTAS));
        final Document document = getCollection().find().first();
        assertEquals("COMPETITOR_APP_LINKS", document.get("_id"));
        final List<Document> linkDocuments = document.getList("COMPETITOR_APP_LINKS", Document.class);
        assertEquals(/* expected */ 2, linkDocuments.size());
        final Document withOpenRegattas = linkDocuments.get(/* index */ 0);
        assertEquals(new HashSet<>(Arrays.asList("COMPETITOR_APP_LINK_NAME",
                "COMPETITOR_APP_LINK_INVITATION_URL_TEMPLATE", "COMPETITOR_APP_LINK_OPEN_REGATTA_URL_TEMPLATE")),
                withOpenRegattas.keySet());
        assertEquals(LINK_WITH_OPEN_REGATTAS.getName(), withOpenRegattas.get("COMPETITOR_APP_LINK_NAME"));
        assertEquals(LINK_WITH_OPEN_REGATTAS.getInvitationUrlTemplate(),
                withOpenRegattas.get("COMPETITOR_APP_LINK_INVITATION_URL_TEMPLATE"));
        assertEquals(LINK_WITH_OPEN_REGATTAS.getOpenRegattaUrlTemplate(),
                withOpenRegattas.get("COMPETITOR_APP_LINK_OPEN_REGATTA_URL_TEMPLATE"));
        // a missing template is stored as a missing field, not as a field with the value null
        assertFalse(linkDocuments.get(/* index */ 1).containsKey("COMPETITOR_APP_LINK_OPEN_REGATTA_URL_TEMPLATE"));
    }

    @Test
    public void testNonAsciiNames() {
        final List<CompetitorAppLink> links = Arrays.asList(
                new CompetitorAppLink("P\u00fchap\u00e4eva purjetaja \u0141\u00f3d\u017a",
                        LINK_WITHOUT_OPEN_REGATTAS.getInvitationUrlTemplate(), /* openRegattaUrlTemplateOrNull */ null),
                new CompetitorAppLink("\u5e06\u8239 \ud83d\ude00",
                        LINK_WITHOUT_OPEN_REGATTAS.getInvitationUrlTemplate(), /* openRegattaUrlTemplateOrNull */ null),
                new CompetitorAppLink("$set.\"a\" <b> & 'c'", LINK_WITHOUT_OPEN_REGATTAS.getInvitationUrlTemplate(),
                        /* openRegattaUrlTemplateOrNull */ null));
        mongoObjectFactory.storeCompetitorAppLinks(links);
        assertEquals(links, domainObjectFactory.loadCompetitorAppLinks());
    }

    /**
     * If loading returned {@code null} for a document that can't be read, the server would use its default links and
     * offer apps which an administrator may have switched off.
     */
    @Test
    public void testDocumentThatCannotBeReadIsNotTakenForNothingStored() {
        getCollection().insertOne(new Document("_id", CollectionNames.COMPETITOR_APP_LINKS.name())
                .append(FieldNames.COMPETITOR_APP_LINKS.name(), Arrays.asList("not a document")));
        assertThrows(RuntimeException.class, () -> domainObjectFactory.loadCompetitorAppLinks());
    }
}
