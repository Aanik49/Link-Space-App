package com.linkspace.app.data.local

import androidx.room.TypeConverter
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.MetadataStatus
import com.linkspace.app.domain.model.SyncOperationType

/** Enums are stored by name and decoded defensively so schema evolution never crashes reads. */
class Converters {
    @TypeConverter fun itemTypeToString(value: ItemType): String = value.name
    @TypeConverter fun stringToItemType(value: String): ItemType = ItemType.fromName(value)

    @TypeConverter fun metadataStatusToString(value: MetadataStatus): String = value.name
    @TypeConverter fun stringToMetadataStatus(value: String): MetadataStatus = MetadataStatus.fromName(value)

    @TypeConverter fun syncOpToString(value: SyncOperationType): String = value.name
    @TypeConverter fun stringToSyncOp(value: String): SyncOperationType = SyncOperationType.fromName(value)
}
