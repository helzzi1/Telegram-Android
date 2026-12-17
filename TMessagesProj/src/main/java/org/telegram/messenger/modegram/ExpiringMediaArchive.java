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

/** Metadata only, for expiring cloud photo/video messages in ordinary dialogs. */
public final class ExpiringMediaArchive {
    private ExpiringMediaArchive() { }

    private static void stepDone(SQLitePreparedStatement state) throws SQLiteException {
        if (state.step() != 1) throw new SQLiteException("ModeGram media metadata write did not complete");
    }

    private static void ensureTable(SQLiteDatabase db) throws SQLiteException {
        if (db.tableExists("modegram_expiring_media")) return;
        SQLitePreparedStatement state = db.executeFast("CREATE TABLE IF NOT EXISTS modegram_expiring_media " +
                "(uid INTEGER NOT NULL, mid INTEGER NOT NULL, data BLOB NOT NULL, saved_at INTEGER NOT NULL, PRIMARY KEY(uid, mid))");
        try { stepDone(state); } finally { state.dispose(); }
    }

    /** Call on the storage queue before a remote/local delete or media expiry. */
    public static void capture(SQLiteDatabase db, long dialogId, ArrayList<Integer> ids, long now) {
        if (!DeletedMessageArchive.CAPTURE_ENABLED || !ModeGramSettings.isAntiDeletionEnabled() || ids == null) return;
        boolean tableReady = false;
        for (Integer mid : ids) {
            if (mid == null || mid <= 0) continue;
            SQLiteCursor cursor = null;
            NativeByteBuffer data = null;
            SQLitePreparedStatement insert = null;
            try {
                long did = dialogId;
                if (did == 0) {
                    cursor = db.queryFinalized("SELECT uid FROM messages_v2 WHERE mid = ? AND is_channel = 0 LIMIT 2", mid);
                    if (!cursor.next()) continue;
                    did = cursor.longValue(0);
                    if (cursor.next()) continue;
                    cursor.dispose();
                    cursor = null;
                }
                if (did == 0 || DialogObject.isEncryptedDialog(did)) continue;
                cursor = db.queryFinalized("SELECT m.data, d.ttl_period FROM messages_v2 AS m " +
                        "LEFT JOIN dialogs AS d ON d.did = m.uid WHERE m.uid = ? AND m.mid = ?", did, mid);
                if (!cursor.next() || cursor.isNull(0) || cursor.isNull(1) || cursor.intValue(1) != 0) continue;
                data = cursor.byteBufferValue(0);
                if (data == null) continue;
                TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                if (!(message instanceof TLRPC.TL_message) || message.from_scheduled || message.action != null
                        || message.ttl_period != 0 || message.expire_date != 0
                        || !DeletedMessagePolicy.matchesIdentity(did, mid, MessageObject.getDialogId(message), message.id)) continue;
                TLRPC.MessageMedia media = message.media;
                if (media == null || media.ttl_seconds <= 0 ||
                        !(media instanceof TLRPC.TL_messageMediaPhoto || media instanceof TLRPC.TL_messageMediaDocument) ||
                        (media.photo == null && media.document == null)) continue;
                if (!tableReady) {
                    ensureTable(db);
                    tableReady = true;
                }
                data.rewind();
                insert = db.executeFast("INSERT OR IGNORE INTO modegram_expiring_media(uid, mid, data, saved_at) VALUES(?, ?, ?, ?)");
                insert.bindLong(1, did);
                insert.bindInteger(2, mid);
                insert.bindByteBuffer(3, data);
                insert.bindLong(4, now);
                stepDone(insert);
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                if (insert != null) insert.dispose();
                if (data != null) data.reuse();
                if (cursor != null) cursor.dispose();
            }
        }
    }

    public static ArrayList<Long> listDialogs(SQLiteDatabase db) throws SQLiteException {
        ArrayList<Long> result = new ArrayList<>();
        if (!db.tableExists("modegram_expiring_media")) return result;
        DeletedMessageArchive.ensureDeletedDialogsTable(db);
        SQLiteCursor cursor = db.queryFinalized("SELECT DISTINCT a.uid FROM modegram_expiring_media AS a " +
                "WHERE EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0) " +
                "OR (NOT EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid) " +
                "AND EXISTS (SELECT 1 FROM modegram_deleted_dialogs AS s WHERE s.uid = a.uid)) ORDER BY a.uid");
        try { while (cursor.next()) result.add(cursor.longValue(0)); } finally { cursor.dispose(); }
        return result;
    }

    public static ArrayList<DeletedMessageArchive.Entry> listWindow(SQLiteDatabase db, long did, int maxId, int limit) throws SQLiteException {
        ArrayList<DeletedMessageArchive.Entry> result = new ArrayList<>();
        if (did == 0 || maxId <= 0 || limit <= 0 || !db.tableExists("modegram_expiring_media")) return result;
        DeletedMessageArchive.ensureDeletedDialogsTable(db);
        SQLiteCursor cursor = db.queryFinalized("SELECT a.mid, a.data, a.saved_at FROM modegram_expiring_media AS a " +
                "WHERE a.uid = ? AND a.mid > 0 AND a.mid <= ? AND (" +
                "EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0) " +
                "OR (NOT EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid) " +
                "AND EXISTS (SELECT 1 FROM modegram_deleted_dialogs AS s WHERE s.uid = a.uid))) " +
                "ORDER BY a.mid DESC LIMIT ?", did, maxId, Math.min(limit, 101));
        try {
            while (cursor.next()) result.add(new DeletedMessageArchive.Entry(cursor.intValue(0), cursor.byteArrayValue(1), cursor.longValue(2)));
        } finally { cursor.dispose(); }
        return result;
    }

    public static void clearDialog(SQLiteDatabase db, long did) throws SQLiteException {
        if (did == 0 || !db.tableExists("modegram_expiring_media")) return;
        SQLitePreparedStatement state = db.executeFast("DELETE FROM modegram_expiring_media WHERE uid = ?");
        try { state.bindLong(1, did); stepDone(state); } finally { state.dispose(); }
    }

    public static void clear(SQLiteDatabase db) throws SQLiteException {
        if (!db.tableExists("modegram_expiring_media")) return;
        SQLitePreparedStatement state = db.executeFast("DELETE FROM modegram_expiring_media");
        try { stepDone(state); } finally { state.dispose(); }
    }
}
