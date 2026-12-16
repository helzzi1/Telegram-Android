package org.telegram.messenger.modegram;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Random;
import static org.junit.Assert.*;

public class DeletedHistoryWindowTest {
    @Test public void overflowKeepsLiveRowsOnTheCorrectSideOfTheCutoff() {
        assertTrue(DeletedHistoryWindow.deferLiveId(19, 20, false));
        assertFalse(DeletedHistoryWindow.deferLiveId(20, 20, false));
        assertFalse(DeletedHistoryWindow.deferLiveId(21, 20, false));
        assertTrue(DeletedHistoryWindow.deferLiveId(21, 20, true));
        assertFalse(DeletedHistoryWindow.deferLiveId(20, 20, true));
        assertFalse(DeletedHistoryWindow.deferLiveId(-1, 20, false));
        assertFalse(DeletedHistoryWindow.deferLiveId(1, 0, false));
    }
    @Test public void localCopyMustNotSplitAnExistingAlbum() {
        assertTrue(DeletedHistoryWindow.splitsLiveAlbum(9, 9));
        assertFalse(DeletedHistoryWindow.splitsLiveAlbum(0, 0));
        assertFalse(DeletedHistoryWindow.splitsLiveAlbum(9, 0));
        assertFalse(DeletedHistoryWindow.splitsLiveAlbum(0, 9));
        assertFalse(DeletedHistoryWindow.splitsLiveAlbum(9, 10));
    }
    @Test public void cachePreviewDoesNotConsumePendingServerLoad() {
        assertEquals(-7, DeletedHistoryWindow.previewLoadIndex(7, true, true));
        assertEquals(7, DeletedHistoryWindow.previewLoadIndex(7, false, true));
        assertEquals(7, DeletedHistoryWindow.previewLoadIndex(7, true, false));
        assertEquals(-7, DeletedHistoryWindow.previewLoadIndex(-7, true, true));
        assertEquals(0, DeletedHistoryWindow.previewLoadIndex(0, true, true));
    }
    @Test public void initialWindowIncludesNewestArchivedMessages() {
        DeletedHistoryWindow.Range r = DeletedHistoryWindow.forPage(20, 30, 0, 2);
        assertEquals(20, r.minId);
        assertEquals(Integer.MAX_VALUE, r.maxId);
    }
    @Test public void emptyPagesUseSafeAnchorBounds() {
        DeletedHistoryWindow.Range r = DeletedHistoryWindow.forPage(Integer.MAX_VALUE, 0, 0, 0);
        assertNotNull(r);
        assertEquals(1, r.minId);
        assertEquals(Integer.MAX_VALUE, r.maxId);
        r = DeletedHistoryWindow.forPage(Integer.MAX_VALUE, 0, 50, 0);
        assertEquals(1, r.minId);
        assertEquals(49, r.maxId);
        r = DeletedHistoryWindow.forPage(Integer.MAX_VALUE, 0, 50, 1);
        assertEquals(51, r.minId);
        assertEquals(Integer.MAX_VALUE, r.maxId);
        assertNull(DeletedHistoryWindow.forPage(Integer.MAX_VALUE, 0, 0, 1));
        assertNull(DeletedHistoryWindow.forPage(Integer.MAX_VALUE, 0, 1, 0));
        assertNull(DeletedHistoryWindow.forPage(Integer.MAX_VALUE, 0, Integer.MAX_VALUE, 1));
        assertNull(DeletedHistoryWindow.forPage(Integer.MAX_VALUE, 0, 50, 2));
    }
    @Test public void completeInitialCacheCanIncludeOlderArchiveRows() {
        DeletedHistoryWindow.Range initial = DeletedHistoryWindow.forPage(99, 100, 0, 2);
        assertEquals(99, initial.minId);
        DeletedHistoryWindow.Range safe = DeletedHistoryWindow.includeOlderWhenInitialCacheComplete(initial, true);
        assertEquals(1, safe.minId);
        assertEquals(Integer.MAX_VALUE, safe.maxId);
        assertEquals(99, DeletedHistoryWindow.includeOlderWhenInitialCacheComplete(initial, false).minId);
        assertNull(DeletedHistoryWindow.includeOlderWhenInitialCacheComplete(null, true));
    }
    @Test public void backwardWindowIncludesGapToAnchor() {
        DeletedHistoryWindow.Range r = DeletedHistoryWindow.forPage(20, 30, 40, 0);
        assertEquals(20, r.minId);
        assertEquals(39, r.maxId);
    }
    @Test public void forwardWindowIncludesGapToAnchor() {
        DeletedHistoryWindow.Range r = DeletedHistoryWindow.forPage(40, 50, 30, 1);
        assertEquals(31, r.minId);
        assertEquals(50, r.maxId);
    }
    @Test public void directionalPagesNeverCrossOrRepeatTheirAnchor() {
        DeletedHistoryWindow.Range backward = DeletedHistoryWindow.forPage(20, 50, 40, 0);
        assertEquals(20, backward.minId);
        assertEquals(39, backward.maxId);
        DeletedHistoryWindow.Range forward = DeletedHistoryWindow.forPage(20, 50, 30, 1);
        assertEquals(31, forward.minId);
        assertEquals(50, forward.maxId);
        assertNull(DeletedHistoryWindow.forPage(40, 50, 40, 0));
        assertNull(DeletedHistoryWindow.forPage(10, 30, 30, 1));
        assertNull(DeletedHistoryWindow.forPage(1, 30, 1, 0));
        assertNull(DeletedHistoryWindow.forPage(1, 30, 0, 1));
        assertNull(DeletedHistoryWindow.forPage(1, Integer.MAX_VALUE, Integer.MAX_VALUE, 1));
    }
    // Model only: assumes complete, valid cache pages with no server response,
    // holes or concurrent updates. Android pagination needs separate testing.
    @Test public void cachedDirectionalPagesDoNotSkipOrRepeatIds() {
        Random random = new Random(764991L);
        for (int iteration = 0; iteration < 200; iteration++) {
            HashSet<Integer> live = new HashSet<>();
            HashSet<Integer> archived = new HashSet<>();
            for (int id = 2; id <= 100; id++) {
                if (random.nextInt(4) == 0) live.add(id);
                if (random.nextInt(3) == 0) archived.add(id);
            }
            ArrayList<Integer> expected = new ArrayList<>(live);
            for (int id : archived) if (!live.contains(id)) expected.add(id);
            Collections.sort(expected);
            for (boolean forward : new boolean[]{false, true}) {
                ArrayList<Integer> actual = new ArrayList<>();
                int anchor = forward ? 1 : 101;
                for (int page = 0; page < 110; page++) {
                    ArrayList<Integer> livePage = new ArrayList<>();
                    for (int id : live) if (forward ? id > anchor : id < anchor) livePage.add(id);
                    Collections.sort(livePage);
                    if (!forward) Collections.reverse(livePage);
                    if (livePage.size() > 5) livePage.subList(5, livePage.size()).clear();
                    int min = livePage.isEmpty() ? Integer.MAX_VALUE : Collections.min(livePage);
                    int max = livePage.isEmpty() ? 0 : Collections.max(livePage);
                    DeletedHistoryWindow.Range range = DeletedHistoryWindow.forPage(min, max, anchor, forward ? 1 : 0);
                    ArrayList<Integer> retained = new ArrayList<>();
                    if (range != null) {
                        for (int id : archived) {
                            if (!live.contains(id) && id >= range.minId && id <= range.maxId) retained.add(id);
                        }
                    }
                    Collections.sort(retained);
                    if (!forward) Collections.reverse(retained);
                    if (retained.size() > 5) {
                        retained.subList(5, retained.size()).clear();
                        int cutoff = retained.get(retained.size() - 1);
                        for (int i = livePage.size() - 1; i >= 0; i--) {
                            if (DeletedHistoryWindow.deferLiveId(livePage.get(i), cutoff, forward)) livePage.remove(i);
                        }
                    }
                    livePage.addAll(retained);
                    if (livePage.isEmpty()) break;
                    Collections.sort(livePage);
                    if (!forward) Collections.reverse(livePage);
                    actual.addAll(livePage);
                    int nextAnchor = livePage.get(livePage.size() - 1);
                    assertTrue(forward ? nextAnchor > anchor : nextAnchor < anchor);
                    anchor = nextAnchor;
                }
                if (!forward) Collections.reverse(actual);
                assertEquals(expected, actual);
            }
        }
    }
    @Test public void unsafeBoundsAndUnsupportedPagesFailClosed() {
        assertNull(DeletedHistoryWindow.forPage(0, 30, 0, 2));
        assertNull(DeletedHistoryWindow.forPage(31, 30, 0, 2));
        assertNull(DeletedHistoryWindow.forPage(1, 30, -1, 0));
        assertNull(DeletedHistoryWindow.forPage(1, 30, 1, 3));
    }
}
