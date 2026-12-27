package com.ailauncher.app.domain.repository

/** What became of a restore. Only those that start with OK changed anything. */
enum class ImportResult {
    OK,

    /** Restored, but a lock the backup had could not come along and has to be set again. */
    OK_SET_LOCKS_AGAIN,

    /** Restored, but a lock set on this phone has a code that can't be read, and the backup's didn't replace it. */
    OK_LOCKS_UNREADABLE,
    WRONG_PASSWORD,
    INVALID,
    ;

    val isRestored: Boolean get() = this == OK || this == OK_SET_LOCKS_AGAIN || this == OK_LOCKS_UNREADABLE
}
