package com.sap.sailing.server.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_MOCKS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.invocation.InvocationOnMock;

import com.mongodb.MongoException;
import com.sap.sailing.domain.common.CompetitorAppLink;
import com.sap.sailing.domain.common.CompetitorAppLinksConfiguration;
import com.sap.sailing.domain.persistence.DomainObjectFactory;
import com.sap.sailing.domain.persistence.MongoObjectFactory;
import com.sap.sailing.domain.persistence.PersistenceFactory;
import com.sap.sailing.domain.persistence.media.MediaDB;
import com.sap.sailing.domain.racelog.tracking.EmptySensorFixStore;
import com.sap.sailing.domain.tracking.impl.EmptyWindStore;
import com.sap.sailing.server.interfaces.RacingEventService;
import com.sap.sailing.server.operationaltransformation.SetCompetitorAppLinks;
import com.sap.sse.common.Duration;
import com.sap.sse.replication.OperationExecutionListener;
import com.sap.sse.replication.OperationWithResult;
import com.sap.sse.replication.ReplicationMasterDescriptor;
import com.sap.sse.shared.util.Wait;

/**
 * Tests how a {@link RacingEventServiceImpl} manages its {@link CompetitorAppLinksConfiguration}, which tells the apps
 * that the server offers to competitors in addition to Sail Insight.
 * <p>
 * One group of tests is about the two sources of the links. A server's own links are stored in the database and must
 * survive a restart, in particular if their list is empty because an administrator has decided to offer no other app.
 * The default links come from the server's environment and must never find their way into the database. A restart is
 * emulated by creating another service that uses the same database.
 * <p>
 * The other group is about changes made at the same time. Each change is stored, becomes visible to readers and is
 * handed to the replication. If a later change could overtake an earlier one on this way, the server's memory, its
 * database and its replicas would end up with different links, and nothing would correct this until the next change.
 * These tests halt the earlier change at a critical point, let the later one go as far as it can, and only then let the
 * earlier one continue. A mock of {@link RacingEventService} to which all operations are applied takes the role of a
 * replica.
 */
public class CompetitorAppLinksConfigurationTest {
    /**
     * Limits each wait, so that a problem makes a test fail instead of making it hang
     */
    private static final Duration TIMEOUT = Duration.ONE_SECOND.times(10);

    private static final List<CompetitorAppLink> DEFAULT_LINKS = Collections.singletonList(createLink("default"));

    private static final List<CompetitorAppLink> EARLIER_LINKS = Arrays.asList(createLink("one"), createLink("two"));

    private static final List<CompetitorAppLink> LATER_LINKS = Collections.singletonList(createLink("three"));

    private static CompetitorAppLink createLink(final String name) {
        return new CompetitorAppLink(name, "https://" + name + ".example.com/join#checkin={checkinUrl}",
                /* openRegattaUrlTemplateOrNull */ null);
    }

    /**
     * The database is shared with other tests. They may have left links behind, and they don't expect any from this
     * class.
     */
    @BeforeEach
    @AfterEach
    public void removeLinksFromDatabase() {
        PersistenceFactory.INSTANCE.getDefaultMongoObjectFactory()
                .storeCompetitorAppLinks(/* competitorAppLinksOrNull */ null);
    }

    private List<CompetitorAppLink> loadLinksFromDatabase() {
        return PersistenceFactory.INSTANCE.getDefaultDomainObjectFactory().loadCompetitorAppLinks();
    }

    private RacingEventServiceImpl createServiceUsingDatabase() {
        return new RacingEventServiceImpl(/* clearPersistentCompetitorAndBoatStore */ false, /* sensorFixStore */ null,
                /* serviceFinderFactory */ null, /* restoreTrackedRaces */ false);
    }

    /**
     * @param storedLinksOrNull
     *            what the service finds in its otherwise empty database when it starts
     * @param mongoObjectFactory
     *            receives everything the service wants to store
     */
    private RacingEventServiceImpl createServiceUsingMocks(final List<CompetitorAppLink> storedLinksOrNull,
            final MongoObjectFactory mongoObjectFactory) {
        final DomainObjectFactory domainObjectFactory = mock(DomainObjectFactory.class, RETURNS_MOCKS);
        when(domainObjectFactory.loadCompetitorAppLinks()).thenReturn(storedLinksOrNull);
        return new RacingEventServiceImpl(domainObjectFactory, mongoObjectFactory, mock(MediaDB.class),
                EmptyWindStore.INSTANCE, EmptySensorFixStore.INSTANCE, /* restoreTrackedRaces */ false);
    }

