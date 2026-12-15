package org.telegram.messenger.modegram;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DeletedMessagePolicyTest {
    @Test
    public void retainsOnlyOrdinaryIncomingRemoteDeletes() {
        assertTrue(DeletedMessagePolicy.mayRetain(true, true, false, false, false, true, 0, 0, false));
        assertFalse(DeletedMessagePolicy.mayRetain(false, true, false, false, false, true, 0, 0, false));
        assertFalse(DeletedMessagePolicy.mayRetain(true, false, false, false, false, true, 0, 0, false));
        assertFalse(DeletedMessagePolicy.mayRetain(true, true, true, false, false, true, 0, 0, false));
        assertFalse(DeletedMessagePolicy.mayRetain(true, true, false, true, false, true, 0, 0, false));
        assertFalse(DeletedMessagePolicy.mayRetain(true, true, false, false, true, true, 0, 0, false));
    }

    @Test
    public void rejectsMismatchedOrUnknownArchiveIdentity() {
        assertTrue(DeletedMessagePolicy.matchesIdentity(42, 17, 42, 17));
        assertTrue(DeletedMessagePolicy.matchesIdentity(-42, 17, -42, 17));
        assertFalse(DeletedMessagePolicy.matchesIdentity(42, 17, 43, 17));
        assertFalse(DeletedMessagePolicy.matchesIdentity(42, 17, 42, 18));
        assertFalse(DeletedMessagePolicy.matchesIdentity(42, 17, 0, 17));
        assertFalse(DeletedMessagePolicy.matchesIdentity(0, 17, 0, 17));
        assertFalse(DeletedMessagePolicy.matchesIdentity(42, 0, 42, 0));
        assertFalse(DeletedMessagePolicy.matchesIdentity(42, -1, 42, -1));
    }

    @Test
    public void excludesExpiringOrUnknownMessages() {
        assertFalse(DeletedMessagePolicy.mayRetain(true, true, false, false, false, false, 0, 0, false));
        assertFalse(DeletedMessagePolicy.mayRetain(true, true, false, false, false, true, 1, 0, false));
        assertFalse(DeletedMessagePolicy.mayRetain(true, true, false, false, false, true, 0, 1, false));
        assertFalse(DeletedMessagePolicy.mayRetain(true, true, false, false, false, true, 0, 0, true));
        assertFalse(DeletedMessagePolicy.mayRetain(true, true, false, false, false, true, -1, 0, false));
    }
}
