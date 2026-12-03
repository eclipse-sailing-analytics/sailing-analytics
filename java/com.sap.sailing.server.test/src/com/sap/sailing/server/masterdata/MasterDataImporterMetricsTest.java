package com.sap.sailing.server.masterdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sap.sailing.domain.base.DomainFactory;
import com.sap.sailing.domain.common.DeviceIdentifier;
import com.sap.sailing.domain.common.tracking.GPSFix;
import com.sap.sailing.domain.common.tracking.impl.GPSFixImpl;
import com.sap.sailing.domain.racelog.tracking.FixIngestionMetrics;
import com.sap.sailing.domain.racelog.tracking.SensorFixStore;
import com.sap.sailing.domain.racelogtracking.impl.SmartphoneImeiIdentifierImpl;
import com.sap.sailing.server.interfaces.RacingEventService;
import com.sap.sse.common.TimePoint;
import com.sap.sse.common.Util;
import com.sap.sse.common.impl.DegreePosition;

/**
 * Checks the sensor-stream reporting boundary without importing a complete graph or connecting to a database.
 * The mocked store deliberately has no race listeners, matching the first season imported into an empty instance.
 * Input counts must still be reported, including the read but not yet stored tail of a truncated stream, and diagnostics
 * must preserve the baseline's full-batch and final-partial-batch storage behavior.
 */
public class MasterDataImporterMetricsTest {
    private final RacingEventService service = mock(RacingEventService.class);
    private final SensorFixStore store = mock(SensorFixStore.class);
    private final UUID importId = UUID.randomUUID();
    private final List<Integer> storedBatchSizes = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();
    private final Logger logger = Logger.getLogger(FixIngestionMetrics.class.getName());
    private Level previousLevel;
    private final Handler handler = new Handler() {
        @Override
        public void publish(final LogRecord record) {
            messages.add(record.getMessage());
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    public void setUp() throws Exception {
        previousLevel = logger.getLevel();
        logger.setLevel(Level.FINE);
        logger.addHandler(handler);
        when(service.getSensorFixStore()).thenReturn(store);
        doAnswer(invocation -> {
            storedBatchSizes.add(Util.size(invocation.getArgument(/* index */ 1)));
            return Collections.emptyList();
        }).when(store).storeFixes(any(DeviceIdentifier.class), any(),
                eq(/* value */ false), eq(/* value */ false));
    }

    @AfterEach
    public void tearDown() {
        logger.removeHandler(handler);
        logger.setLevel(previousLevel);
    }

    @Test
    public void emptyStreamStillProducesCompletedInterval() throws Exception {
        importSensorStream(/* numberOfFixes */ 0, /* complete */ true);
        assertTrue(storedBatchSizes.isEmpty());
        assertInterval(/* numberOfFixes */ 0, /* completed */ true);
    }

    @Test
    public void firstSeasonCountsInputAndStoresFinalPartialBatchWithoutRaceListeners() throws Exception {
        importSensorStream(/* numberOfFixes */ 5001, /* complete */ true);
        assertEquals(Arrays.asList(/* first batch */ 5000, /* final batch */ 1), storedBatchSizes);
        assertInterval(/* numberOfFixes */ 5001, /* completed */ true);
    }

    @Test
    public void truncatedStreamReportsPartialInputAndFailureWithoutFlushingUnfinishedBatch() throws Exception {
        final InvocationTargetException exception = assertThrows(InvocationTargetException.class,
                () -> importSensorStream(/* numberOfFixes */ 5001, /* complete */ false));
        assertTrue(exception.getCause() instanceof EOFException);
        assertEquals(Collections.singletonList(/* full batch */ 5000), storedBatchSizes);
        assertInterval(/* numberOfFixes */ 5001, /* completed */ false);
    }

    @Test
    public void disabledMetricsPreserveStreamStorageWithoutReport() throws Exception {
        logger.setLevel(Level.INFO);
        importSensorStream(/* numberOfFixes */ 5001, /* complete */ true);
        assertEquals(Arrays.asList(/* first batch */ 5000, /* final batch */ 1), storedBatchSizes);
        assertTrue(messages.isEmpty());
    }

    private void importSensorStream(final int numberOfFixes, final boolean complete) throws Exception {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (final ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            if (numberOfFixes > 0) {
                output.writeObject(new SmartphoneImeiIdentifierImpl("Reused device"));
                final GPSFix fix = new GPSFixImpl(new DegreePosition(/* latDeg */ 54, /* lngDeg */ 10),
                        TimePoint.of(/* millis */ 150000));
                for (int i = 0; i < numberOfFixes; i++) {
                    output.writeObject(fix);
                }
                if (complete) {
                    output.writeObject(/* obj */ null);
                }
            }
            if (complete) {
                output.writeObject(/* obj */ null);
            }
        }
        final MasterDataImporter importer = new MasterDataImporter(mock(DomainFactory.class), service,
                /* user */ null, /* tenant */ null);
        final Method method = MasterDataImporter.class.getDeclaredMethod("importRaceLogTrackingGPSFixes",
                ObjectInputStream.class, UUID.class, int.class);
        method.setAccessible(true);
        try (final ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            method.invoke(importer, input, importId, numberOfFixes > 0 ? 1 : 0);
        }
    }

    private void assertInterval(final int numberOfFixes, final boolean completed) {
        assertEquals(/* expected */ 1, messages.size());
        final String message = messages.get(/* index */ 0);
        assertTrue(message.startsWith("Fix ingestion interval import=" + importId + " phase=sensor-stream"));
        assertTrue(message.contains("streamCompleted=" + completed + " streamedFixes=" + numberOfFixes));
        assertTrue(message.contains("elapsedMillis="));
        assertTrue(message.contains(" BATCHES=0 "));
        assertTrue(message.contains(" DEVICE_MAPPING_LOOKUPS=0 "));
    }
}
