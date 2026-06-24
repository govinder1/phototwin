package com.govi.phototwin.model

import android.net.Uri

data class Photo(
    val id: Long,
    val uri: Uri,
    val path: String,
    val name: String,
    val size: Long,
    val dateModified: Long,
    var exactHash: String? = null,
    var perceptualHash: String? = null,
    var isSelected: Boolean = false
)
