package org.telegram.messenger.modegram;

import java.util.HashSet;

/** Reject archive rows from history loads that were pending when copies were removed.
 * All calls must run on the UI thread. Ordinary live history is not rejected.
 */
public final class DeletedArchivePageGuard {
    private final HashSet<Integer> stale = new HashSet<>();

    public void invalidatePending(Iterable<Integer> pending) {
        for (Integer index : pending) {
            if (index != null) {
                stale.add(index);
            }
        }
    }

    public boolean isStale(int index) {
        return stale.contains(index);
    }

    /** A cache preview is not final and must not consume the stale marker. */
    public void finish(int index) {
        stale.remove(index);
    }

    public void reset() {
        stale.clear();
    }
}
