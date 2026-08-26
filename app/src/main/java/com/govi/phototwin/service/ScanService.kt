package com.govi.phototwin.service

import android.app.*
import android.content.ContentUris
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.govi.phototwin.GlobalData
import com.govi.phototwin.MainActivity
import com.govi.phototwin.R
import com.govi.phototwin.model.AppDatabase
import com.govi.phototwin.model.Photo
import com.govi.phototwin.model.PhotoEntity
import com.govi.phototwin.util.ImageHashUtil
import kotlinx.coroutines.*

class ScanService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val CHANNEL_ID = "ScanServiceChannel"
    private val NOTIFICATION_ID = 1
    private lateinit var database: AppDatabase

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getDatabase(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = createNotification(0)
        startForeground(NOTIFICATION_ID, notification)
        startScanning()
        return START_NOT_STICKY
    }

    private fun startScanning() {
        GlobalData.isScanning.value = true
        GlobalData.scanCompleted.value = false
        GlobalData.scanProgress.value = 0

        serviceScope.launch {
            try {
                // 1. Fresh Gallery Access: Always query MediaStore when starting
                val currentPhotos = fetchLatestGallery()
                val totalPhotos = currentPhotos.size.coerceAtLeast(1)
                
                // Update global state immediately so UI shows current gallery count
                GlobalData.photoList.value = currentPhotos
                
                val photoDao = database.photoDao()
                val storedEntries = photoDao.getAll().associateBy { it.id }

                // 2. Incremental Scan: Process images
                currentPhotos.forEachIndexed { index, photo ->
                    if (!GlobalData.isScanning.value) return@launch

                    val stored = storedEntries[photo.id]
                    // Skip if already scanned and timestamp hasn't changed
                    if (stored != null && stored.dateModified == photo.dateModified) {
                        photo.exactHash = stored.exactHash
                        photo.perceptualHash = stored.perceptualHash
                    } else {
                        try {
                            // Exact Hash (MD5)
                            photo.exactHash = ImageHashUtil.getExactHash(photo.path)

                            // Perceptual Hash (Similar detection)
                            val bitmap = decodeSampledBitmap(photo.path, 100, 100)
                            bitmap?.let {
                                photo.perceptualHash = ImageHashUtil.getPerceptualHash(it)
                                it.recycle()
                            }

                            // 3. Persistence: Store results in Room
                            photoDao.insert(PhotoEntity(
                                id = photo.id,
                                path = photo.path,
                                exactHash = photo.exactHash,
                                perceptualHash = photo.perceptualHash,
                                dateModified = photo.dateModified
                            ))
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }

                    val progress = (((index + 1) * 100) / totalPhotos).coerceIn(0, 100)
                    GlobalData.scanProgress.value = progress
                    
                    // 4. Partial Results: Periodically emit list updates to observers
                    if (index % 10 == 0 || index == currentPhotos.lastIndex) {
                        GlobalData.photoList.value = currentPhotos.toList()
                        updateNotification(progress)
                    }
                }

                GlobalData.scanCompleted.value = true
                GlobalData.isScanning.value = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                
            } catch (e: Exception) {
                GlobalData.isScanning.value = false
                stopSelf()
            }
        }
    }

    private fun fetchLatestGallery(): List<Photo> {
        val tempPhotos = mutableListOf<Photo>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.DATA
        )

        contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection, null, null,
            "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val dateModCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                tempPhotos.add(Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                    path = cursor.getString(dataCol),
                    name = cursor.getString(nameCol),
                    size = cursor.getLong(sizeCol),
                    dateModified = cursor.getLong(dateModCol) * 1000
                ))
            }
        }
        return tempPhotos
    }

    private fun createNotification(progress: Int): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Analyzing Photos")
            .setContentText("Scanning for duplicates... $progress%")
            .setSmallIcon(R.drawable.ic_phototwin_logo)
            .setContentIntent(pendingIntent)
            .setProgress(100, progress, false)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(progress: Int) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, createNotification(progress))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Analysis", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun decodeSampledBitmap(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
        options.inJustDecodeBounds = false
        return try { BitmapFactory.decodeFile(path, options) } catch (e: Exception) { null }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height: Int, width: Int) = options.run { outHeight to outWidth }
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        GlobalData.isScanning.value = false
        serviceScope.cancel()
    }
}
