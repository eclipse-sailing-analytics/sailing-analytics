package com.sap.sailing.server.replication.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sap.sailing.domain.common.CompetitorAppLink;
import com.sap.sailing.domain.common.CompetitorAppLinksConfiguration;
import com.sap.sailing.domain.persistence.PersistenceFactory;
import com.sap.sailing.server.impl.RacingEventServiceImpl;
import com.sap.sailing.server.interfaces.RacingEventService;
import com.sap.sailing.server.operationaltransformation.SetCompetitorAppLinks;
import com.sap.sse.common.Duration;
import com.sap.sse.replication.OperationExecutionListener;
import com.sap.sse.replication.OperationWithResult;
import com.sap.sse.shared.util.Wait;

/**
 * Tests that all servers of a replica set offer the same apps to competitors. The links to these apps make up a
 * {@link CompetitorAppLinksConfiguration}. It reaches a replica in two ways: the initial load contains it as a whole,
 * and later changes of the server's own links are replicated as {@link SetCompetitorAppLinks} operations.
 * <p>
 * In these tests, master and replica share one database. Both are created before the first links are stored there, so
 * whatever the replica knows has been replicated. Replication does not start until a test calls
 * {@link #startReplication()}.
 */
public class CompetitorAppLinksReplicationTest extends AbstractServerReplicationTest {
    private static final List<CompetitorAppLink> MASTER_DEFAULT_LINKS = Collections
            .singletonList(createLink("master-default"));

    private static final List<CompetitorAppLink> REPLICA_DEFAULT_LINKS = Collections
            .singletonList(createLink("replica-default"));

    private static final List<CompetitorAppLink> LINKS = Arrays.asList(createLink("two"), createLink("one"));

    private static final List<CompetitorAppLink> OTHER_LINKS = Collections.singletonList(createLink("three"));

    public CompetitorAppLinksReplicationTest() {
        super(new ServerReplicationTestSetUp() {
            /**
             * Creates master and replica but leaves it to the tests to start the replication
             */
            @Override
            public void setUp() throws Exception {
                setUpSecurity();
                setUpWithoutStartingToReplicateYet();
            }
        });
    }

    private static CompetitorAppLink createLink(final String name) {
        return new CompetitorAppLink(name, "https://" + name + ".example.com/join#checkin={checkinUrl}",
                "https://" + name + ".example.com/join#server={server}&regatta_name={regatta_name}&secret={secret}");
    }

    @BeforeEach
    public void setUpDefaultLinks() throws Exception {
        setDefaultLinks(master, MASTER_DEFAULT_LINKS);
        setDefaultLinks(replica, REPLICA_DEFAULT_LINKS);
    }

    /**
     * Not every test drops the database before it uses it, so don't leave any links behind there
     */
    @AfterEach
    @Override
    public void tearDown() throws Exception {
        try {
            super.tearDown();
        } finally {
            PersistenceFactory.INSTANCE.getDefaultMongoObjectFactory()
                    .storeCompetitorAppLinks(/* competitorAppLinksOrNull */ null);
        }
    }

    /**
     * Does what the server's bundle activator does with the links it finds in the server's environment. The method is
     * visible only to the activator's package, which a test of another bundle can't join.
     */
    private void setDefaultLinks(final RacingEventServiceImpl service, final List<CompetitorAppLink> defaultLinks)
            throws Exception {
        final Method setter = RacingEventServiceImpl.class.getDeclaredMethod("setDefaultCompetitorAppLinks",
                Iterable.class);
        setter.setAccessible(true);
        setter.invoke(service, defaultLinks);
    }

    /**
     * When this method returns, the replica has received the initial load
     */
    private void startReplication() throws Exception {
        replicaReplicator.startToReplicateFrom(masterDescriptor);
    }

    private void assertLinks(final List<CompetitorAppLink> expectedOwnLinksOrNull,
            final List<CompetitorAppLink> expectedDefaultLinks, final List<CompetitorAppLink> expectedEffectiveLinks,
            final RacingEventService service) {
        final CompetitorAppLinksConfiguration configuration = service.getCompetitorAppLinksConfiguration();
        assertEquals(expectedOwnLinksOrNull, configuration.getOwnLinksOrNull(), "own links");
        assertEquals(expectedDefaultLinks, configuration.getDefaultLinks(), "default links");
        assertEquals(expectedEffectiveLinks, configuration.getEffectiveLinks(), "effective links");
    }

    /**
     * Operations reach the other server after a short while. This method waits until {@code actual} provides the
     * {@code expected} object and fails, telling what it provides instead, if this takes too long.
     */
    private <T> void awaitEquals(final T expected, final Callable<T> actual) throws Exception {
        try {
            Wait.wait(() -> Objects.equals(expected, actual.call()),
                    /* timeout */ Optional.of(Duration.ONE_SECOND.times(10)),
                    /* sleepBetweenAttempts */ Duration.ONE_MILLISECOND.times(50));
        } catch (final TimeoutException e) {
            assertEquals(expected, actual.call());
        }
    }