    private void assertLinks(final List<CompetitorAppLink> expectedOwnLinksOrNull,
            final List<CompetitorAppLink> expectedDefaultLinks, final List<CompetitorAppLink> expectedEffectiveLinks,
            final RacingEventService service) {
        final CompetitorAppLinksConfiguration configuration = service.getCompetitorAppLinksConfiguration();
        assertEquals(expectedOwnLinksOrNull, configuration.getOwnLinksOrNull(), "own links");
        assertEquals(expectedDefaultLinks, configuration.getDefaultLinks(), "default links");
        assertEquals(expectedEffectiveLinks, configuration.getEffectiveLinks(), "effective links");
    }

    @Test
    public void testServerWithoutAnyConfigurationOffersNoOtherApp() {
        assertLinks(/* expectedOwnLinksOrNull */ null, /* expectedDefaultLinks */ Collections.emptyList(),
                /* expectedEffectiveLinks */ Collections.emptyList(), createServiceUsingDatabase());
    }

    /**
     * An administrator who removes the last app doesn't want the default apps to show up instead, neither now nor after
     * the next restart
     */
    @Test
    public void testEmptyOwnLinksSurviveRestartAndBeatDefault() {
        final RacingEventServiceImpl service = createServiceUsingDatabase();
        service.setDefaultCompetitorAppLinks(DEFAULT_LINKS);
        service.setCompetitorAppLinks(Collections.emptyList());
        assertLinks(/* expectedOwnLinksOrNull */ Collections.emptyList(), DEFAULT_LINKS,
                /* expectedEffectiveLinks */ Collections.emptyList(), service);
        final RacingEventServiceImpl restartedService = createServiceUsingDatabase();
        restartedService.setDefaultCompetitorAppLinks(DEFAULT_LINKS);
        assertLinks(/* expectedOwnLinksOrNull */ Collections.emptyList(), DEFAULT_LINKS,
                /* expectedEffectiveLinks */ Collections.emptyList(), restartedService);
    }

    @Test
    public void testResettingOwnLinksBringsDefaultBack() {
        final RacingEventServiceImpl service = createServiceUsingDatabase();
        service.setDefaultCompetitorAppLinks(DEFAULT_LINKS);
        service.setCompetitorAppLinks(EARLIER_LINKS);
        assertLinks(EARLIER_LINKS, DEFAULT_LINKS, /* expectedEffectiveLinks */ EARLIER_LINKS, service);
        service.setCompetitorAppLinks(/* competitorAppLinksOrNull */ null);
        assertLinks(/* expectedOwnLinksOrNull */ null, DEFAULT_LINKS, /* expectedEffectiveLinks */ DEFAULT_LINKS,
                service);
        assertNull(loadLinksFromDatabase());
    }

    /**
     * If the default links were stored or replicated as if they were own links, changing them in the server's
     * environment would have no effect anymore
     */
    @Test
    public void testDefaultIsNeitherStoredNorReplicatedNorLostByLaterChanges() {
        final RacingEventServiceImpl service = createServiceUsingDatabase();
        final RacingEventService replica = mock(RacingEventService.class);
        replicate(service, replica);
        service.setDefaultCompetitorAppLinks(DEFAULT_LINKS);
        assertNull(loadLinksFromDatabase());
        verifyNoInteractions(replica);
        service.setCompetitorAppLinks(EARLIER_LINKS);
        service.setCompetitorAppLinks(LATER_LINKS);
        assertLinks(LATER_LINKS, DEFAULT_LINKS, /* expectedEffectiveLinks */ LATER_LINKS, service);
        assertEquals(LATER_LINKS, loadLinksFromDatabase());
        // a server started without default links must not know any
        assertLinks(LATER_LINKS, /* expectedDefaultLinks */ Collections.emptyList(),
                /* expectedEffectiveLinks */ LATER_LINKS, createServiceUsingDatabase());
        // replacing the default must not affect the own links
        service.setDefaultCompetitorAppLinks(EARLIER_LINKS);
        assertLinks(LATER_LINKS, EARLIER_LINKS, /* expectedEffectiveLinks */ LATER_LINKS, service);
        assertEquals(LATER_LINKS, loadLinksFromDatabase());
    }

