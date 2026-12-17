package org.telegram.messenger.modegram;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class DeletedArchivePageGuardTest {
    @Test public void onlyLoadsPendingAtRemovalAreStale() {
        DeletedArchivePageGuard guard = new DeletedArchivePageGuard();
        guard.invalidatePending(Arrays.asList(1, 2));
        assertTrue(guard.isStale(1));
        assertTrue(guard.isStale(2));
        assertFalse(guard.isStale(3));
        guard.finish(1);
        assertFalse(guard.isStale(1));
        assertTrue(guard.isStale(2));
        guard.invalidatePending(Arrays.asList(2, 3));
        assertTrue(guard.isStale(3));
        guard.reset();
        assertFalse(guard.isStale(2));
        assertFalse(guard.isStale(3));
    }
}
