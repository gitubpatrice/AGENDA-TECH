package com.filestech.agenda_tech.domain.backup

/**
 * Where automatic backups are written — a folder the user picked once, kept behind this interface so
 * the domain never sees a `Uri`, a `ContentResolver` or the Storage Access Framework.
 *
 * The app holds no storage permission and never will: the only folder it can write to is the one the
 * user handed it through the system picker, and only for as long as that grant survives.
 */
interface AutoBackupTarget {

    /** True when the stored folder grant is still usable — the user can revoke it at any time. */
    suspend fun isWritable(): Boolean

    /**
     * The folder's display name, for the screen to show which one was chosen, or null if none is or
     * it can no longer be reached. Names it rather than showing the raw tree URI, which is an opaque
     * provider string that tells the user nothing about where their backups actually are.
     */
    suspend fun folderName(): String?

    /**
     * Writes one backup into a **new** file, which keeps this name from the start and for good. Returns
     * false rather than throwing: this runs unattended.
     *
     * Never renamed, because the folder may belong to a cloud app that sends the content later, to the
     * name the file had when it was opened. Nextcloud's does: on 2026-12-19 a file written as `tmp-…` and
     * then renamed was left empty on the server, and its content sent to the name the next run deletes.
     *
     * True means the folder was **read back** and holds these bytes, not that they were sent. With such
     * an app it is its copy on the phone that answers; the next run looks at what became of it ([files]).
     */
    suspend fun write(fileName: String, bytes: ByteArray): Boolean

    /**
     * The files of the folder, or null when it cannot be told for sure what it holds now: out of reach,
     * or on a server that has not answered. Deleting on the strength of an old list is not an option.
     */
    suspend fun files(): List<StoredFile>?

    /**
     * Deletes the files with these [names], and returns how many are gone.
     *
     * The caller answers for the names. The user is expected to point this at a folder they already use,
     * possibly one holding backups they exported by hand, and rotation must never be able to delete one
     * of those: see [com.filestech.agenda_tech.domain.usecase.RunAutoBackupUseCase.outdatedFiles].
     */
    suspend fun delete(names: Set<String>): Int
}

/** One file of the folder. [size] is null when the folder does not know it, which is not the same as 0. */
data class StoredFile(val name: String, val size: Long?) {
    val isEmpty: Boolean get() = size == 0L
}
