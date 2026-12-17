package org.telegram.messenger.modegram;

/** Bounds for merging local archive records into a cached server-history page. */
public final class DeletedHistoryWindow {
    private DeletedHistoryWindow() {
    }

    public static final class Range {
        public final int minId;
        public final int maxId;

        private Range(int minId, int maxId) {
            this.minId = minId;
            this.maxId = maxId;
        }
    }

    /**
     * If a bounded archive page overflowed, defer live rows past its last
     * retained ID to a later page instead of jumping over archive entries.
     */
    public static boolean deferLiveId(int id, int cutoff, boolean forward) {
        return id > 0 && cutoff > 0 && (forward ? id > cutoff : id < cutoff);
    }

    /** Extend only after the caller proves the initial live cache has no holes. */
    public static Range includeOlderWhenInitialCacheComplete(Range range, boolean complete) {
        if (range == null || !complete) {
            return range;
        }
        return new Range(1, range.maxId);
    }

    /** A local item must not be inserted between two parts of a live album. */
    public static boolean splitsLiveAlbum(long beforeGroupId, long afterGroupId) {
        return beforeGroupId != 0 && beforeGroupId == afterGroupId;
    }

    /** Keep a cache preview from consuming the still-pending server load. */
    public static int previewLoadIndex(int index, boolean waitingForServer, boolean hasRetainedEntries) {
        return index > 0 && waitingForServer && hasRetainedEntries ? -index : index;
    }

    /**
     * The caller supplies the minimum and maximum positive, non-ephemeral IDs in
     * the cached page. For an empty directional page, the anchor alone safely
     * bounds the next archive window. Around-unread pages remain conservative.
     * Load types match MessagesController: backward=0, forward=1, unread=2.
     */
    public static Range forPage(int minKnown, int maxKnown, int anchor, int loadType) {
        if (minKnown == Integer.MAX_VALUE && maxKnown == 0) {
            if (anchor == 0 && (loadType == 0 || loadType == 2)) {
                return new Range(1, Integer.MAX_VALUE);
            }
            if (loadType == 0 && anchor > 1) {
                return new Range(1, anchor - 1);
            }
            if (loadType == 1 && anchor > 0 && anchor < Integer.MAX_VALUE) {
                return new Range(anchor + 1, Integer.MAX_VALUE);
            }
        }
        if (minKnown <= 0 || maxKnown < minKnown || anchor < 0 || loadType < 0 || loadType > 2) {
            return null;
        }
        int lower = minKnown;
        int upper = maxKnown;
        if (anchor == 0) {
            if (loadType == 1) {
                return null;
            }
            upper = Integer.MAX_VALUE;
        } else if (loadType == 0) {
            if (anchor == 1) {
                return null;
            }
            // Never include the anchor or the opposite side of it, even if a
            // cache query happens to return an overlapping or unusual page.
            upper = anchor - 1;
        } else if (loadType == 1) {
            if (anchor == Integer.MAX_VALUE) {
                return null;
            }
            lower = anchor + 1;
        }
        return lower <= upper ? new Range(lower, upper) : null;
    }
}
