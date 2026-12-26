package com.ailauncher.app.domain.repository

/** What became of a restore. Only the first two changed anything. */
enum class ImportResult {
    OK,

    /** Restored, but a lock the backup had could not come along and has to be set again. */
    OK_SET_LOCKS_AGAIN,
    WRONG_PASSWORD,
    INVALID,
}