    /**
     * {@link RacingEventServiceImpl#setCompetitorAppLinks(Iterable)} replicates on its own, so the operation calling it
     * must not be replicated in addition
     */
    @Test
    public void testOperationIsReplicatedExactlyOnce() {
        final RacingEventServiceImpl service = createServiceUsingMocks(/* storedLinksOrNull */ null,
                mock(MongoObjectFactory.class));
        final RacingEventService replica = mock(RacingEventService.class);
        replicate(service, replica);
        service.apply(new SetCompetitorAppLinks(EARLIER_LINKS));
        service.apply(new SetCompetitorAppLinks(Collections.emptyList()));
        service.apply(new SetCompetitorAppLinks(/* competitorAppLinksOrNull */ null));
        final InOrder order = inOrder(replica);
        order.verify(replica).setCompetitorAppLinks(EARLIER_LINKS);
        order.verify(replica).setCompetitorAppLinks(Collections.emptyList());
        order.verify(replica).setCompetitorAppLinks(/* competitorAppLinksOrNull */ null);
        verifyNoMoreInteractions(replica);
    }

    @Test
    public void testFailureToStoreLeavesMemoryAndReplicasUnchanged() {
        final MongoObjectFactory mongoObjectFactory = mock(MongoObjectFactory.class);
        final RacingEventServiceImpl service = createServiceUsingMocks(EARLIER_LINKS, mongoObjectFactory);
        final RacingEventService replica = mock(RacingEventService.class);
        replicate(service, replica);
        doThrow(new MongoException("Expected by this test")).when(mongoObjectFactory).storeCompetitorAppLinks(any());
        assertThrows(MongoException.class, () -> service.setCompetitorAppLinks(LATER_LINKS));
        assertEquals(EARLIER_LINKS, service.getCompetitorAppLinksConfiguration().getOwnLinksOrNull());
        verifyNoInteractions(replica);
        // when the database is available again, so is the service
        doNothing().when(mongoObjectFactory).storeCompetitorAppLinks(any());
        service.setCompetitorAppLinks(LATER_LINKS);
        assertEquals(LATER_LINKS, service.getCompetitorAppLinksConfiguration().getOwnLinksOrNull());
        verify(replica).setCompetitorAppLinks(LATER_LINKS);
    }

    /**
     * The administration applies a change as an operation, the way the replication does.
     */
    @Test
    public void testOperationThatCannotBeStoredIsRefused() {
        final MongoObjectFactory mongoObjectFactory = mock(MongoObjectFactory.class);
        final RacingEventServiceImpl service = createServiceUsingMocks(EARLIER_LINKS, mongoObjectFactory);
        final RacingEventService replica = mock(RacingEventService.class);
        replicate(service, replica);
        doThrow(new MongoException("Expected by this test")).when(mongoObjectFactory).storeCompetitorAppLinks(any());
        assertThrows(MongoException.class, () -> service.apply(new SetCompetitorAppLinks(LATER_LINKS)));
        assertEquals(EARLIER_LINKS, service.getCompetitorAppLinksConfiguration().getOwnLinksOrNull());
        verifyNoInteractions(replica);
    }

    /**
     * The master has stored a change before a replica receives it, and replicas don't read their database. A replica
     * that can't store the change must use it and pass it on all the same.
     */
    @Test
    public void testReplicaUsesChangeFromMasterThatItCannotStore() {
        final MongoObjectFactory mongoObjectFactory = mock(MongoObjectFactory.class);
        final RacingEventServiceImpl replica = createServiceUsingMocks(EARLIER_LINKS, mongoObjectFactory);
        replica.startedReplicatingFrom(mock(ReplicationMasterDescriptor.class));
        final RacingEventService replicaOfReplica = mock(RacingEventService.class);
        replicate(replica, replicaOfReplica);
        doThrow(new MongoException("Expected by this test")).when(mongoObjectFactory).storeCompetitorAppLinks(any());
        replica.applyReceivedReplicated(new SetCompetitorAppLinks(LATER_LINKS));
        assertEquals(LATER_LINKS, replica.getCompetitorAppLinksConfiguration().getOwnLinksOrNull());
        verify(mongoObjectFactory).storeCompetitorAppLinks(LATER_LINKS);
        verify(replicaOfReplica).setCompetitorAppLinks(LATER_LINKS);
    }

