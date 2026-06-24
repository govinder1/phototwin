package com.govi.phototwin

import com.govi.phototwin.model.Photo
import kotlinx.coroutines.flow.MutableStateFlow

object GlobalData {
    val photoList = MutableStateFlow<List<Photo>>(emptyList())
    
    val scanProgress = MutableStateFlow(0)
    val isScanning = MutableStateFlow(false)
    val scanCompleted = MutableStateFlow(false)
}
