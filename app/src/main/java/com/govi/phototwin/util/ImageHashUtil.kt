package com.govi.phototwin.util

import android.graphics.Bitmap
import android.graphics.Color
import com.govi.phototwin.model.Photo
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import kotlin.math.cos
import kotlin.math.sqrt

object ImageHashUtil {
    private const val HASH_SIZE = 32

    /**
     * Calculates an MD5 hash of the file bytes for exact duplicate detection.
     */
    fun getExactHash(filePath: String): String? {
        return try {
            val file = File(filePath)
            if (!file.exists()) return null
            val digest = MessageDigest.getInstance("MD5")
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (fis.read(buffer).also { bytesRead = it } != -1) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            val bytes = digest.digest()
            bytes.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Calculates a perceptual hash (pHash) for similar image detection.
     */
    fun getPerceptualHash(bitmap: Bitmap): String {
        val scaled = Bitmap.createScaledBitmap(bitmap, HASH_SIZE, HASH_SIZE, true)
        val vals = DoubleArray(HASH_SIZE * HASH_SIZE)
        for (y in 0 until HASH_SIZE) {
            for (x in 0 until HASH_SIZE) {
                val pixel = scaled.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                vals[y * HASH_SIZE + x] = 0.299 * r + 0.587 * g + 0.114 * b
            }
        }
        val dct = applyDCT(vals, HASH_SIZE)
        val subSize = 8
        val subDct = DoubleArray(subSize * subSize)
        for (y in 0 until subSize) {
            for (x in 0 until subSize) {
                subDct[y * subSize + x] = dct[y * HASH_SIZE + x]
            }
        }
        var total = 0.0
        // Skip DC coefficient (0,0)
        for (i in 1 until subDct.size) {
            total += subDct[i]
        }
        val avg = total / (subDct.size - 1)
        val hash = StringBuilder()
        for (i in 0 until subDct.size) {
            hash.append(if (subDct[i] >= avg) "1" else "0")
        }
        return hash.toString()
    }

    private fun applyDCT(f: DoubleArray, n: Int): DoubleArray {
        val fDct = DoubleArray(n * n)
        val c = DoubleArray(n)
        for (i in 1 until n) c[i] = 1.0
        c[0] = 1 / sqrt(2.0)
        for (u in 0 until n) {
            for (v in 0 until n) {
                var sum = 0.0
                for (i in 0 until n) {
                    for (j in 0 until n) {
                        sum += cos((2 * i + 1) * u * Math.PI / (2.0 * n)) *
                               cos((2 * j + 1) * v * Math.PI / (2.0 * n)) *
                               f[i * n + j]
                    }
                }
                fDct[u * n + v] = sum * (c[u] * c[v]) / (n / 2.0)
            }
        }
        return fDct
    }

    private fun compareHashes(hash1: String, hash2: String): Int {
        if (hash1.length != hash2.length) return Int.MAX_VALUE
        var distance = 0
        for (i in hash1.indices) {
            if (hash1[i] != hash2[i]) distance++
        }
        return distance
    }

    fun findDuplicates(photoList: List<Photo>): Map<String, List<Photo>> {
        val groups = mutableMapOf<String, MutableList<Photo>>()
        val visited = mutableSetOf<Long>()

        for (i in photoList.indices) {
            val p1 = photoList[i]
            if (p1.id in visited) continue

            val currentGroup = mutableListOf(p1)
            
            for (j in i + 1 until photoList.size) {
                val p2 = photoList[j]
                if (p2.id in visited) continue

                var isDuplicate = false
                if (p1.exactHash != null && p1.exactHash == p2.exactHash) {
                    isDuplicate = true
                } else if (p1.perceptualHash != null && p2.perceptualHash != null) {
                    val distance = compareHashes(p1.perceptualHash!!, p2.perceptualHash!!)
                    if (distance <= 5) {
                        isDuplicate = true
                    }
                }

                if (isDuplicate) {
                    currentGroup.add(p2)
                    visited.add(p2.id)
                }
            }

            if (currentGroup.size > 1) {
                visited.add(p1.id)
                val groupKey = p1.exactHash ?: p1.perceptualHash ?: p1.id.toString()
                groups[groupKey] = currentGroup
            }
        }
        return groups
    }
}