    /**
     * The invitation mails and the dialogs with the QR codes read the links. They must not have to wait for a slow
     * database.
     */
    @Test
    public void testReadingDoesNotWaitForChangeInProgress() throws Exception {
        final MongoObjectFactory mongoObjectFactory = mock(MongoObjectFactory.class);
        final RacingEventServiceImpl service = createServiceUsingMocks(EARLIER_LINKS, mongoObjectFactory);
        final HaltingPoint storing = new HaltingPoint();
        doAnswer((final InvocationOnMock invocation) -> {
            storing.pass();
            return null;
        }).when(mongoObjectFactory).storeCompetitorAppLinks(any());
        final HaltingPoint replicating = new HaltingPoint();
        replicate(service, mock(RacingEventService.class), replicating::pass);
        final Callable<List<CompetitorAppLink>> reader = () -> service.getCompetitorAppLinksConfiguration()
                .getOwnLinksOrNull();
        final FutureTask<Void> change = new FutureTask<>(() -> service.setCompetitorAppLinks(LATER_LINKS),
                /* result */ null);
        try {
            start(change);
            storing.awaitHaltedThread();
            final FutureTask<List<CompetitorAppLink>> readWhileStoring = new FutureTask<>(reader);
            start(readWhileStoring);
            assertEquals(EARLIER_LINKS, get(readWhileStoring));
            storing.release();
            replicating.awaitHaltedThread();
            final FutureTask<List<CompetitorAppLink>> readWhileReplicating = new FutureTask<>(reader);
            start(readWhileReplicating);
            assertEquals(LATER_LINKS, get(readWhileReplicating));
        } finally {
            storing.release();
            replicating.release();
        }
        get(change);
    }

    /**
     * The earlier change has been stored and is visible, but its operation has not yet been sent. If the later change
     * could send its operation now, the earlier one's operation would arrive last and undo the later change on the
     * replicas.
     */
    @Test
    public void testLaterChangeWinsEverywhereWhileEarlierOneIsBeingReplicated() throws Exception {
        final RacingEventServiceImpl service = createServiceUsingDatabase();
        final RacingEventService replica = mock(RacingEventService.class);
        final HaltingPoint replicating = new HaltingPoint();
        replicate(service, replica, replicating::pass);
        assertLaterChangeWinsEverywhere(service, replica, replicating);
    }

    /**
     * The earlier change has been stored, but is not yet visible. If the later change could take effect now, the
     * earlier one would then replace it in memory and on the replicas, but not in the database, so that the next
     * restart would bring up different links.
     */
    @Test
    public void testLaterChangeWinsEverywhereWhileEarlierOneIsBeingStored() throws Exception {
        final HaltingPoint storing = new HaltingPoint();
        final MongoObjectFactory mongoObjectFactory = mock(MongoObjectFactory.class);
        doAnswer((final InvocationOnMock invocation) -> {
            PersistenceFactory.INSTANCE.getDefaultMongoObjectFactory()
                    .storeCompetitorAppLinks(invocation.getArgument(/* index */ 0));
            storing.pass();
            return null;
        }).when(mongoObjectFactory).storeCompetitorAppLinks(any());
        final RacingEventServiceImpl service = createServiceUsingMocks(/* storedLinksOrNull */ null,
                mongoObjectFactory);
        final RacingEventService replica = mock(RacingEventService.class);
        replicate(service, replica);
        assertLaterChangeWinsEverywhere(service, replica, storing);
    }

