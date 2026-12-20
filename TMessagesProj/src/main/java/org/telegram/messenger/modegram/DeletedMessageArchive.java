package org.telegram.messenger.modegram;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLiteDatabase;
import org.telegram.SQLite.SQLiteException;
import org.telegram.SQLite.SQLitePreparedStatement;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Storage primitives for the experimental local deleted-message archive.
 * All methods must run on the owning account's MessagesStorage queue, using
 * that account's database.
 */
public final class DeletedMessageArchive {
    private DeletedMessageArchive() {
    }

    public static final class Entry {
        public final int messageId;
        public final byte[] data;
        public final long deletedAt;

        Entry(int messageId, byte[] data, long deletedAt) {
            this.messageId = messageId;
            this.data = data;
            this.deletedAt = deletedAt;
        }
    }

    // Experimental test build: device behavior and Android integration are not yet verified.
    public static final boolean CAPTURE_ENABLED = true;

    /**
     * Resolve non-channel updates (which contain message IDs but no dialog ID),
     * then copy eligible cached rows. An ambiguous ID is intentionally skipped.
     * Caller must invoke this on the account's storage queue before normal deletion.
     */
    public static HashMap<Long, ArrayList<Integer>> captureRemoteDeletions(SQLiteDatabase db, long dialogId,
                                              ArrayList<Integer> messageIds, long deletedAt) {
        HashMap<Long, ArrayList<Integer>> captured = new HashMap<>();
        // The user setting only controls new captures. Existing archive reads
        // and explicit cleanup remain available while it is turned off.
        if (!CAPTURE_ENABLED || !ModeGramSettings.isAntiDeletionEnabled() || messageIds == null) {
            return captured;
        }
        // Expiring cloud media needs a separate metadata-only archive: Telegram
        // may replace the original media with a placeholder rather than delete it.
        ExpiringMediaArchive.capture(db, dialogId, messageIds, deletedAt);
        // The first successful capture creates/verifies the table. All rows
        // in this batch use the same database on the same storage queue.
        boolean tableReady = false;
        for (Integer id : messageIds) {
            if (id == null || id <= 0) {
                continue;
            }
            try {
                long resolvedDialogId = dialogId;
                if (resolvedDialogId == 0) {
                    SQLiteCursor cursor = db.queryFinalized(
                            "SELECT uid FROM messages_v2 WHERE mid = ? AND is_channel = 0 LIMIT 2", id);
                    try {
                        if (!cursor.next()) {
                            continue;
                        }
                        resolvedDialogId = cursor.longValue(0);
                        if (cursor.next()) {
                            continue;
                        }
                    } finally {
                        cursor.dispose();
                    }
                }
                if (captureRemoteDeletion(db, resolvedDialogId, id, deletedAt, tableReady)) {
                    tableReady = true;
                    ArrayList<Integer> savedIds = captured.get(resolvedDialogId);
                    if (savedIds == null) {
                        savedIds = new ArrayList<>();
                        captured.put(resolvedDialogId, savedIds);
                    }
                    savedIds.add(id);
                }
            } catch (Exception e) {
                // A single bad cached message must not block the rest or normal deletion.
                FileLog.e(e);
            }
        }
        return captured;
    }

    /**
     * Archive cached history in bounded batches before a chat/history deletion.
     * Only the most recent previewLimit IDs are returned for UI refresh; older
     * saved rows remain in the archive for paged history. No network is used.
     */
    public static ArrayList<Integer> captureCachedHistory(SQLiteDatabase db, long dialogId, int maxId,
                                                           long deletedAt, int previewLimit) throws SQLiteException {
        ArrayList<Integer> preview = new ArrayList<>();
        if (!CAPTURE_ENABLED || !ModeGramSettings.isAntiDeletionEnabled() || dialogId == 0
                || DialogObject.isEncryptedDialog(dialogId) || maxId <= 0) return preview;
        long before = (long) maxId + 1;
        while (before > 1) {
            ArrayList<Integer> ids = new ArrayList<>(200);
            SQLiteCursor cursor = db.queryFinalized(
                    "SELECT mid FROM messages_v2 WHERE uid = ? AND mid > 0 AND mid < ? ORDER BY mid DESC LIMIT 200",
                    dialogId, before);
            try {
                while (cursor.next()) ids.add(cursor.intValue(0));
            } finally {
                cursor.dispose();
            }
            if (ids.isEmpty()) break;
            HashMap<Long, ArrayList<Integer>> saved = captureRemoteDeletions(db, dialogId, ids, deletedAt);
            ArrayList<Integer> savedIds = saved.get(dialogId);
            if (savedIds != null && preview.size() < previewLimit) {
                int n = Math.min(savedIds.size(), previewLimit - preview.size());
                preview.addAll(savedIds.subList(0, n));
            }
            before = ids.get(ids.size() - 1);
        }
        return preview;
    }

