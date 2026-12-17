package org.telegram.messenger.modegram;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class DeletedArchiveReadGuardTest {
    @Test public void unrelatedDeleteDoesNotCancelPendingRead() {
        DeletedArchiveReadGuard guard = new DeletedArchiveReadGuard();
        DeletedArchiveReadGuard.Ticket first = guard.snapshot(Arrays.asList(11, 12));
        guard.invalidate(Collections.singletonList(12));
        assertTrue(guard.isCurrent(first, 11));
        assertFalse(guard.isCurrent(first, 12));
        assertFalse(guard.isCurrent(first, 13));
    }

    @Test public void repeatedDeleteAndNewReadAreIndependent() {
        DeletedArchiveReadGuard guard = new DeletedArchiveReadGuard();
        DeletedArchiveReadGuard.Ticket old = guard.snapshot(Collections.singletonList(11));
        guard.invalidate(Collections.singletonList(11));
        DeletedArchiveReadGuard.Ticket newer = guard.snapshot(Collections.singletonList(11));
        assertFalse(guard.isCurrent(old, 11));
        assertTrue(guard.isCurrent(newer, 11));
        guard.invalidate(Collections.singletonList(11));
        assertFalse(guard.isCurrent(newer, 11));
    }

    @Test public void clearingArchiveInvalidatesAllPriorTickets() {
        DeletedArchiveReadGuard guard = new DeletedArchiveReadGuard();
        DeletedArchiveReadGuard.Ticket old = guard.snapshot(Arrays.asList(11, 12));
        guard.invalidateAll();
        DeletedArchiveReadGuard.Ticket newer = guard.snapshot(Collections.singletonList(11));
        assertFalse(guard.isCurrent(old, 11));
        assertFalse(guard.isCurrent(old, 12));
        assertTrue(guard.isCurrent(newer, 11));
    }
}
