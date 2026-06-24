package com.govi.phototwin.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scanned_photos")
data class PhotoEntity(
    @PrimaryKey val id: Long,
    val path: String,
    val exactHash: String?,
    val perceptualHash: String?,
    val dateModified: Long
)
