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
                // 1. Fetch latest gallery state
                val currentPhotos = fetchLatestGallery()
                val totalPhotos = currentPhotos.size.coerceAtLeast(1)
                
                // Immediately publish the correctly sorted list to GlobalData
                GlobalData.photoList.value = currentPhotos
                
                val photoDao = database.photoDao()

                // 2. Load existing hashes from DB to skip already processed
                val storedEntries = photoDao.getAll()
                val existingMap = storedEntries.associateBy { it.id }

                // 3. Process each photo starting from the top (newest)
                currentPhotos.forEachIndexed { index, photo ->
                    if (!GlobalData.isScanning.value) return@launch

                    val stored = existingMap[photo.id]
                    // Incremental Scan: Skip if already scanned and not modified (check timestamp match)
                    if (stored != null && stored.dateModified == photo.dateModified) {
                        photo.exactHash = stored.exactHash
                        photo.perceptualHash = stored.perceptualHash
                    } else {
                        // Process new or modified image
                        try {
                            // Exact Hash (MD5)
                            val exactHash = ImageHashUtil.getExactHash(photo.path)
                            photo.exactHash = exactHash

                            // Perceptual Hash (pHash)
                            val bitmap = decodeSampledBitmap(photo.path, 100, 100)
                            bitmap?.let {
                                val pHash = ImageHashUtil.getPerceptualHash(it)
                                photo.perceptualHash = pHash
                                it.recycle()
                            }

                            // Persistence: Store results in Room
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
                    
                    // Periodically update the list in GlobalData so results can be seen live
                    if (index % 10 == 0 || progress == 100) {
                        GlobalData.photoList.value = currentPhotos.toList()
                        updateNotification(progress)
                    }
                }

                GlobalData.photoList.value = currentPhotos
                GlobalData.scanCompleted.value = true
                GlobalData.isScanning.value = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                
            } catch (e: Exception) {
                e.printStackTrace()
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
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATA,
            MediaStore.Images.Media.DATE_TAKEN
        )

        // Robust sorting: newest first across all potential timestamp columns
        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC, ${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_ADDED} DESC"

        contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection, null, null,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val dateModCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val dateTakenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)

            while (cursor.moveToNext()) {
                val dateModS = cursor.getLong(dateModCol)
                val dateAddedS = cursor.getLong(dateAddedCol)
                val dateTakenMs = cursor.getLong(dateTakenCol)

                // Normalize: MediaStore dates are seconds, except DATE_TAKEN which is ms
                val dateModMs = if (dateModS > 0) dateModS * 1000 else 0L
                val dateAddedMs = if (dateAddedS > 0) dateAddedS * 1000 else 0L
                
                // Robust normalization for DATE_TAKEN (some apps might store it in seconds)
                val normalizedDateTakenMs = when {
                    dateTakenMs > 10_000_000_000L -> dateTakenMs
                    dateTakenMs > 0 -> dateTakenMs * 1000
                    else -> 0L
                }

                // Pick the absolute latest signal as the definitive photo date
                val bestDateMs = maxOf(dateModMs, dateAddedMs, normalizedDateTakenMs)
                
                val id = cursor.getLong(idCol)
                tempPhotos.add(Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                    path = cursor.getString(dataCol),
                    name = cursor.getString(nameCol),
                    size = cursor.getLong(sizeCol),
                    dateModified = bestDateMs
                ))
            }
        }
        
        // Final explicit sort in memory to override any MediaStore inconsistency
        tempPhotos.sortByDescending { it.dateModified }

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
        val notification = createNotification(progress)
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Photo Analysis Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    private fun decodeSampledBitmap(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(path, options)
        options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(path, options)
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height: Int, width: Int) = options.run { outHeight to outWidth }
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight: Int = height / 2
            val halfWidth: Int = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