    private void awaitOwnLinks(final List<CompetitorAppLink> expectedOwnLinksOrNull, final RacingEventService service)
            throws Exception {
        awaitEquals(expectedOwnLinksOrNull, () -> service.getCompetitorAppLinksConfiguration().getOwnLinksOrNull());
    }

    @Test
    public void testInitialLoadReplacesOwnAndDefaultLinks() throws Exception {
        master.setCompetitorAppLinks(LINKS);
        assertLinks(/* expectedOwnLinksOrNull */ null, REPLICA_DEFAULT_LINKS,
                /* expectedEffectiveLinks */ REPLICA_DEFAULT_LINKS, replica);
        startReplication();
        assertLinks(LINKS, MASTER_DEFAULT_LINKS, /* expectedEffectiveLinks */ LINKS, replica);
    }

    @Test
    public void testInitialLoadOfMasterWithoutOwnLinks() throws Exception {
        startReplication();
        assertLinks(/* expectedOwnLinksOrNull */ null, MASTER_DEFAULT_LINKS,
                /* expectedEffectiveLinks */ MASTER_DEFAULT_LINKS, replica);
    }

    @Test
    public void testInitialLoadOfMasterOfferingNoOtherApp() throws Exception {
        master.setCompetitorAppLinks(Collections.emptyList());
        startReplication();
        assertLinks(/* expectedOwnLinksOrNull */ Collections.emptyList(), MASTER_DEFAULT_LINKS,
                /* expectedEffectiveLinks */ Collections.emptyList(), replica);
    }

    @Test
    public void testChangesOnMasterReachReplica() throws Exception {
        startReplication();
        master.apply(new SetCompetitorAppLinks(LINKS));
        awaitOwnLinks(LINKS, replica);
        master.apply(new SetCompetitorAppLinks(OTHER_LINKS));
        awaitOwnLinks(OTHER_LINKS, replica);
        master.apply(new SetCompetitorAppLinks(Collections.emptyList()));
        awaitOwnLinks(Collections.emptyList(), replica);
        master.apply(new SetCompetitorAppLinks(/* competitorAppLinksOrNull */ null));
        awaitOwnLinks(/* expectedOwnLinksOrNull */ null, replica);
        // without own links, the replica offers what the master offers, not what its own environment says
        assertLinks(/* expectedOwnLinksOrNull */ null, MASTER_DEFAULT_LINKS,
                /* expectedEffectiveLinks */ MASTER_DEFAULT_LINKS, replica);
    }

    /**
     * Records the own links of {@code service} after each change, no matter where the change was made
     */
    private List<List<CompetitorAppLink>> recordChanges(final RacingEventService service) {
        final List<List<CompetitorAppLink>> changes = new CopyOnWriteArrayList<>();
        service.addOperationExecutionListener(new OperationExecutionListener<RacingEventService>() {
            @Override
            public <T> void executed(final OperationWithResult<RacingEventService, T> operation) {
                changes.add(service.getCompetitorAppLinksConfiguration().getOwnLinksOrNull());
            }
        });
        return changes;
    }

    /**
     * Administrators may be connected to a replica. Their change takes effect there at once and is sent to the master.
     * The master must execute it only once, and the replica must not execute it again when the master replicates it.
     */
    @Test
    public void testChangesOnReplicaReachMaster() throws Exception {
        startReplication();
        final List<List<CompetitorAppLink>> changesOnMaster = recordChanges(master);
        final List<List<CompetitorAppLink>> changesOnReplica = recordChanges(replica);
        replica.apply(new SetCompetitorAppLinks(LINKS));
        assertEquals(LINKS, replica.getCompetitorAppLinksConfiguration().getOwnLinksOrNull());
        awaitOwnLinks(LINKS, master);
        replica.setCompetitorAppLinks(OTHER_LINKS);
        assertEquals(OTHER_LINKS, replica.getCompetitorAppLinksConfiguration().getOwnLinksOrNull());
        awaitOwnLinks(OTHER_LINKS, master);
        // this change reaches the replica after everything that the master has replicated before
        master.apply(new SetCompetitorAppLinks(Collections.emptyList()));
        final List<List<CompetitorAppLink>> expectedChanges = Arrays.asList(LINKS, OTHER_LINKS,
                Collections.emptyList());
        awaitEquals(expectedChanges, () -> changesOnReplica);
        assertEquals(expectedChanges, changesOnMaster);
    }

    /**
     * Clearing a server's state, as tests with a running server do, also clears the links on its replicas
     */
    @Test
    public void testClearStateRemovesOwnLinks() throws Exception {
        startReplication();
        master.setCompetitorAppLinks(LINKS);
        awaitOwnLinks(LINKS, replica);
        master.clearState();
        assertLinks(/* expectedOwnLinksOrNull */ null, MASTER_DEFAULT_LINKS,
                /* expectedEffectiveLinks */ MASTER_DEFAULT_LINKS, master);
        awaitOwnLinks(/* expectedOwnLinksOrNull */ null, replica);
        assertNull(PersistenceFactory.INSTANCE.getDefaultDomainObjectFactory().loadCompetitorAppLinks());
    }
}