    // The native SQLite wrapper returns -1 for SQLITE_BUSY rather than throwing.
    // Never report success unless a write statement actually reaches SQLITE_DONE.
    private static void stepDone(SQLitePreparedStatement statement) throws SQLiteException {
        if (statement.step() != 1) {
            throw new SQLiteException("ModeGram archive write did not complete");
        }
    }

    private static void executeWrite(SQLiteDatabase db, String sql) throws SQLiteException {
        SQLitePreparedStatement statement = db.executeFast(sql);
        try {
            stepDone(statement);
        } finally {
            statement.dispose();
        }
    }

    private static void ensureTable(SQLiteDatabase db) throws SQLiteException {
        executeWrite(db, "CREATE TABLE IF NOT EXISTS modegram_deleted_messages " +
                "(uid INTEGER NOT NULL, mid INTEGER NOT NULL, data BLOB NOT NULL, " +
                "deleted_at INTEGER NOT NULL, PRIMARY KEY(uid, mid))");
    }

    /**
     * Copy an already-cached message, without modifying the source row. Call only
     * for a confirmed remote deletion, before Telegram removes the source row.
     * Returns false if there is no cached, eligible message to copy.
     */
    public static boolean captureRemoteDeletion(SQLiteDatabase db, long dialogId, int messageId, long deletedAt) throws Exception {
        return captureRemoteDeletion(db, dialogId, messageId, deletedAt, false);
    }

    private static boolean captureRemoteDeletion(SQLiteDatabase db, long dialogId, int messageId, long deletedAt,
                                                 boolean tableReady) throws Exception {
        if (dialogId == 0 || messageId <= 0 || DialogObject.isEncryptedDialog(dialogId)) {
            return false;
        }
        SQLiteCursor cursor = null;
        SQLitePreparedStatement insert = null;
        NativeByteBuffer data = null;
        try {
            // Unknown dialog expiry is unsafe: messages in an auto-delete chat
            // must not be retained merely because their serialized TTL is absent.
            cursor = db.queryFinalized("SELECT m.data, m.out, m.ttl, d.ttl_period " +
                    "FROM messages_v2 AS m LEFT JOIN dialogs AS d ON d.did = m.uid " +
                    "WHERE m.uid = ? AND m.mid = ?", dialogId, messageId);
            if (!cursor.next() || cursor.isNull(0) || cursor.isNull(1) || cursor.isNull(2)
                    || cursor.isNull(3) || cursor.intValue(3) != 0) {
                return false;
            }
            data = cursor.byteBufferValue(0);
            if (data == null) {
                return false;
            }
            TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
            if (message == null || !DeletedMessagePolicy.matchesIdentity(dialogId, messageId,
                    MessageObject.getDialogId(message), message.id)) {
                return false;
            }
            int mediaTtl = message.media == null ? 0 : message.media.ttl_seconds;
            boolean expirationKnown = message instanceof TLRPC.TL_message;
            if (MessageObject.isEphemeral(message) || MessageObject.isSecretMedia(message)
                    || !DeletedMessagePolicy.mayRetain(true, false, message.from_scheduled,
                    message.action != null, expirationKnown, message.ttl_period,
                    mediaTtl, message.expire_date != 0 || message.ttl != 0 || cursor.intValue(2) != 0)) {
                return false;
            }
            if (!tableReady) {
                ensureTable(db);
            }
            data.rewind();
            insert = db.executeFast("INSERT OR IGNORE INTO modegram_deleted_messages(uid, mid, data, deleted_at) VALUES(?, ?, ?, ?)");
            insert.bindLong(1, dialogId);
            insert.bindInteger(2, messageId);
            insert.bindByteBuffer(3, data);
            insert.bindLong(4, deletedAt);
            stepDone(insert);
            return true;
        } finally {
            if (insert != null) insert.dispose();
            if (data != null) data.reuse();
            if (cursor != null) cursor.dispose();
        }
    }

    // Evidence that a deleted dialog had a confirmed zero TTL at capture time.
    // The marker only applies while Telegram has no live dialog row.
    static void ensureDeletedDialogsTable(SQLiteDatabase db) throws SQLiteException {
        if (!db.tableExists("modegram_deleted_dialogs")) {
            executeWrite(db, "CREATE TABLE IF NOT EXISTS modegram_deleted_dialogs (uid INTEGER PRIMARY KEY)");
        }
    }