    /**
     * Starts two changes in two threads, the later one not before the earlier one has been halted at the
     * {@code haltingPoint}.
     */
    private void assertLaterChangeWinsEverywhere(final RacingEventServiceImpl service, final RacingEventService replica,
            final HaltingPoint haltingPoint) throws Exception {
        final FutureTask<Void> earlierChange = new FutureTask<>(() -> service.setCompetitorAppLinks(EARLIER_LINKS),
                /* result */ null);
        final FutureTask<Void> laterChange = new FutureTask<>(() -> service.setCompetitorAppLinks(LATER_LINKS),
                /* result */ null);
        try {
            final Thread earlierThread = start(earlierChange);
            haltingPoint.awaitHaltedThread();
            final Thread laterThread = start(laterChange);
            awaitEndOrWaitingFor(laterThread, earlierThread);
        } finally {
            haltingPoint.release();
        }
        get(earlierChange);
        get(laterChange);
        assertEquals(LATER_LINKS, service.getCompetitorAppLinksConfiguration().getOwnLinksOrNull(), "in memory");
        assertEquals(LATER_LINKS, loadLinksFromDatabase(), "in the database");
        final InOrder order = inOrder(replica);
        order.verify(replica).setCompetitorAppLinks(EARLIER_LINKS);
        order.verify(replica).setCompetitorAppLinks(LATER_LINKS);
        verifyNoMoreInteractions(replica);
    }

    /**
     * Waits until {@code thread} has gone as far as it can while {@code haltedThread} is being halted: either it has
     * ended, or it needs a lock that {@code haltedThread} holds. Which of the two happens is not for this method to
     * judge. But without waiting for it, the halted thread could be released too early, and a missing lock would not be
     * noticed.
     */
    private void awaitEndOrWaitingFor(final Thread thread, final Thread haltedThread) throws Exception {
        Wait.wait(() -> {
            final ThreadInfo threadInfoOrNullIfEnded = ManagementFactory.getThreadMXBean()
                    .getThreadInfo(thread.getId());
            return threadInfoOrNullIfEnded == null || threadInfoOrNullIfEnded.getLockOwnerId() == haltedThread.getId();
        }, Optional.of(TIMEOUT), /* sleepBetweenAttempts */ Duration.ONE_MILLISECOND.times(5));
    }

    private Thread start(final FutureTask<?> task) {
        final Thread thread = new Thread(task, getClass().getSimpleName());
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private <T> T get(final FutureTask<T> task) throws Exception {
        return task.get(TIMEOUT.asMillis(), TimeUnit.MILLISECONDS);
    }

    private void replicate(final RacingEventServiceImpl service, final RacingEventService replica) {
        replicate(service, replica, /* beforeApplying */ () -> {
        });
    }

    /**
     * Applies all operations that {@code service} replicates to {@code replica}
     * 
     * @param beforeApplying
     *            runs in the thread that replicates, before each operation
     */
    private void replicate(final RacingEventServiceImpl service, final RacingEventService replica,
            final Runnable beforeApplying) {
        service.addOperationExecutionListener(new OperationExecutionListener<RacingEventService>() {
            @Override
            public <T> void executed(final OperationWithResult<RacingEventService, T> operation) {
                beforeApplying.run();
                try {
                    operation.internalApplyTo(replica);
                } catch (final Exception e) {
                    // the service under test would only log an exception, but not an error
                    throw new AssertionError(e);
                }
            }
        });
    }

    /**
     * Halts the first thread that wants to pass until the test {@link #release() releases} it. All later ones pass
     * without being halted.
     */
    private static class HaltingPoint {
        private final AtomicBoolean haltNextThread = new AtomicBoolean(/* initialValue */ true);
        private final CountDownLatch halted = new CountDownLatch(/* count */ 1);
        private final CountDownLatch released = new CountDownLatch(/* count */ 1);

        private void pass() {
            if (haltNextThread.getAndSet(false)) {
                halted.countDown();
                await(released, "The halted thread was not released");
            }
        }

        private void awaitHaltedThread() {
            await(halted, "No thread arrived at the halting point");
        }

        private void release() {
            released.countDown();
        }

        private void await(final CountDownLatch latch, final String messageUponTimeout) {
            try {
                assertTrue(latch.await(TIMEOUT.asMillis(), TimeUnit.MILLISECONDS), messageUponTimeout);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }
}
