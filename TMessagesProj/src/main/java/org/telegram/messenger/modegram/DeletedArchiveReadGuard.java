package org.telegram.messenger.modegram;

import java.util.HashMap;

/** Guards asynchronous archive reads. All calls must run on the UI thread. */
public final class DeletedArchiveReadGuard {
    public static final class Ticket {
        private final long epoch;
        private final HashMap<Integer, Long> versions;

        private Ticket(long epoch, HashMap<Integer, Long> versions) {
            this.epoch = epoch;
            this.versions = versions;
        }
    }

    private long epoch;
    private final HashMap<Integer, Long> versions = new HashMap<>();

    public Ticket snapshot(Iterable<Integer> ids) {
        HashMap<Integer, Long> captured = new HashMap<>();
        for (Integer id : ids) {
            if (id != null && id > 0) {
                long version = version(id);
                versions.put(id, version);
                captured.put(id, version);
            }
        }
        return new Ticket(epoch, captured);
    }

    public void invalidate(Iterable<Integer> ids) {
        for (Integer id : ids) {
            if (id != null && id > 0 && versions.containsKey(id)) {
                versions.put(id, version(id) + 1);
            }
        }
    }

    public void invalidateAll() {
        epoch++;
        versions.clear();
    }

    public boolean isCurrent(Ticket ticket, int id) {
        Long captured = ticket.versions.get(id);
        return ticket.epoch == epoch && captured != null && captured == version(id);
    }

    private long version(int id) {
        Long version = versions.get(id);
        return version == null ? 0 : version;
    }
}
