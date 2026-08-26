package com.govi.phototwin

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.govi.phototwin.databinding.ActivityMainBinding
import com.govi.phototwin.model.AppDatabase
import com.govi.phototwin.model.Photo
import com.govi.phototwin.service.ScanService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var doubleBackToExitPressedOnce = false
    private var isInitializing = false

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.entries.all { it.value }
        if (granted) {
            refreshData()
        } else {
            Toast.makeText(this, R.string.msg_permissions_required, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupBackPressedHandling()
        checkPermissions()
        setupListeners()
        observeScanState()
    }

    private fun setupBackPressedHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (GlobalData.isScanning.value) {
                    Toast.makeText(this@MainActivity, R.string.msg_running_background, Toast.LENGTH_SHORT).show()
                    return
                }
                if (doubleBackToExitPressedOnce) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    return
                }
                doubleBackToExitPressedOnce = true
                Toast.makeText(this@MainActivity, R.string.msg_back_again_exit, Toast.LENGTH_SHORT).show()
                Handler(Looper.getMainLooper()).postDelayed({ doubleBackToExitPressedOnce = false }, 2000)
            }
        })
    }

    override fun onResume() {
        super.onResume()
        binding.bottomNavigation.selectedItemId = R.id.nav_home
        if (checkStoragePermission()) {
            refreshData()
        }
    }

    private fun checkStoragePermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkPermissions() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.READ_MEDIA_IMAGES)
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        val neededPermissions = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (neededPermissions.isEmpty()) {
            refreshData()
        } else {
            requestPermissionLauncher.launch(neededPermissions.toTypedArray())
        }
    }

    private fun setupListeners() {
        binding.btnScan.setOnClickListener {
            if (GlobalData.isScanning.value) {
                stopScanService()
            } else {
                startScanService()
            }
        }

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            if (GlobalData.isScanning.value) {
                Toast.makeText(this, R.string.msg_scanning_wait, Toast.LENGTH_SHORT).show()
                return@setOnItemSelectedListener false
            }

            if (isInitializing) {
                Toast.makeText(this, R.string.msg_updating_gallery, Toast.LENGTH_SHORT).show()
                return@setOnItemSelectedListener false
            }

            when (item.itemId) {
                R.id.nav_home -> true
                R.id.nav_duplicates -> {
                    val currentPhotos = GlobalData.photoList.value
                    if (currentPhotos.isEmpty()) {
                        Toast.makeText(this, R.string.msg_scan_first, Toast.LENGTH_SHORT).show()
                        false
                    } else {
                        val analyzedCount = currentPhotos.count { it.exactHash != null || it.perceptualHash != null }
                        if (analyzedCount == 0) {
                            Toast.makeText(this, R.string.msg_no_analyzed_data, Toast.LENGTH_SHORT).show()
                            false
                        } else {
                            startActivity(Intent(this, ResultsActivity::class.java))
                            true
                        }
                    }
                }
                else -> false
            }
        }
    }

    private fun observeScanState() {
        lifecycleScope.launch {
            GlobalData.isScanning.collectLatest { isRunning ->
                setAnalysisState(isRunning)
            }
        }

        lifecycleScope.launch {
            GlobalData.scanProgress.collectLatest { progress ->
                updateAnalysisProgress(progress)
            }
        }

        lifecycleScope.launch {
            GlobalData.scanCompleted.collectLatest { completed ->
                if (completed) {
                    Toast.makeText(this@MainActivity, "Duplicate analysis completed", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this@MainActivity, ResultsActivity::class.java))
                    GlobalData.scanCompleted.value = false
                }
            }
        }
    }

    private fun refreshData() {
        if (isInitializing || GlobalData.isScanning.value) return
        
        isInitializing = true
        lifecycleScope.launch(Dispatchers.IO) {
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

            try {
                // High-coverage sort order to fetch most likely newest items first
                val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC, ${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC"
                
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
                        val dMod = cursor.getLong(dateModCol)
                        val dAdd = cursor.getLong(dateAddedCol)
                        val dTak = cursor.getLong(dateTakenCol)

                        // Normalize all to milliseconds
                        val modMs = if (dMod > 10_000_000_000L) dMod else dMod * 1000
                        val addMs = if (dAdd > 10_000_000_000L) dAdd else dAdd * 1000
                        val takMs = if (dTak > 10_000_000_000L) dTak else dTak * 1000

                        // Definite newest date signal
                        val bestDateMs = maxOf(modMs, addMs, takMs)

                        tempPhotos.add(Photo(
                            id = cursor.getLong(idCol),
                            uri = android.content.ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cursor.getLong(idCol)),
                            path = cursor.getString(dataCol),
                            name = cursor.getString(nameCol),
                            size = cursor.getLong(sizeCol),
                            dateModified = bestDateMs
                        ))
                    }
                }

                // ABSOLUTE SORT: Newest photos (today's) MUST be at index 0
                tempPhotos.sortByDescending { it.dateModified }

                val db = AppDatabase.getDatabase(this@MainActivity)
                val storedHashes = db.photoDao().getAll().associateBy { it.id }
                
                tempPhotos.forEach { photo ->
                    val stored = storedHashes[photo.id]
                    photo.exactHash = stored?.exactHash
                    photo.perceptualHash = stored?.perceptualHash
                }

                withContext(Dispatchers.Main) {
                    GlobalData.photoList.value = tempPhotos
                    val totalSize = tempPhotos.sumOf { it.size }
                    binding.tvItemsValue.text = String.format(Locale.getDefault(), "%,d", tempPhotos.size)
                    binding.tvStorageValue.text = String.format(Locale.getDefault(), "%.1f GB", totalSize / (1024.0 * 1024.0 * 1024.0))
                    isInitializing = false
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) { isInitializing = false }
            }
        }
    }

    private fun startScanService() {
        if (GlobalData.isScanning.value) return
        val intent = Intent(this, ScanService::class.java)
        startForegroundService(intent)
    }

    private fun stopScanService() {
        GlobalData.isScanning.value = false
        stopService(Intent(this, ScanService::class.java))
        Toast.makeText(this, R.string.msg_stopped_by_user, Toast.LENGTH_SHORT).show()
    }

    private fun setAnalysisState(isRunning: Boolean) {
        if (isRunning) {
            binding.btnScan.setText(R.string.stop_analysis)
            binding.btnScan.setIconResource(R.drawable.ic_close)
            binding.btnScan.backgroundTintList = ContextCompat.getColorStateList(this, R.color.bauhaus_red)
            binding.analysisProgressContainer.visibility = View.VISIBLE
        } else {
            binding.btnScan.setText(R.string.scan_photos)
            binding.btnScan.setIconResource(R.drawable.ic_search)
            binding.btnScan.backgroundTintList = ContextCompat.getColorStateList(this, R.color.primary)
            binding.analysisProgressContainer.visibility = View.GONE
        }
        setFooterNavigationEnabled(!isRunning)
    }

    private fun updateAnalysisProgress(progress: Int) {
        binding.progressAnalysis.progress = progress.coerceIn(0, 100)
        binding.tvAnalysisProgress.text = String.format(Locale.getDefault(), "Analyzing duplicates... %d%%", progress.coerceIn(0, 100))
    }

    private fun setFooterNavigationEnabled(enabled: Boolean) {
        binding.bottomNavigation.isEnabled = enabled
        for (i in 0 until binding.bottomNavigation.menu.size()) {
            binding.bottomNavigation.menu.getItem(i).isEnabled = enabled
        }
    }
}