    public static void markDeletedDialog(SQLiteDatabase db, long did) throws SQLiteException {
        if (did == 0 || DialogObject.isEncryptedDialog(did)) return;
        boolean hasNormal = db.tableExists("modegram_deleted_messages");
        boolean hasExpiring = db.tableExists("modegram_expiring_media");
        if (!hasNormal && !hasExpiring && !db.tableExists("modegram_deleted_dialogs")) return;
        ensureDeletedDialogsTable(db);
        // Discard any stale marker from an earlier incarnation of the chat.
        SQLitePreparedStatement old = db.executeFast("DELETE FROM modegram_deleted_dialogs WHERE uid = ?");
        try {
            old.bindLong(1, did);
            stepDone(old);
        } finally {
            old.dispose();
        }
        if (!hasNormal && !hasExpiring) return;
        String normal = hasNormal ? "EXISTS (SELECT 1 FROM modegram_deleted_messages AS a WHERE a.uid = d.did)" : "0";
        String expiring = hasExpiring ? "EXISTS (SELECT 1 FROM modegram_expiring_media AS a WHERE a.uid = d.did)" : "0";
        SQLitePreparedStatement state = db.executeFast("INSERT OR IGNORE INTO modegram_deleted_dialogs(uid) " +
                "SELECT d.did FROM dialogs AS d WHERE d.did = ? AND d.ttl_period = 0 AND (" + normal + " OR " + expiring + ")");
        try {
            state.bindLong(1, did);
            stepDone(state);
        } finally {
            state.dispose();
        }
    }

    public static ArrayList<Long> listDeletedDialogs(SQLiteDatabase db) throws SQLiteException {
        ArrayList<Long> result = new ArrayList<>();
        if (!db.tableExists("modegram_deleted_messages")) return result;
        ensureDeletedDialogsTable(db);
        // Use the same eligibility rules as listWindow, including active chats.
        SQLiteCursor cursor = db.queryFinalized("SELECT a.uid FROM modegram_deleted_messages AS a " +
                "LEFT JOIN dialogs AS d ON d.did = a.uid " +
                "LEFT JOIN modegram_deleted_dialogs AS s ON s.uid = a.uid " +
                "WHERE a.mid > 0 AND (d.ttl_period = 0 OR (d.did IS NULL AND s.uid IS NOT NULL)) " +
                "AND NOT EXISTS (SELECT 1 FROM messages_v2 AS live WHERE live.uid = a.uid AND live.mid = a.mid) " +
                "GROUP BY a.uid ORDER BY MAX(a.deleted_at) DESC, a.uid");
        try {
            while (cursor.next()) result.add(cursor.longValue(0));
        } finally {
            cursor.dispose();
        }
        return result;
    }

    /** Return archived raw message data for a single dialog, ordered by ID. */
    public static ArrayList<Entry> list(SQLiteDatabase db, long dialogId) throws SQLiteException {
        ensureTable(db);
        ensureDeletedDialogsTable(db);
        ArrayList<Entry> entries = new ArrayList<>();
        SQLiteCursor cursor = db.queryFinalized("SELECT a.mid, a.data, a.deleted_at FROM modegram_deleted_messages AS a " +
                "WHERE a.uid = ? AND (EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0) " +
                "OR (NOT EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid) " +
                "AND EXISTS (SELECT 1 FROM modegram_deleted_dialogs AS s WHERE s.uid = a.uid))) " +
                "AND NOT EXISTS (SELECT 1 FROM messages_v2 AS live WHERE live.uid = a.uid AND live.mid = a.mid) ORDER BY a.mid", dialogId);
        try {
            while (cursor.next()) {
                entries.add(new Entry(cursor.intValue(0), cursor.byteArrayValue(1), cursor.longValue(2)));
            }
        } finally {
            cursor.dispose();
        }
        return entries;
    }

    /** Read a single entry without creating an archive table if none exists. */
    public static Entry get(SQLiteDatabase db, long dialogId, int messageId) throws SQLiteException {
        if (dialogId == 0 || messageId <= 0 || !db.tableExists("modegram_deleted_messages")) {
            return null;
        }
        ensureDeletedDialogsTable(db);
        SQLiteCursor cursor = db.queryFinalized(
                "SELECT a.data, a.deleted_at FROM modegram_deleted_messages AS a WHERE a.uid = ? AND a.mid = ? " +
                "AND (EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0) " +
                "OR (NOT EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid) " +
                "AND EXISTS (SELECT 1 FROM modegram_deleted_dialogs AS s WHERE s.uid = a.uid))) " +
                "AND NOT EXISTS (SELECT 1 FROM messages_v2 AS live WHERE live.uid = a.uid AND live.mid = a.mid)",
                dialogId, messageId);
        try {
            if (!cursor.next() || cursor.isNull(0)) {
                return null;
            }
            return new Entry(messageId, cursor.byteArrayValue(0), cursor.longValue(1));
        } finally {
            cursor.dispose();
        }
    }

