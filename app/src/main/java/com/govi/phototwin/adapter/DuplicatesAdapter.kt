package com.govi.phototwin.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.govi.phototwin.databinding.ItemDuplicateBinding
import com.govi.phototwin.databinding.ItemHeaderBinding
import com.govi.phototwin.model.Photo
import java.text.SimpleDateFormat
import java.util.Locale

sealed class DuplicateDisplayItem {
    data class Header(val title: String) : DuplicateDisplayItem()
    data class PhotoItem(val photo: Photo) : DuplicateDisplayItem()
}

class DuplicatesAdapter(
    private val onSelectionChanged: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<DuplicateDisplayItem>()
    private val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ITEM = 1
    }

    fun submitList(newItems: List<DuplicateDisplayItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int {
        return when (items[position]) {
            is DuplicateDisplayItem.Header -> TYPE_HEADER
            is DuplicateDisplayItem.PhotoItem -> TYPE_ITEM
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderViewHolder(ItemHeaderBinding.inflate(inflater, parent, false))
        } else {
            ItemViewHolder(ItemDuplicateBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]
        if (holder is HeaderViewHolder && item is DuplicateDisplayItem.Header) {
            holder.bind(item.title)
        } else if (holder is ItemViewHolder && item is DuplicateDisplayItem.PhotoItem) {
            holder.bind(item.photo)
        }
    }

    override fun getItemCount(): Int = items.size

    fun getSelectedItems(): List<Photo> {
        return items.filterIsInstance<DuplicateDisplayItem.PhotoItem>().map { it.photo }.filter { it.isSelected }
    }

    fun deselectAll() {
        items.filterIsInstance<DuplicateDisplayItem.PhotoItem>().forEach { it.photo.isSelected = false }
        notifyDataSetChanged()
        onSelectionChanged()
    }

    inner class HeaderViewHolder(private val binding: ItemHeaderBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(title: String) {
            binding.tvHeader.text = title
        }
    }

    inner class ItemViewHolder(private val binding: ItemDuplicateBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(photo: Photo) {
            binding.tvFileName.text = photo.name
            val sizeMb = photo.size / (1024.0 * 1024.0)
            binding.tvDetails.text = String.format("%.1f MB • %s", sizeMb, dateFormat.format(photo.dateModified))
            
            Glide.with(binding.ivThumbnail)
                .load(photo.uri)
                .centerCrop()
                .into(binding.ivThumbnail)

            binding.cbSelect.setOnCheckedChangeListener(null)
            binding.cbSelect.isChecked = photo.isSelected
            
            binding.root.setOnClickListener {
                binding.cbSelect.isChecked = !binding.cbSelect.isChecked
            }

            binding.cbSelect.setOnCheckedChangeListener { _, isChecked ->
                photo.isSelected = isChecked
                onSelectionChanged()
            }
        }
    }
}
