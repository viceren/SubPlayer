package com.replica.core.network.model

data class RemoteFile(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long = -1,
    val lastModified: Long = 0,
    val mimeType: String? = null,
)

data class DirectoryListing(
    val path: String,
    val files: List<RemoteFile>,
    val truncated: Boolean = false,
)
