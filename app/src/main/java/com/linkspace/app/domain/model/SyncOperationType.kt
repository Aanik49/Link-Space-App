package com.linkspace.app.domain.model

enum class SyncOperationType {
    CREATE, UPDATE, DELETE;

    companion object {
        fun fromName(name: String): SyncOperationType =
            entries.firstOrNull { it.name == name } ?: UPDATE
    }
}
