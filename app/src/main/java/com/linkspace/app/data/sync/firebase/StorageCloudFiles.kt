package com.linkspace.app.data.sync.firebase

import android.net.Uri
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import com.linkspace.app.data.sync.CloudException
import com.linkspace.app.data.sync.CloudFiles
import kotlinx.coroutines.tasks.await
import java.io.File

/** Firebase Storage under users/{uid}/items/{itemId}/. Paths are built from the signed-in uid and the item id only. */
class StorageCloudFiles : CloudFiles {
    private val storage get() = FirebaseStorage.getInstance()

    private suspend fun <T> guard(block: suspend () -> T): T = try {
        block()
    } catch (e: StorageException) {
        val transient = e.errorCode in listOf(StorageException.ERROR_RETRY_LIMIT_EXCEEDED, StorageException.ERROR_UNKNOWN) || e.isRecoverableException
        throw CloudException(transient, e.message ?: "Storage error", e)
    } catch (e: com.google.firebase.FirebaseNetworkException) {
        throw CloudException(true, "No network", e)
    }

    override suspend fun upload(uid: String, itemId: String, fileName: String, mimeType: String, file: File): String = guard {
        val ext = file.extension.lowercase().ifEmpty { if (mimeType == "application/pdf") "pdf" else "bin" }
        val path = "users/$uid/items/$itemId/attachment.$ext"
        storage.reference.child(path).putFile(Uri.fromFile(file), StorageMetadata.Builder().setContentType(mimeType).build()).await()
        path
    }

    override suspend fun download(path: String, dest: File) = guard {
        storage.reference.child(path).getFile(dest).await()
        Unit
    }

    override suspend fun deleteItemFiles(uid: String, itemId: String) = guard {
        storage.reference.child("users/$uid/items/$itemId").listAll().await().items.forEach { it.delete().await() }
    }

    override suspend fun deleteAll(uid: String) = guard { deleteTree(storage.reference.child("users/$uid")) }

    private suspend fun deleteTree(ref: com.google.firebase.storage.StorageReference) {
        val list = ref.listAll().await()
        list.items.forEach { it.delete().await() }
        list.prefixes.forEach { deleteTree(it) }
    }
}
