package org.telegram.messenger.modegram;

import android.text.TextUtils;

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

/** Local previous text/captions, not a server-side edit history. Storage queue only. */
public final class EditedMessageArchive {
    private EditedMessageArchive() { }

    private static boolean eligible(TLRPC.Message message, long did, int mid) {
        if (!(message instanceof TLRPC.TL_message) || !DeletedMessagePolicy.matchesIdentity(
                did, mid, MessageObject.getDialogId(message), message.id)) return false;
        int mediaTtl = message.media == null ? 0 : message.media.ttl_seconds;
        return !MessageObject.isEphemeral(message) && !MessageObject.isSecretMedia(message)
                && DeletedMessagePolicy.mayRetain(true, false, message.from_scheduled,
                message.action != null, true, message.ttl_period, mediaTtl,
                message.expire_date != 0 || message.ttl != 0);
    }

    /** Must run before Telegram overwrites the cached messages. */
    public static void capture(SQLiteDatabase db, long did, ArrayList<TLRPC.Message> edits, long now) {
        if (!ModeGramSettings.isEditedHistoryEnabled() || did == 0 || DialogObject.isEncryptedDialog(did)) return;
        HashMap<Integer, TLRPC.Message> previousInBatch = new HashMap<>();
        boolean tableReady = false;
        for (TLRPC.Message edited : edits) {
            if (edited == null || edited.id <= 0) continue;
            SQLiteCursor cursor = null;
            NativeByteBuffer data = null;
            SQLitePreparedStatement insert = null;
            try {
                if (!eligible(edited, did, edited.id)) continue;
                cursor = db.queryFinalized("SELECT m.data, m.ttl, d.ttl_period FROM messages_v2 AS m " +
                        "LEFT JOIN dialogs AS d ON d.did = m.uid WHERE m.uid = ? AND m.mid = ?", did, edited.id);
                if (!cursor.next() || cursor.isNull(0) || cursor.isNull(1) || cursor.intValue(1) != 0 ||
                        cursor.isNull(2) || cursor.intValue(2) != 0) continue;
                TLRPC.Message old = previousInBatch.get(edited.id);
                if (old == null) {
                    data = cursor.byteBufferValue(0);
                    if (data == null) continue;
                    old = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                }
                if (!eligible(old, did, edited.id)) continue;
                // Ignore older server updates rather than recording a backwards transition.
                if (edited.edit_date != 0 && old.edit_date > edited.edit_date) continue;
                previousInBatch.put(edited.id, edited);
                String oldText = old.message == null ? "" : old.message;
                String newText = edited.message == null ? "" : edited.message;
                if (TextUtils.equals(oldText, newText)) continue;
                if (!tableReady) {
                    SQLitePreparedStatement create = db.executeFast("CREATE TABLE IF NOT EXISTS modegram_edited_messages " +
                            "(id INTEGER PRIMARY KEY AUTOINCREMENT, uid INTEGER NOT NULL, mid INTEGER NOT NULL, text TEXT NOT NULL, saved_at INTEGER NOT NULL)");
                    try { stepDone(create); } finally { create.dispose(); }
                    SQLitePreparedStatement index = db.executeFast("CREATE INDEX IF NOT EXISTS modegram_edited_uid_mid ON modegram_edited_messages(uid, mid, id)");
                    try { stepDone(index); } finally { index.dispose(); }
                    tableReady = true;
                }
                insert = db.executeFast("INSERT INTO modegram_edited_messages(uid, mid, text, saved_at) VALUES(?, ?, ?, ?)");
                insert.bindLong(1, did);
                insert.bindInteger(2, edited.id);
                insert.bindString(3, oldText);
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

    private static void stepDone(SQLitePreparedStatement state) throws SQLiteException {
        if (state.step() != 1) throw new SQLiteException("ModeGram edit history write did not complete");
    }

    /** Newest first. Restrict reads to dialogs whose TTL remains confirmed safe. */
    public static ArrayList<String> list(SQLiteDatabase db, long did, int mid) throws SQLiteException {
        ArrayList<String> result = new ArrayList<>();
        if (did == 0 || mid <= 0 || DialogObject.isEncryptedDialog(did) || !db.tableExists("modegram_edited_messages")) return result;
        DeletedMessageArchive.ensureDeletedDialogsTable(db);
        SQLiteCursor cursor = db.queryFinalized("SELECT a.text FROM modegram_edited_messages AS a " +
                "WHERE a.uid = ? AND a.mid = ? AND (EXISTS " +
                "(SELECT 1 FROM dialogs AS d WHERE d.did = a.uid AND d.ttl_period = 0) OR " +
                "(NOT EXISTS (SELECT 1 FROM dialogs AS d WHERE d.did = a.uid) AND " +
                "EXISTS (SELECT 1 FROM modegram_deleted_dialogs AS s WHERE s.uid = a.uid))) " +
                "ORDER BY a.id DESC LIMIT 100", did, mid);
        try { while (cursor.next()) result.add(cursor.stringValue(0)); } finally { cursor.dispose(); }
        return result;
    }

    public static void remove(SQLiteDatabase db, long did, int mid) throws SQLiteException {
        if (!db.tableExists("modegram_edited_messages")) return;
        SQLitePreparedStatement state = db.executeFast("DELETE FROM modegram_edited_messages WHERE uid = ? AND mid = ?");
        try { state.bindLong(1, did); state.bindInteger(2, mid); stepDone(state); } finally { state.dispose(); }
    }

    public static void clearDialog(SQLiteDatabase db, long did) throws SQLiteException {
        if (!db.tableExists("modegram_edited_messages")) return;
        SQLitePreparedStatement state = db.executeFast("DELETE FROM modegram_edited_messages WHERE uid = ?");
        try { state.bindLong(1, did); stepDone(state); } finally { state.dispose(); }
    }

    public static void clear(SQLiteDatabase db) throws SQLiteException {
        if (!db.tableExists("modegram_edited_messages")) return;
        SQLitePreparedStatement state = db.executeFast("DELETE FROM modegram_edited_messages");
        try { stepDone(state); } finally { state.dispose(); }
    }
}
