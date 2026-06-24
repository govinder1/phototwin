package com.govi.phototwin.model

import androidx.room.*

@Dao
interface PhotoDao {
    @Query("SELECT * FROM scanned_photos")
    suspend fun getAll(): List<PhotoEntity>

    @Query("SELECT * FROM scanned_photos WHERE id = :id")
    suspend fun getById(id: Long): PhotoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(photo: PhotoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(photos: List<PhotoEntity>)

    @Query("DELETE FROM scanned_photos WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM scanned_photos WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}
