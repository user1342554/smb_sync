package com.smb.sync.data.db

import androidx.room.TypeConverter
import com.smb.sync.data.remote.ProtocolPreference
import com.smb.sync.sync.SyncMode

/**
 * Type converters for Room to handle enum types.
 */
class Converters {

    @TypeConverter
    fun fromSyncMode(mode: SyncMode): String = mode.name

    @TypeConverter
    fun toSyncMode(value: String): SyncMode = SyncMode.valueOf(value)

    @TypeConverter
    fun fromProtocolPreference(pref: ProtocolPreference): String = pref.name

    @TypeConverter
    fun toProtocolPreference(value: String): ProtocolPreference = ProtocolPreference.valueOf(value)
}