    /**
     * Return a bounded range for one dialog. Like capture, reads require a
     * known zero dialog TTL: settings may have changed after archival. This
     * hides records only; it is not a substitute for lifecycle cleanup.
     */
    public static ArrayList<Entry> listWindow(SQLiteDatabase db, long dialogId, int minId,
                                               int maxId, int limit, boolean forward) throws SQLiteException {
        ArrayList<Entry> entries = new ArrayList<>();
        if (minId <= 0 || maxId < minId || limit <= 0 || !db.tableExists("modegram_deleted_messages")) {
            return entries;
        }
        ensureDeletedDialogsTable(db);
        // On a forward page take the closest newer IDs first; taking the newest
        // IDs instead would silently skip entries between the anchor and the page.
        String order = forward ? "ASC" : "DESC";
        SQLiteCursor cursor = db.queryFinalized(
                "SELECT a.mid, a.data, a.deleted_at FROM modegram_deleted_messages AS a " +
                "WHERE a.uid = ? AND a.mid >= ? AND a.mid <= ? " +
                "AND (EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0) " +
                "OR (NOT EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid) " +
                "AND EXISTS (SELECT 1 FROM modegram_deleted_dialogs AS s WHERE s.uid = a.uid))) " +
                "AND NOT EXISTS (SELECT 1 FROM messages_v2 AS live WHERE live.uid = a.uid AND live.mid = a.mid) " +
                "ORDER BY a.mid " + order + " LIMIT ?",
                dialogId, minId, maxId, Math.min(limit, 101));
        try {
            while (cursor.next()) {
                entries.add(new Entry(cursor.intValue(0), cursor.byteArrayValue(1), cursor.longValue(2)));
            }
        } finally {
            cursor.dispose();
        }
        return entries;
    }

    /** Decode a cached archive entry; this does not send it back to Telegram. */
    public static TLRPC.Message decode(Entry entry, long dialogId, long clientUserId) throws Exception {
        if (entry == null || entry.data == null || entry.data.length < 4) {
            return null;
        }
        NativeByteBuffer data = new NativeByteBuffer(entry.data.length);
        try {
            data.writeBytes(entry.data);
            data.rewind();
            TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
            if (message == null || !DeletedMessagePolicy.matchesIdentity(dialogId, entry.messageId,
                    MessageObject.getDialogId(message), message.id)) {
                return null;
            }
            message.readAttachPath(data, clientUserId);
            message.dialog_id = dialogId;
            return message;
        } finally {
            data.reuse();
        }
    }

    /** Permanently remove one archived entry. */
    public static void remove(SQLiteDatabase db, long dialogId, int messageId) throws SQLiteException {
        if (!db.tableExists("modegram_deleted_messages")) {
            return;
        }
        SQLitePreparedStatement statement = db.executeFast("DELETE FROM modegram_deleted_messages WHERE uid = ? AND mid = ?");
        try {
            statement.bindLong(1, dialogId);
            statement.bindInteger(2, messageId);
            stepDone(statement);
        } finally {
            statement.dispose();
        }
    }

    /** Permanently remove archived entries in a single dialog, if the table exists. */
    public static void clearDialog(SQLiteDatabase db, long dialogId) throws SQLiteException {
        if (dialogId == 0) return;
        ExpiringMediaArchive.clearDialog(db, dialogId);
        EditedMessageArchive.clearDialog(db, dialogId);
        if (db.tableExists("modegram_deleted_dialogs")) {
            SQLitePreparedStatement marker = db.executeFast("DELETE FROM modegram_deleted_dialogs WHERE uid = ?");
            try {
                marker.bindLong(1, dialogId);
                stepDone(marker);
            } finally {
                marker.dispose();
            }
        }
        if (!db.tableExists("modegram_deleted_messages")) return;
        SQLitePreparedStatement statement = db.executeFast("DELETE FROM modegram_deleted_messages WHERE uid = ?");
        try {
            statement.bindLong(1, dialogId);
            stepDone(statement);
        } finally {
            statement.dispose();
        }
    }

    /** Permanently remove the entire archive for this account, if one exists. */
    public static void clear(SQLiteDatabase db) throws SQLiteException {
        ExpiringMediaArchive.clear(db);
        EditedMessageArchive.clear(db);
        if (db.tableExists("modegram_deleted_dialogs")) {
            executeWrite(db, "DELETE FROM modegram_deleted_dialogs");
        }
        if (db.tableExists("modegram_deleted_messages")) {
            executeWrite(db, "DELETE FROM modegram_deleted_messages");
        }
    }
}
