package com.govi.phototwin

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.govi.phototwin.adapter.DuplicateDisplayItem
import com.govi.phototwin.adapter.DuplicatesAdapter
import com.govi.phototwin.databinding.ActivityResultsBinding
import com.govi.phototwin.model.AppDatabase
import com.govi.phototwin.model.Photo
import com.govi.phototwin.util.ImageHashUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.ceil

class ResultsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityResultsBinding
    private lateinit var adapter: DuplicatesAdapter
    private var allDuplicateGroups: List<Pair<String, List<Photo>>> = emptyList()
    private var isDeleting = false
    private var pendingPhotosToDelete: List<Photo> = emptyList()
    private lateinit var database: AppDatabase

    // Pagination: 10 groups per page
    private var currentPage = 1
    private val groupsPerPage = 10
    private var totalPages = 1
    private var totalPotentialSavingsMb = 0.0

    private val deleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            handleDeletionSuccess(pendingPhotosToDelete)
        } else {
            Toast.makeText(this, "Deletion cancelled or failed", Toast.LENGTH_SHORT).show()
            resetDeletionState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityResultsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        database = AppDatabase.getDatabase(this)
        setupToolbar()
        setupRecyclerView()
        setupClickListeners()
        setupPaginationListeners()

        loadData(showInitialLoader = true)
    }

    override fun onResume() {
        super.onResume()
        binding.bottomNavigation.selectedItemId = R.id.nav_duplicates
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        adapter = DuplicatesAdapter {
            updateSelectionUI()
        }
        binding.rvDuplicates.layoutManager = LinearLayoutManager(this)
        binding.rvDuplicates.adapter = adapter
    }

    private fun setupClickListeners() {
        binding.btnKeepAll.setOnClickListener {
            if (isDeleting) return@setOnClickListener
            allDuplicateGroups.flatMap { it.second }.forEach { it.isSelected = false }
            adapter.notifyDataSetChanged()
            updateSelectionUI()
        }

        binding.btnDeleteSelected.setOnClickListener {
            if (isDeleting) return@setOnClickListener
            
            val selected = allDuplicateGroups.flatMap { it.second }.filter { it.isSelected }
            if (selected.isEmpty()) {
                Toast.makeText(this, "No items selected", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (selected.size > 50) {
                Toast.makeText(this, "Please select up to 50 photos only", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            deleteSelectedPhotos(selected)
        }

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            if (isDeleting) {
                Toast.makeText(this, "Deletion in progress...", Toast.LENGTH_SHORT).show()
                return@setOnItemSelectedListener false
            }
            
            when (item.itemId) {
                R.id.nav_home -> {
                    finish()
                    true
                }
                R.id.nav_duplicates -> true
                else -> false
            }
        }
    }

    private fun setupPaginationListeners() {
        binding.btnPrev.setOnClickListener {
            if (currentPage > 1) {
                currentPage--
                renderPage()
                binding.nestedScrollView.smoothScrollTo(0, 0)
            }
        }

        binding.btnNext.setOnClickListener {
            if (currentPage < totalPages) {
                currentPage++
                renderPage()
                binding.nestedScrollView.smoothScrollTo(0, 0)
            }
        }
    }

    private fun loadData(showInitialLoader: Boolean) {
        if (showInitialLoader) {
            binding.deleteProgressBar.visibility = View.VISIBLE
        }
        
        lifecycleScope.launch(Dispatchers.Default) {
            // Wait for GlobalData if it's currently refreshing in MainActivity
            var attempts = 0
            while (GlobalData.photoList.value.isEmpty() && attempts < 10) {
                delay(200)
                attempts++
            }

            val photos = GlobalData.photoList.value
            val analyzedPhotos = photos.filter { it.exactHash != null || it.perceptualHash != null }
            val duplicateMap = ImageHashUtil.findDuplicates(analyzedPhotos)
            
            // Fix: Explicitly sort groups by the most recent date of any photo in the group.
            // This ensures today's duplicates always appear first regardless of processing order.
            val groups = duplicateMap.toList().sortedByDescending { group ->
                group.second.maxOf { it.dateModified }
            }
            
            var totalSavingsBytes = 0L
            for (group in groups) {
                val groupPhotos = group.second
                if (groupPhotos.size > 1) {
                    val duplicatesInGroup = groupPhotos.drop(1)
                    for (photo in duplicatesInGroup) {
                        totalSavingsBytes += photo.size
                    }
                }
            }
            
            withContext(Dispatchers.Main) {
                allDuplicateGroups = groups
                totalPotentialSavingsMb = totalSavingsBytes / (1024.0 * 1024.0)
                binding.deleteProgressBar.visibility = View.GONE
                updateList()
            }
        }
    }

    private fun updateList() {
        val totalGroups = allDuplicateGroups.size
        totalPages = ceil(totalGroups.toDouble() / groupsPerPage).toInt().coerceAtLeast(1)
        
        if (currentPage > totalPages) currentPage = totalPages
        
        renderPage()
        updateSelectionUI()
    }

    private fun renderPage() {
        val totalGroups = allDuplicateGroups.size
        binding.paginationContainer.visibility = if (totalGroups > groupsPerPage) View.VISIBLE else View.GONE
        
        val startIndex = (currentPage - 1) * groupsPerPage
        val endIndex = (startIndex + groupsPerPage).coerceAtMost(totalGroups)
        val pageGroups = if (startIndex < totalGroups) allDuplicateGroups.subList(startIndex, endIndex) else emptyList()

        val pageDisplayItems = mutableListOf<DuplicateDisplayItem>()
        var groupCounter = startIndex + 1
        for (group in pageGroups) {
            pageDisplayItems.add(DuplicateDisplayItem.Header("Group $groupCounter • Duplicates"))
            for (photo in group.second) {
                pageDisplayItems.add(DuplicateDisplayItem.PhotoItem(photo))
            }
            groupCounter++
        }

        adapter.submitList(pageDisplayItems)
        updatePageInfo()
    }

    private fun updatePageInfo() {
        binding.tvPageInfo.text = getString(R.string.page_info, currentPage, totalPages)
        binding.btnPrev.isEnabled = currentPage > 1
        binding.btnNext.isEnabled = currentPage < totalPages
    }

    private fun updateSelectionUI() {
        binding.tvSavings.text = String.format(Locale.getDefault(), "%.1f MB", totalPotentialSavingsMb)

        val allSelected = allDuplicateGroups.flatMap { it.second }.filter { it.isSelected }
        val count = allSelected.size
        
        if (count > 0) {
            val totalSizeSelected = allSelected.sumOf { it.size }
            val selectedMb = totalSizeSelected / (1024.0 * 1024.0)
            binding.tvSelectionOverlay.visibility = View.VISIBLE
            binding.tvSelectionOverlay.text = String.format(Locale.getDefault(), "%d ITEMS SELECTED (%.1f MB)", count, selectedMb)
        } else {
            binding.tvSelectionOverlay.visibility = View.GONE
        }
    }

    private fun deleteSelectedPhotos(photos: List<Photo>) {
        isDeleting = true
        binding.deleteProgressBar.visibility = View.VISIBLE
        binding.btnDeleteSelected.isEnabled = false
        binding.btnKeepAll.isEnabled = false
        pendingPhotosToDelete = photos

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uris = photos.map { it.uri }
            val pendingIntent = MediaStore.createDeleteRequest(contentResolver, uris)
            val intentSenderRequest = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
            deleteLauncher.launch(intentSenderRequest)
        } else {
            thread {
                val deletedCount = performLegacyDeletion(photos)
                runOnUiThread {
                    handleDeletionSuccess(photos, deletedCount)
                }
            }
        }
    }

    private fun performLegacyDeletion(photos: List<Photo>): Int {
        var deletedCount = 0
        photos.forEach { photo ->
            try {
                val file = File(photo.path)
                if (file.exists() && file.delete()) {
                    deletedCount++
                } else {
                    val rows = contentResolver.delete(photo.uri, null, null)
                    if (rows > 0) deletedCount++
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return deletedCount
    }

    private fun handleDeletionSuccess(photos: List<Photo>, count: Int = -1) {
        val finalCount = if (count == -1) photos.size else count
        val deletedIds = photos.map { it.id }
        
        lifecycleScope.launch(Dispatchers.IO) {
            // Persistently remove from Room DB
            database.photoDao().deleteByIds(deletedIds)
            
            withContext(Dispatchers.Main) {
                val deletedIdsSet = deletedIds.toSet()
                GlobalData.photoList.value = GlobalData.photoList.value.filter { it.id !in deletedIdsSet }

                resetDeletionState()
                
                delay(150)
                
                Toast.makeText(this@ResultsActivity, "Successfully deleted $finalCount photos", Toast.LENGTH_SHORT).show()
                
                loadData(showInitialLoader = false)
            }
        }
    }

    private fun resetDeletionState() {
        isDeleting = false
        binding.deleteProgressBar.visibility = View.GONE
        binding.btnDeleteSelected.isEnabled = true
        binding.btnKeepAll.isEnabled = true
        pendingPhotosToDelete = emptyList()
    }
}
