package com.sap.sse.common.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.ListIterator;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import com.sap.sse.common.Util;

/**
 * Checks the cursor contract of {@link Util#listIterator(Iterable)} and its positioned variants.
 * A non-serializable list must supply its own cursor without a copy, whereas a non-list iterable must
 * be consumed only once per helper invocation. These distinctions matter both for efficient backward
 * traversal and for the documented difference between mutating the source list and mutating a copy.
 */
class UtilListIteratorTest {
    @Test
    void delegatesDirectlyEvenForNonSerializableLists() {
        final ListIterator<String> expected = Arrays.asList("first", "last").listIterator();
        final AtomicInteger noArgumentCalls = new AtomicInteger();
        final List<Integer> positions = new ArrayList<>();
        final Iterable<String> source = new AbstractList<String>() {
            @Override
            public String get(final int index) {
                throw new AssertionError("The helper must not copy or traverse a list");
            }

            @Override
            public int size() {
                return 2;
            }

            @Override
            public ListIterator<String> listIterator() {
                noArgumentCalls.incrementAndGet();
                return expected;
            }

            @Override
            public ListIterator<String> listIterator(final int index) {
                positions.add(index);
                return expected;
            }
        };
        assertSame(expected, Util.listIterator(source));
        assertSame(expected, Util.listIterator(source, /* index */ 1));
        assertSame(expected, Util.listIteratorAtEnd(source));
        assertEquals(/* expected */ 1, noArgumentCalls.get());
        assertEquals(Arrays.asList(/* a */ 1, /* a */ 2), positions);
    }

    @Test
    void indexedCursorsHonorEveryPositionAndBounds() {
        final List<String> values = Arrays.asList("first", "middle", "last");
        final Iterable<String> nonList = values::iterator;
        for (final Iterable<String> source : Arrays.asList(values, nonList)) {
            for (int index = 0; index <= values.size(); index++) {
                final ListIterator<String> forward = Util.listIterator(source, index);
                final ListIterator<String> backward = Util.listIterator(source, index);
                assertEquals(index, forward.nextIndex());
                assertEquals(index - 1, backward.previousIndex());
                for (int position = index; position < values.size(); position++) {
                    assertEquals(values.get(position), forward.next());
                }
                for (int position = index - 1; position >= 0; position--) {
                    assertEquals(values.get(position), backward.previous());
                }
                assertFalse(forward.hasNext());
                assertFalse(backward.hasPrevious());
            }
            assertThrows(IndexOutOfBoundsException.class, () -> Util.listIterator(source, /* index */ -1));
            assertThrows(IndexOutOfBoundsException.class, () -> Util.listIterator(source, values.size() + 1));
        }
    }

    @Test
    void nonListMaterializationUsesOneTraversalAndMutatesOnlyItsCopy() {
        for (final Function<Iterable<String>, ListIterator<String>> helper : helpers()) {
            final List<String> original = new ArrayList<>(Arrays.asList("first", "last"));
            final AtomicInteger traversals = new AtomicInteger();
            final Iterable<String> source = () -> {
                assertEquals(/* expected */ 0, traversals.getAndIncrement(), "Do not count and then copy");
                return original.iterator();
            };
            final ListIterator<String> iterator = helper.apply(source);
            assertEquals(/* expected */ 1, traversals.get());
            while (iterator.hasPrevious()) {
                iterator.previous();
            }
            assertEquals("first", iterator.next());
            iterator.set("changed");
            iterator.add("inserted");
            assertEquals("last", iterator.next());
            iterator.remove();
            assertEquals("inserted", iterator.previous());
            assertEquals("changed", iterator.previous());
            assertEquals(Arrays.asList("first", "last"), original);
        }
    }

    @Test
    void directListCursorsRetainSourceMutationSemantics() {
        for (final Function<Iterable<String>, ListIterator<String>> helper : helpers()) {
            final List<String> source = new ArrayList<>(Arrays.asList("first", "last"));
            final ListIterator<String> iterator = helper.apply(source);
            while (iterator.hasPrevious()) {
                iterator.previous();
            }
            iterator.next();
            iterator.set("changed");
            iterator.add("inserted");
            iterator.next();
            iterator.remove();
            assertEquals(Arrays.asList("changed", "inserted"), source);
        }
    }

    @Test
    void directReadOnlyListsKeepTheirMutationRestrictions() {
        final Iterable<String> source = Collections.unmodifiableList(Arrays.asList("first", "last"));
        for (final Function<Iterable<String>, ListIterator<String>> helper : helpers()) {
            final ListIterator<String> iterator = helper.apply(source);
            while (iterator.hasPrevious()) {
                iterator.previous();
            }
            iterator.next();
            assertThrows(UnsupportedOperationException.class, iterator::remove);
            assertThrows(UnsupportedOperationException.class, () -> iterator.set("changed"));
            assertThrows(UnsupportedOperationException.class, () -> iterator.add("inserted"));
        }
    }

    @Test
    void cursorsAreIndependentAndPreserveNullElementsInBothDirections() {
        final List<String> values = Arrays.asList("first", /* element */ null, "last");
        final Iterable<String> nonList = values::iterator;
        for (final Iterable<String> source : Arrays.asList(values, nonList)) {
            final ListIterator<String> forward = Util.listIterator(source);
            final ListIterator<String> another = Util.listIterator(source);
            final ListIterator<String> backward = Util.listIteratorAtEnd(source);
            assertEquals("first", forward.next());
            assertNull(forward.next());
            assertEquals("last", forward.next());
            assertEquals("last", backward.previous());
            assertNull(backward.previous());
            assertEquals("first", backward.previous());
            assertEquals("first", another.next());
        }
    }

    @Test
    void emptySequencesHaveNoNextOrPreviousElement() {
        final List<String> empty = Collections.emptyList();
        final Iterable<String> nonList = empty::iterator;
        for (final Iterable<String> source : Arrays.asList(empty, nonList)) {
            for (final ListIterator<String> iterator : Arrays.asList(Util.listIterator(source),
                    Util.listIterator(source, /* index */ 0), Util.listIteratorAtEnd(source))) {
                assertEquals(/* expected */ 0, iterator.nextIndex());
                assertEquals(/* expected */ -1, iterator.previousIndex());
                assertFalse(iterator.hasNext());
                assertFalse(iterator.hasPrevious());
                assertThrows(NoSuchElementException.class, iterator::next);
                assertThrows(NoSuchElementException.class, iterator::previous);
            }
            assertThrows(IndexOutOfBoundsException.class, () -> Util.listIterator(source, /* index */ 1));
        }
    }

    private Iterable<Function<Iterable<String>, ListIterator<String>>> helpers() {
        return Arrays.asList(Util::listIterator, source -> Util.listIterator(source, /* index */ 1),
                Util::listIteratorAtEnd);
    }
}
