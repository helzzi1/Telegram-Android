package org.telegram.messenger.modegram;

/** Safety gate for a future local archive of remotely deleted messages. */
public final class DeletedMessagePolicy {
    private DeletedMessagePolicy() {
    }

    /** Fail closed if a serialized message disagrees with its storage key. */
    public static boolean matchesIdentity(long dialogId, int messageId, long decodedDialogId, int decodedMessageId) {
        return dialogId != 0 && messageId > 0 && dialogId == decodedDialogId && messageId == decodedMessageId;
    }

    /**
     * Returns whether a message is eligible for local retention. Callers must obtain
     * every input from the stored message and deletion event, not infer missing values.
     * Unknown TTLs must be passed as a non-zero value to fail closed.
     */
    public static boolean mayRetain(boolean remoteDeletion, boolean incoming,
                                    boolean secretChat, boolean scheduled,
                                    boolean serviceMessage, boolean expirationKnown,
                                    int messageTtl, int mediaTtl, boolean hasExpirationDate) {
        return remoteDeletion && incoming && !secretChat && !scheduled && !serviceMessage
                && expirationKnown && messageTtl == 0 && mediaTtl == 0 && !hasExpirationDate;
    }
}
