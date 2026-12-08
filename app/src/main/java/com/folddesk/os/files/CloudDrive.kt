package com.folddesk.os.files

import android.net.Uri
import com.folddesk.os.gdrive.DriveFile
import com.folddesk.os.gdrive.DriveQuota

/**
 * A cloud drive FoldDesk talks to directly over the internet (Google Drive, OneDrive), so File Explorer can
 * browse it like a drive without the cloud app having to share folders through Android's picker.
 * [account] is the signed-in e-mail address.
 */
interface CloudDriveApi {
    val serviceName: String
    /** Where deleted items go, e.g. "OneDrive's Recycle bin". */
    val trashName: String
    suspend fun list(account: String, folderId: String, search: String?): List<DriveFile>
    suspend fun quota(account: String): DriveQuota?
    suspend fun download(account: String, file: DriveFile, onProgress: (Long, Long) -> Unit = { _, _ -> }): Uri
    suspend fun rename(account: String, id: String, newName: String)
    suspend fun trash(account: String, id: String)
    suspend fun createFolder(account: String, parentId: String, name: String)
}

/** Explorer place for a OneDrive account: rootUri "onedrive:<email>", segments "itemId|Folder name". */
object OneDrivePlaces {
    const val PREFIX = "onedrive:"
    fun rootFor(account: String) = PREFIX + account
    fun accountOf(rootUri: String): String? = if (rootUri.startsWith(PREFIX)) rootUri.removePrefix(PREFIX) else null
}
